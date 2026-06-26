package com.devforge.ai.backend.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;

public record WorkerRegistrationRequest(

        @NotBlank(message = "Worker name is required")
        @Size(max = 100, message = "Worker name must not exceed 100 characters")
        String name,

        @NotBlank(message = "Host is required")
        @Size(max = 255, message = "Host must not exceed 255 characters")
        String host,

        @Min(value = 1, message = "Port must be between 1 and 65535")
        @Max(value = 65535, message = "Port must be between 1 and 65535")
        int port,

        @Min(value = 1, message = "CPU cores must be greater than 0")
        int cpuCores,

        @Min(value = 1, message = "RAM must be greater than 0 GB")
        int ramGb,

        @Size(max = 100, message = "GPU name must not exceed 100 characters")
        String gpu,

        @Min(value = 0, message = "VRAM cannot be negative")
        int vramGb,

        List<@Size(max = 100, message = "Model name must not exceed 100 characters") String> supportedModels,

        @Min(value = 0, message = "Current load cannot be negative")
        Integer currentLoad,

        @NotNull(message = "Max concurrent tasks is required")
        @Min(value = 1, message = "Max concurrent tasks must be greater than 0")
        Integer maxConcurrentTasks
) {
}
