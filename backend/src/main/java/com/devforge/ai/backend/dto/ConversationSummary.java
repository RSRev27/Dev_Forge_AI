package com.devforge.ai.backend.dto;

import java.time.LocalDateTime;

public record ConversationSummary(
        String id,
        String title,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        int messageCount,
        LocalDateTime lastActivityAt
) {
}
