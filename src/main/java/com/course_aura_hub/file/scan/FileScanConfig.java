package com.course_aura_hub.file.scan;

import com.course_aura_hub.common.resilience.CircuitBreakers;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(FileScanProperties.class)
public class FileScanConfig {

    /** ClamAV when app.file-scan.enabled, otherwise nothing is scanned. */
    @Bean
    public MalwareScanner malwareScanner(FileScanProperties properties, CircuitBreakers breakers) {
        return properties.enabled()
                ? new ClamdScanner(properties, breakers.get("virus-scanner"))
                : new DisabledMalwareScanner();
    }
}
