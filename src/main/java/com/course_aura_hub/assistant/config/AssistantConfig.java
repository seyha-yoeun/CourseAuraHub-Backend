package com.course_aura_hub.assistant.config;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(AssistantProperties.class)
public class AssistantConfig {

    /** Only created with an API key; without one the assistant answers 503. */
    @Bean
    @ConditionalOnExpression("'${app.assistant.api-key:}' != ''")
    public AnthropicClient anthropicClient(AssistantProperties properties) {
        // The SDK waits up to 10 minutes by default; an answer that slow is no use to a learner
        return AnthropicOkHttpClient.builder()
                .apiKey(properties.apiKey())
                .timeout(properties.timeout())
                .maxRetries(properties.maxRetries())
                .build();
    }
}
