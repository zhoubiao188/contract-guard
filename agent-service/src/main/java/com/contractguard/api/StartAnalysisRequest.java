package com.contractguard.api;

import jakarta.validation.constraints.NotBlank;

public record StartAnalysisRequest(
        @NotBlank String serviceId,
        @NotBlank String fromVersion,
        @NotBlank String toVersion
) {
}
