package com.contractguard.impact;

import java.util.List;

public record ConsumerImpact(
        String service,
        String team,
        String criticality,
        int rps,
        String owner,
        List<EndpointImpact> endpoints
) {

    public ConsumerImpact {
        endpoints = endpoints == null ? List.of() : List.copyOf(endpoints);
    }
}
