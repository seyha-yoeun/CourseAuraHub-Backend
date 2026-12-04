package com.course_aura_hub.common.health;

import com.course_aura_hub.auth.IntegrationTestBase;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.assertj.core.api.Assertions.assertThat;

/** Health checks and metrics answer on the management port only, without signing in. */
class HealthAndMetricsIntegrationTest extends IntegrationTestBase {

    private static final HttpClient HTTP = HttpClient.newHttpClient();

    @Autowired
    private Environment environment;

    @Test
    void livenessAndReadiness_areUp() throws Exception {
        HttpResponse<String> liveness = get(managementPort(), "/actuator/health/liveness");
        assertThat(liveness.statusCode()).isEqualTo(200);
        assertThat(liveness.body()).contains("\"status\":\"UP\"");

        HttpResponse<String> readiness = get(managementPort(), "/actuator/health/readiness");
        assertThat(readiness.statusCode()).isEqualTo(200);
        assertThat(readiness.body()).contains("\"status\":\"UP\"");
    }

    @Test
    void prometheus_publishesJvmHttpAndOutboxMetrics() throws Exception {
        // Something to count first
        get(managementPort(), "/actuator/health/liveness");

        HttpResponse<String> metrics = get(managementPort(), "/actuator/prometheus");
        assertThat(metrics.statusCode()).isEqualTo(200);
        assertThat(metrics.body())
                .contains("jvm_memory_used_bytes")
                .contains("hikaricp_connections_active")
                .contains("email_outbox_emails{")
                .contains("application=\"course-aura-hub\"");
    }

    @Test
    void actuator_isNotServedOnTheApiPort() throws Exception {
        int apiPort = environment.getRequiredProperty("local.server.port", Integer.class);
        assertThat(get(apiPort, "/actuator/health").statusCode()).isNotEqualTo(200);
        assertThat(get(apiPort, "/actuator/prometheus").statusCode()).isNotEqualTo(200);
    }

    private int managementPort() {
        return environment.getRequiredProperty("local.management.port", Integer.class);
    }

    private static HttpResponse<String> get(int port, String path) throws Exception {
        return HTTP.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).GET().build(),
                HttpResponse.BodyHandlers.ofString());
    }
}
