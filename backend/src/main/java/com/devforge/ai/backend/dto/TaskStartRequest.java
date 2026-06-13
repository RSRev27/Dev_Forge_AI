package com.devforge.ai.backend.dto;

import jakarta.validation.constraints.NotBlank;

public record TaskStartRequest(

        @NotBlank(message = "Node ID is required")
        String nodeId
) {
}