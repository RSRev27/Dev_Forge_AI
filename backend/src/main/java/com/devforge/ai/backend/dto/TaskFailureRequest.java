package com.devforge.ai.backend.dto;

import jakarta.validation.constraints.NotBlank;

public record TaskFailureRequest(

        @NotBlank(message = "Error message is required")
        String errorMessage
) {
}