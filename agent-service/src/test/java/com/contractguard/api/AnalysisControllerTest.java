package com.contractguard.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "contractguard.agent.step-delay-ms=0")
@AutoConfigureMockMvc
class AnalysisControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void catalogExposesDemoService() throws Exception {
        mockMvc.perform(get("/api/catalog"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.services[0].id").value("order-api"))
                .andExpect(jsonPath("$.services[0].defaultFrom").value("v2.7.0"))
                .andExpect(jsonPath("$.model").value("deterministic-mock"));
    }

    @Test
    void analysisReachesPolicyBlockedReport() throws Exception {
        MvcResult start = mockMvc.perform(post("/api/analyses")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"serviceId":"order-api","fromVersion":"v2.7.0","toVersion":"v2.8.0"}
                                """))
                .andExpect(status().isAccepted())
                .andReturn();

        String id = objectMapper.readTree(start.getResponse().getContentAsString())
                .path("id").asText();

        JsonNode report = null;
        for (int i = 0; i < 100; i++) {
            MvcResult view = mockMvc.perform(get("/api/analyses/" + id))
                    .andExpect(status().isOk())
                    .andReturn();
            JsonNode body = objectMapper.readTree(view.getResponse().getContentAsString());
            if (body.has("verdict")) {
                report = body;
                break;
            }
            Thread.sleep(100);
        }

        assertThat(report).isNotNull();
        assertThat(report.path("verdict").asText()).isEqualTo("BLOCK");
        assertThat(report.path("verdictSource").asText()).isEqualTo("POLICY_OVERRIDE");
        assertThat(report.path("riskScore").asInt()).isEqualTo(92);
        assertThat(report.path("changes")).hasSize(10);
        assertThat(report.path("replay").path("failed").asInt()).isEqualTo(5);
    }

    @Test
    void unknownServiceIsRejected() throws Exception {
        mockMvc.perform(post("/api/analyses")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"serviceId":"nope","fromVersion":"v2.7.0","toVersion":"v2.8.0"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("未知服务: nope"));
    }
}
