package com.devforge.ai.backend.service;

import com.devforge.ai.backend.dto.ConversationDetail;
import com.devforge.ai.backend.dto.ConversationSummary;
import com.devforge.ai.backend.exception.ConversationNotFoundException;
import com.devforge.ai.backend.model.AiTask;
import com.devforge.ai.backend.repository.ConversationDatabaseRepository;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

@Service
public class ConversationService {

    private final TaskService taskService;
    private final ConversationDatabaseRepository conversationDatabaseRepository;
    private final Map<String, String> inMemoryTitles = new ConcurrentHashMap<>();

    public ConversationService(
            TaskService taskService,
            ConversationDatabaseRepository conversationDatabaseRepository
    ) {
        this.taskService = taskService;
        this.conversationDatabaseRepository = conversationDatabaseRepository;
    }

    public List<ConversationSummary> listConversations() {
        if (isDatabaseEnabled()) {
            return conversationDatabaseRepository.findAllSummaries();
        }

        return groupTasksByConversation()
                .entrySet()
                .stream()
                .map(this::buildInMemorySummary)
                .sorted(Comparator.comparing(ConversationSummary::lastActivityAt).reversed())
                .toList();
    }

    public ConversationDetail getConversation(String conversationId) {
        if (isDatabaseEnabled()) {
            ConversationDatabaseRepository.ConversationRow row = conversationDatabaseRepository
                    .findConversationById(conversationId)
                    .orElseThrow(() -> new ConversationNotFoundException(conversationId));

            List<AiTask> tasks = conversationDatabaseRepository.findTasksByConversationId(conversationId);

            return new ConversationDetail(row.id(), row.title(), row.createdAt(), row.updatedAt(), tasks);
        }

        // A stored title can only exist for a conversation that had at least one task
        // (renameConversation requires that below), and deleteConversation clears both
        // together, so checking tasks alone is sufficient here.
        List<AiTask> tasks = taskService.getTasksForConversation(conversationId);

        if (tasks.isEmpty()) {
            throw new ConversationNotFoundException(conversationId);
        }

        String title = resolveInMemoryTitle(conversationId, tasks);
        LocalDateTime createdAt = tasks.get(0).getCreatedAt();
        LocalDateTime updatedAt = tasks.get(tasks.size() - 1).getUpdatedAt();

        return new ConversationDetail(conversationId, title, createdAt, updatedAt, tasks);
    }

    public ConversationSummary renameConversation(String conversationId, String title) {
        String trimmedTitle = title.trim();

        if (isDatabaseEnabled()) {
            boolean renamed = conversationDatabaseRepository.renameConversation(conversationId, trimmedTitle);

            if (!renamed) {
                throw new ConversationNotFoundException(conversationId);
            }

            return conversationDatabaseRepository
                    .findConversationById(conversationId)
                    .map(row -> toSummary(row, conversationDatabaseRepository.findTasksByConversationId(conversationId)))
                    .orElseThrow(() -> new ConversationNotFoundException(conversationId));
        }

        List<AiTask> tasks = taskService.getTasksForConversation(conversationId);

        if (tasks.isEmpty()) {
            throw new ConversationNotFoundException(conversationId);
        }

        inMemoryTitles.put(conversationId, trimmedTitle);

        return buildInMemorySummary(conversationId, tasks);
    }

    public void deleteConversation(String conversationId) {
        if (isDatabaseEnabled()) {
            boolean deleted = conversationDatabaseRepository.deleteConversation(conversationId);

            if (!deleted) {
                throw new ConversationNotFoundException(conversationId);
            }

            return;
        }

        List<AiTask> tasks = taskService.getTasksForConversation(conversationId);

        if (tasks.isEmpty()) {
            throw new ConversationNotFoundException(conversationId);
        }

        taskService.deleteTasksForConversation(conversationId);
        inMemoryTitles.remove(conversationId);
    }

    private Map<String, List<AiTask>> groupTasksByConversation() {
        // submitTask() always assigns a conversationId, so every stored task has one.
        // getAllTasks() is already sorted newest-first; grouping into a LinkedHashMap
        // preserves that ordering as a stable tie-breaker when summaries share a
        // last-activity timestamp (LocalDateTime.now() has limited resolution).
        return taskService.getAllTasks()
                .stream()
                .collect(Collectors.groupingBy(
                        AiTask::getConversationId,
                        LinkedHashMap::new,
                        Collectors.toList()
                ));
    }

    private ConversationSummary buildInMemorySummary(String conversationId, List<AiTask> unsortedTasks) {
        List<AiTask> tasks = unsortedTasks.stream()
                .sorted(Comparator.comparing(AiTask::getCreatedAt))
                .toList();

        return toSummary(conversationId, resolveInMemoryTitle(conversationId, tasks), tasks);
    }

    private ConversationSummary buildInMemorySummary(Map.Entry<String, List<AiTask>> entry) {
        return buildInMemorySummary(entry.getKey(), entry.getValue());
    }

    private ConversationSummary toSummary(ConversationDatabaseRepository.ConversationRow row, List<AiTask> tasks) {
        return toSummary(row.id(), row.title(), tasks);
    }

    private ConversationSummary toSummary(String conversationId, String title, List<AiTask> tasks) {
        LocalDateTime createdAt = tasks.get(0).getCreatedAt();
        LocalDateTime lastActivityAt = tasks.get(tasks.size() - 1).getCreatedAt();

        return new ConversationSummary(conversationId, title, createdAt, lastActivityAt, tasks.size(), lastActivityAt);
    }

    private String resolveInMemoryTitle(String conversationId, List<AiTask> tasks) {
        String storedTitle = inMemoryTitles.get(conversationId);

        return storedTitle != null ? storedTitle : buildConversationTitle(tasks.get(0).getPrompt());
    }

    private String buildConversationTitle(String prompt) {
        // TaskService.submitTask() trims and requires a prompt before an AiTask is
        // constructed, so prompt is never null here, only possibly blank.
        if (prompt.isBlank()) {
            return "Untitled conversation";
        }

        String trimmedPrompt = prompt.trim();
        return trimmedPrompt.length() > 120
                ? trimmedPrompt.substring(0, 120)
                : trimmedPrompt;
    }

    private boolean isDatabaseEnabled() {
        return conversationDatabaseRepository.isEnabled();
    }
}
