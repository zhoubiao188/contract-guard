package com.contractguard.impact;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;

@Component
public class ConsumerRegistry {

    private final ConsumerCatalog catalog;

    public ConsumerRegistry(ObjectMapper objectMapper,
                            @Value("${contractguard.consumers-resource:demo/consumers.json}") String resourcePath) {
        this.catalog = load(objectMapper, resourcePath);
    }

    private ConsumerCatalog load(ObjectMapper objectMapper, String resourcePath) {
        try (InputStream input = new ClassPathResource(resourcePath).getInputStream()) {
            return objectMapper.readValue(input, ConsumerCatalog.class);
        } catch (IOException e) {
            throw new IllegalStateException("无法加载消费方依赖数据: " + resourcePath, e);
        }
    }

    public ConsumerCatalog catalog() {
        return catalog;
    }
}
