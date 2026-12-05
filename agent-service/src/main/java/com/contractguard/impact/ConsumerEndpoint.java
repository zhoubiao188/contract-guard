package com.contractguard.impact;

import java.util.List;

public record ConsumerEndpoint(String endpoint, List<String> reads, List<String> writes) {

    public ConsumerEndpoint {
        reads = reads == null ? List.of() : List.copyOf(reads);
        writes = writes == null ? List.of() : List.copyOf(writes);
    }

    public String method() {
        int space = endpoint.indexOf(' ');
        return space < 0 ? "" : endpoint.substring(0, space).toUpperCase();
    }

    public String path() {
        int space = endpoint.indexOf(' ');
        return space < 0 ? endpoint : endpoint.substring(space + 1).trim();
    }
}
