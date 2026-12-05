package com.course_aura_hub.common.idempotency;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import java.time.Duration;

/**
 * @param ttl               how long a key and its stored response are kept (and replayed)
 * @param inProgressTimeout a first request still unfinished after this is treated as lost (the server stopped), so
 *                          a retry may run it again
 * @param maxBodyBytes      larger request bodies are refused on idempotent endpoints (money requests are small)
 */
@ConfigurationProperties(prefix = "app.idempotency")
public record IdempotencyProperties(
        @DefaultValue("24h") Duration ttl,
        @DefaultValue("10m") Duration inProgressTimeout,
        @DefaultValue("65536") int maxBodyBytes
) {
}
