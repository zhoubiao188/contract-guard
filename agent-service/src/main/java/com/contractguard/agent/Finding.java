package com.contractguard.agent;

import com.contractguard.diff.Severity;

import java.util.List;

public record Finding(
        String id,
        Severity severity,
        String title,
        String detail,
        List<String> evidence
) {

    public Finding {
        evidence = evidence == null ? List.of() : List.copyOf(evidence);
    }
}
