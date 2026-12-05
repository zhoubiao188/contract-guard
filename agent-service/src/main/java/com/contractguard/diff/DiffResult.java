package com.contractguard.diff;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

public record DiffResult(List<ApiChange> changes) {

    public List<ApiChange> breakingChanges() {
        List<ApiChange> result = new ArrayList<>();
        for (ApiChange change : changes) {
            if (change.breaking()) {
                result.add(change);
            }
        }
        return result;
    }

    public int breakingCount() {
        return breakingChanges().size();
    }

    public Map<Severity, Integer> countBySeverity() {
        Map<Severity, Integer> counts = new EnumMap<>(Severity.class);
        for (Severity severity : Severity.values()) {
            counts.put(severity, 0);
        }
        for (ApiChange change : changes) {
            counts.merge(change.severity(), 1, Integer::sum);
        }
        return counts;
    }

    public int count(Severity severity) {
        int count = 0;
        for (ApiChange change : changes) {
            if (change.severity() == severity) {
                count++;
            }
        }
        return count;
    }
}
