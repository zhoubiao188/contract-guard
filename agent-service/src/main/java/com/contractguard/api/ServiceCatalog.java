package com.contractguard.api;

import java.util.List;

public record ServiceCatalog(
        String id,
        String name,
        String description,
        List<VersionInfo> versions,
        String defaultFrom,
        String defaultTo
) {
}
