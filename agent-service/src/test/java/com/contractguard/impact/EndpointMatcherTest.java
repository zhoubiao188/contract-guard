package com.contractguard.impact;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class EndpointMatcherTest {

    private final EndpointMatcher matcher = new EndpointMatcher();

    @Test
    void matchesTemplateAgainstConcretePath() {
        assertThat(matcher.matches("/api/v1/orders/{orderId}", "/api/v1/orders/O-1001")).isTrue();
    }

    @Test
    void matchesTwoTemplates() {
        assertThat(matcher.matches("/api/v1/orders/{orderId}", "/api/v1/orders/{id}")).isTrue();
    }

    @Test
    void rejectsDifferentSegmentCountAndLiterals() {
        assertThat(matcher.matches("/api/v1/orders/{id}", "/api/v1/orders/O-1/items")).isFalse();
        assertThat(matcher.matches("/api/v1/orders/{id}", "/api/v2/orders/O-1")).isFalse();
    }
}
