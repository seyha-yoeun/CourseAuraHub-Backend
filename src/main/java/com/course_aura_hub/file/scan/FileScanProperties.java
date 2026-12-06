package com.course_aura_hub.file.scan;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.unit.DataSize;

import java.time.Duration;

/**
 * Virus scanning of uploads with a ClamAV daemon (clamd).
 *
 * @param maxSize  files larger than this are accepted unscanned (lesson videos); keep it at or below clamd's
 *                 StreamMaxLength (25 MB by default), or clamd refuses the stream
 * @param failOpen when clamd can't answer: false refuses the upload (503, safe), true accepts it unscanned
 */
@ConfigurationProperties(prefix = "app.file-scan")
public record FileScanProperties(
        @DefaultValue("false") boolean enabled,
        @DefaultValue("localhost") String host,
        @DefaultValue("3310") int port,
        @DefaultValue("2s") Duration connectTimeout,
        @DefaultValue("60s") Duration readTimeout,
        @DefaultValue("25MB") DataSize maxSize,
        @DefaultValue("false") boolean failOpen
) {
}
