package com.contractguard.impact;

import java.util.List;

public record EndpointImpact(String endpoint, List<String> changeIds, List<String> notes) {

    public EndpointImpact {
        changeIds = changeIds == null ? List.of() : List.copyOf(changeIds);
        notes = notes == null ? List.of() : List.copyOf(notes);
    }
}
