package com.devforge.ai.backend.dto;

import jakarta.validation.constraints.NotBlank;

public record TaskCompletionRequest(

        @NotBlank(message = "Task result is required")
        String result
) {
}