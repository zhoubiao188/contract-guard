package com.contractguard.api;

import java.util.List;

public record CatalogResponse(
        List<ServiceCatalog> services,
        String llmMode,
        String model
) {
}
