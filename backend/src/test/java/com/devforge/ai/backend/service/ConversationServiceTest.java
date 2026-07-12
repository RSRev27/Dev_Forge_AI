package com.devforge.ai.backend.service;

import com.devforge.ai.backend.dto.ConversationDetail;
import com.devforge.ai.backend.dto.ConversationSummary;
import com.devforge.ai.backend.dto.TaskSubmissionRequest;
import com.devforge.ai.backend.dto.TaskCompletionRequest;
import com.devforge.ai.backend.dto.WorkerRegistrationRequest;
import com.devforge.ai.backend.exception.ConversationNotFoundException;
import com.devforge.ai.backend.model.AiTask;
import com.devforge.ai.backend.model.WorkerNode;
import com.devforge.ai.backend.repository.ConversationDatabaseRepository;
import com.devforge.ai.backend.repository.TaskDatabaseRepository;
import com.devforge.ai.backend.repository.WorkerDatabaseRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ConversationServiceTest {

    private NodeService nodeService;
    private TaskService taskService;
    private ConversationService conversationService;

    @BeforeEach
    void setUp() {
        WorkerDatabaseRepository workerDatabaseRepository = mock(WorkerDatabaseRepository.class);
        TaskDatabaseRepository taskDatabaseRepository = mock(TaskDatabaseRepository.class);
        ConversationDatabaseRepository conversationDatabaseRepository = mock(ConversationDatabaseRepository.class);
        when(workerDatabaseRepository.isEnabled()).thenReturn(false);
        when(taskDatabaseRepository.isEnabled()).thenReturn(false);
        when(conversationDatabaseRepository.isEnabled()).thenReturn(false);

        nodeService = new NodeService(workerDatabaseRepository);
        taskService = new TaskService(nodeService, taskDatabaseRepository);
        conversationService = new ConversationService(taskService, conversationDatabaseRepository);
    }

    @Test
    void listConversationsGroupsTasksAndSortsByLastActivity() throws Exception {
        AiTask older = submitTask("older conversation", null);
        AiTask newer = submitTask("newer conversation", null);
        // Force distinct timestamps: LocalDateTime.now() resolution can tie two
        // rapid submissions, which would make the sort order test flaky.
        setField(older, "createdAt", LocalDateTime.now().minusHours(1));

        List<ConversationSummary> summaries = conversationService.listConversations();

        assertEquals(2, summaries.size());
        assertEquals(newer.getConversationId(), summaries.get(0).id());
        assertEquals(older.getConversationId(), summaries.get(1).id());
        assertEquals(1, summaries.get(0).messageCount());
    }

    @Test
    void listConversationsCountsAllTasksInTheSameConversation() {
        AiTask first = submitTask("hello", null);
        taskService.submitTask(new TaskSubmissionRequest(
                "follow up", "CHAT", null, null, first.getConversationId(), "SAME_CHAT"
        ));

        List<ConversationSummary> summaries = conversationService.listConversations();

        assertEquals(1, summaries.size());
        assertEquals(2, summaries.get(0).messageCount());
    }

    @Test
    void getConversationReturnsOrderedTasksAndDerivedTitle() {
        AiTask task = submitTask("Explain distributed systems in simple terms", null);

        ConversationDetail detail = conversationService.getConversation(task.getConversationId());

        assertEquals(task.getConversationId(), detail.id());
        assertEquals("Explain distributed systems in simple terms", detail.title());
        assertEquals(1, detail.tasks().size());
    }

    @Test
    void getConversationThrowsWhenNotFound() {
        assertThrows(ConversationNotFoundException.class, () -> conversationService.getConversation("missing"));
    }

    @Test
    void renameConversationUpdatesTitle() {
        AiTask task = submitTask("original prompt", null);

        ConversationSummary summary = conversationService.renameConversation(task.getConversationId(), "  Renamed  ");

        assertEquals("Renamed", summary.title());
        assertEquals("Renamed", conversationService.getConversation(task.getConversationId()).title());
    }

    @Test
    void renameConversationThrowsWhenNotFound() {
        assertThrows(ConversationNotFoundException.class,
                () -> conversationService.renameConversation("missing", "New title"));
    }

    @Test
    void deleteConversationRemovesItsTasks() {
        AiTask task = submitTask("delete me", null);
        String conversationId = task.getConversationId();

        conversationService.deleteConversation(conversationId);

        assertThrows(ConversationNotFoundException.class, () -> conversationService.getConversation(conversationId));
        assertTrue(taskService.getAllTasks().isEmpty());
    }

    @Test
    void deleteConversationThrowsWhenNotFound() {
        assertThrows(ConversationNotFoundException.class, () -> conversationService.deleteConversation("missing"));
    }

    @Test
    void getConversationDerivesUntitledConversationForBlankPrompt() {
        AiTask task = submitTask("   ", null);

        ConversationDetail detail = conversationService.getConversation(task.getConversationId());

        assertEquals("Untitled conversation", detail.title());
    }

    @Test
    void getConversationTruncatesLongPromptForTitle() {
        String longPrompt = "x".repeat(150);
        AiTask task = submitTask(longPrompt, null);

        ConversationDetail detail = conversationService.getConversation(task.getConversationId());

        assertEquals(120, detail.title().length());
    }

    @Test
    void completedTasksAreIncludedInConversationHistory() {
        WorkerNode worker = nodeService.registerWorker(new WorkerRegistrationRequest(
                "worker", "worker.local", 8001, 4, 8, "NONE", 0,
                List.of("llama3.2"), 0, 1
        ));
        AiTask task = submitTask("hello worker", "llama3.2");
        taskService.assignNextTaskToWorker(worker.getId());
        taskService.startTask(task.getId(), worker.getId());
        taskService.completeTask(task.getId(), new TaskCompletionRequest("hi there"));

        ConversationDetail detail = conversationService.getConversation(task.getConversationId());

        assertEquals("hi there", detail.tasks().get(0).getResult());
    }

    private void setField(Object target, String fieldName, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        field.set(target, value);
    }

    private AiTask submitTask(String prompt, String model) {
        return taskService.submitTask(new TaskSubmissionRequest(
                prompt,
                "CHAT",
                model,
                null,
                null,
                "NEW_CHAT"
        ));
    }
}
