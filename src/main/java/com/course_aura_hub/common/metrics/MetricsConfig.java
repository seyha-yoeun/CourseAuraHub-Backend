package com.course_aura_hub.common.metrics;

import io.micrometer.core.instrument.Meter;
import io.micrometer.core.instrument.Tag;
import io.micrometer.core.instrument.config.MeterFilter;
import io.micrometer.core.instrument.distribution.DistributionStatisticConfig;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/**
 * Metrics settings that apply to every meter registry (Prometheus on the management port). Done with Micrometer's
 * own MeterFilters, which Spring Boot applies to each registry it creates.
 */
@Configuration
public class MetricsConfig {

    /** Every metric carries application="course-aura-hub", so dashboards can tell this service apart. */
    @Bean
    public MeterFilter applicationTag(@Value("${spring.application.name}") String application) {
        return MeterFilter.commonTags(List.of(Tag.of("application", application)));
    }

    /** Histogram buckets for API request times, so Prometheus can work out p95 and p99 latency. */
    @Bean
    public MeterFilter requestLatencyHistogram() {
        return new MeterFilter() {
            @Override
            public DistributionStatisticConfig configure(Meter.Id id, DistributionStatisticConfig config) {
                if (!id.getName().equals("http.server.requests")) {
                    return config;
                }
                return DistributionStatisticConfig.builder().percentilesHistogram(true).build().merge(config);
            }
        };
    }
}
