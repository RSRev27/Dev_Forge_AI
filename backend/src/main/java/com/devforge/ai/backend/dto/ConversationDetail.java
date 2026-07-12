package com.devforge.ai.backend.dto;

import com.devforge.ai.backend.model.AiTask;

import java.time.LocalDateTime;
import java.util.List;

public record ConversationDetail(
        String id,
        String title,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        List<AiTask> tasks
) {
}
