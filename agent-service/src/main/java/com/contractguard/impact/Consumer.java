package com.contractguard.impact;

import java.util.List;

public record Consumer(
        String service,
        String team,
        String criticality,
        int rps,
        String owner,
        List<ConsumerEndpoint> endpoints
) {

    public Consumer {
        endpoints = endpoints == null ? List.of() : List.copyOf(endpoints);
    }
}
