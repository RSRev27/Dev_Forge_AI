package com.devforge.ai.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record TaskSubmissionRequest(

        @NotBlank(message = "Prompt is required")
        @Size(max = 10000, message = "Prompt must not exceed 10000 characters")
        String prompt,

        @NotBlank(message = "Task type is required")
        @Size(max = 50, message = "Task type must not exceed 50 characters")
        String taskType,

        @Size(max = 100, message = "Requested model must not exceed 100 characters")
        String requestedModel,

        @Size(max = 100, message = "Preferred node ID must not exceed 100 characters")
        String preferredNodeId,

        @Size(max = 100, message = "Conversation ID must not exceed 100 characters")
        String conversationId,

        @Size(max = 50, message = "Conversation mode must not exceed 50 characters")
        String conversationMode
) {
}
