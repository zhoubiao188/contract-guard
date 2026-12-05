package com.contractguard.replay;

import java.util.List;

public record TrafficSampleBundle(String source, String window, List<TrafficSample> samples) {

    public TrafficSampleBundle {
        samples = samples == null ? List.of() : List.copyOf(samples);
    }
}
