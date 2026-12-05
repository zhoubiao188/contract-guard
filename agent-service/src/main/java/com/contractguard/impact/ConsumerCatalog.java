package com.contractguard.impact;

import java.util.List;

public record ConsumerCatalog(String source, String generatedAt, List<Consumer> consumers) {

    public ConsumerCatalog {
        consumers = consumers == null ? List.of() : List.copyOf(consumers);
    }
}
