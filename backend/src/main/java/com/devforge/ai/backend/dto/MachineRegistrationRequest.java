package com.devforge.ai.backend.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record MachineRegistrationRequest(

        @NotBlank(message = "Machine name is required")
        @Size(max = 100, message = "Machine name must not exceed 100 characters")
        String name,

        @NotBlank(message = "Host is required")
        @Size(max = 255, message = "Host must not exceed 255 characters")
        String host,

        @Min(value = 1, message = "Port must be between 1 and 65535")
        @Max(value = 65535, message = "Port must be between 1 and 65535")
        int port,

        @Min(value = 1, message = "CPU cores must be at least 1")
        int cpuCores,

        @Min(value = 1, message = "RAM must be at least 1 GB")
        int ramGb,

        @Size(max = 100, message = "GPU name must not exceed 100 characters")
        String gpu,

        @Min(value = 0, message = "VRAM cannot be negative")
        int vramGb
) {
}