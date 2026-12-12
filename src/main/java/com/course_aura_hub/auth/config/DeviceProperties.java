package com.course_aura_hub.auth.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Signed-in devices.
 *
 * @param newDeviceAlerts email the account owner when it signs in on a device it hasn't used before
 * @param securityUrl     frontend page listing signed-in devices, linked from the alert
 * @param geoipDatabase   path to a MaxMind GeoLite2/GeoIP2 City database (.mmdb); blank shows no city
 */
@ConfigurationProperties(prefix = "app.security.auth.devices")
public record DeviceProperties(
        @DefaultValue("true") boolean newDeviceAlerts,
        @DefaultValue("http://localhost:3000/account/security") String securityUrl,
        @DefaultValue("") String geoipDatabase
) {
}
