package com.devforge.ai.backend.dto;

import jakarta.validation.constraints.NotBlank;

public record WorkerTaskNextRequest(

        @NotBlank(message = "Worker ID is required")
        String workerId
) {
}
