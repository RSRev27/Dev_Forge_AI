package com.devforge.ai.backend.service;

import com.devforge.ai.backend.dto.ConversationDetail;
import com.devforge.ai.backend.dto.ConversationSummary;
import com.devforge.ai.backend.exception.ConversationNotFoundException;
import com.devforge.ai.backend.model.AiTask;
import com.devforge.ai.backend.repository.ConversationDatabaseRepository;
import com.devforge.ai.backend.repository.TaskDatabaseRepository;
import com.devforge.ai.backend.repository.WorkerDatabaseRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ConversationServiceDatabaseModeTest {

    private ConversationDatabaseRepository conversationDatabaseRepository;
    private ConversationService conversationService;

    @BeforeEach
    void setUp() {
        WorkerDatabaseRepository workerDatabaseRepository = mock(WorkerDatabaseRepository.class);
        TaskDatabaseRepository taskDatabaseRepository = mock(TaskDatabaseRepository.class);
        conversationDatabaseRepository = mock(ConversationDatabaseRepository.class);
        when(workerDatabaseRepository.isEnabled()).thenReturn(true);
        when(taskDatabaseRepository.isEnabled()).thenReturn(true);
        when(conversationDatabaseRepository.isEnabled()).thenReturn(true);

        NodeService nodeService = new NodeService(workerDatabaseRepository);
        TaskService taskService = new TaskService(nodeService, taskDatabaseRepository);
        conversationService = new ConversationService(taskService, conversationDatabaseRepository);
    }

    @Test
    void listConversationsDelegatesToRepository() {
        ConversationSummary summary = new ConversationSummary(
                "conversation-1", "hello", LocalDateTime.now(), LocalDateTime.now(), 1, LocalDateTime.now()
        );
        when(conversationDatabaseRepository.findAllSummaries()).thenReturn(List.of(summary));

        assertEquals(List.of(summary), conversationService.listConversations());
    }

    @Test
    void getConversationReturnsDetailFromRepository() {
        LocalDateTime now = LocalDateTime.now();
        ConversationDatabaseRepository.ConversationRow row =
                new ConversationDatabaseRepository.ConversationRow("conversation-1", "hello", now, now);
        AiTask task = task("task-1", "conversation-1");
        when(conversationDatabaseRepository.findConversationById("conversation-1")).thenReturn(Optional.of(row));
        when(conversationDatabaseRepository.findTasksByConversationId("conversation-1")).thenReturn(List.of(task));

        ConversationDetail detail = conversationService.getConversation("conversation-1");

        assertEquals("conversation-1", detail.id());
        assertEquals("hello", detail.title());
        assertEquals(List.of(task), detail.tasks());
    }

    @Test
    void getConversationThrowsWhenRepositoryHasNoMatch() {
        when(conversationDatabaseRepository.findConversationById("missing")).thenReturn(Optional.empty());

        assertThrows(ConversationNotFoundException.class, () -> conversationService.getConversation("missing"));
    }

    @Test
    void renameConversationReturnsUpdatedSummary() {
        LocalDateTime now = LocalDateTime.now();
        ConversationDatabaseRepository.ConversationRow row =
                new ConversationDatabaseRepository.ConversationRow("conversation-1", "Renamed", now, now);
        AiTask task = task("task-1", "conversation-1");
        when(conversationDatabaseRepository.renameConversation("conversation-1", "Renamed")).thenReturn(true);
        when(conversationDatabaseRepository.findConversationById("conversation-1")).thenReturn(Optional.of(row));
        when(conversationDatabaseRepository.findTasksByConversationId("conversation-1")).thenReturn(List.of(task));

        ConversationSummary summary = conversationService.renameConversation("conversation-1", "Renamed");

        assertEquals("Renamed", summary.title());
    }

    @Test
    void renameConversationThrowsWhenConversationDisappearsAfterRename() {
        when(conversationDatabaseRepository.renameConversation("conversation-1", "title")).thenReturn(true);
        when(conversationDatabaseRepository.findConversationById("conversation-1")).thenReturn(Optional.empty());

        assertThrows(ConversationNotFoundException.class,
                () -> conversationService.renameConversation("conversation-1", "title"));
    }

    @Test
    void renameConversationThrowsWhenRepositoryReportsNoRowsUpdated() {
        when(conversationDatabaseRepository.renameConversation("missing", "title")).thenReturn(false);

        assertThrows(ConversationNotFoundException.class,
                () -> conversationService.renameConversation("missing", "title"));
    }

    @Test
    void deleteConversationThrowsWhenRepositoryReportsNothingDeleted() {
        when(conversationDatabaseRepository.deleteConversation("missing")).thenReturn(false);

        assertThrows(ConversationNotFoundException.class, () -> conversationService.deleteConversation("missing"));
    }

    @Test
    void deleteConversationSucceedsWhenRepositoryDeletesRow() {
        when(conversationDatabaseRepository.deleteConversation("conversation-1")).thenReturn(true);

        assertDoesNotThrow(() -> conversationService.deleteConversation("conversation-1"));
    }

    private AiTask task(String id, String conversationId) {
        LocalDateTime now = LocalDateTime.now();
        return new AiTask(
                id, "prompt", "CHAT", "llama3.2", null, conversationId, "NEW_CHAT",
                null, com.devforge.ai.backend.model.TaskStatus.COMPLETED, "result", null,
                now, now, now, now
        );
    }
}
