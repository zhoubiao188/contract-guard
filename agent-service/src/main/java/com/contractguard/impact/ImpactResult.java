package com.contractguard.impact;

import com.contractguard.diff.ApiChange;

import java.util.List;

public record ImpactResult(List<ApiChange> changes, ImpactSummary summary) {
}
