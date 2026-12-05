package com.contractguard.replay;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;

@Component
public class TrafficSampleRepository {

    private final TrafficSampleBundle bundle;

    public TrafficSampleRepository(ObjectMapper objectMapper,
                                    @Value("${contractguard.samples-resource:demo/traffic-samples.json}")
                                    String resourcePath) {
        try (InputStream input = new ClassPathResource(resourcePath).getInputStream()) {
            this.bundle = objectMapper.readValue(input, TrafficSampleBundle.class);
        } catch (IOException e) {
            throw new IllegalStateException("无法加载流量样本: " + resourcePath, e);
        }
    }

    public TrafficSampleBundle bundle() {
        return bundle;
    }
}
