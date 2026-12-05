package com.contractguard.policy;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;

@Component
public class PolicyRepository {

    private final PolicyConfig config;

    public PolicyRepository(ObjectMapper objectMapper,
                            @Value("${contractguard.policy-resource:demo/policy.json}") String resourcePath) {
        try (InputStream input = new ClassPathResource(resourcePath).getInputStream()) {
            this.config = objectMapper.readValue(input, PolicyConfig.class);
        } catch (IOException e) {
            throw new IllegalStateException("无法加载发布策略: " + resourcePath, e);
        }
    }

    public PolicyConfig config() {
        return config;
    }
}
