package com.course_aura_hub.auth.service;

import com.course_aura_hub.auth.config.DeviceProperties;
import com.maxmind.geoip2.DatabaseReader;
import com.maxmind.geoip2.exception.GeoIp2Exception;
import com.maxmind.geoip2.model.CityResponse;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.io.File;
import java.io.IOException;
import java.net.InetAddress;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Roughly where an IP address is ("Phnom Penh, Cambodia"), from a local MaxMind City database
 * ({@code app.security.auth.devices.geoip-database}). Lookups never leave the server, and without a database every
 * answer is empty.
 */
@Slf4j
@Component
public class IpLocator {

    private static final Pattern IP_LITERAL = Pattern.compile("^[0-9a-fA-F:.]{2,45}$");
    private static final int MAX_LENGTH = 120;

    private final DatabaseReader reader;

    public IpLocator(DeviceProperties properties) {
        this.reader = open(properties.geoipDatabase());
    }

    private static DatabaseReader open(String path) {
        if (!StringUtils.hasText(path)) {
            return null;
        }
        File file = new File(path.trim());
        try {
            DatabaseReader opened = new DatabaseReader.Builder(file).build();
            log.info("GeoIP database loaded type={}", opened.getMetadata().getDatabaseType());
            return opened;
        } catch (IOException | RuntimeException ex) {
            log.warn("GeoIP database not usable, signed-in devices show no city cause={}", ex.getClass().getSimpleName());
            return null;
        }
    }

    public boolean enabled() {
        return reader != null;
    }

    /** "City, Country", or just the country; empty for private addresses, unknown ones, or without a database. */
    public Optional<String> locate(String ipAddress) {
        if (reader == null || ipAddress == null || !IP_LITERAL.matcher(ipAddress).matches()) {
            return Optional.empty();
        }
        try {
            // An IP literal, so this never resolves a host name
            InetAddress address = InetAddress.getByName(ipAddress);
            if (address.isLoopbackAddress() || address.isSiteLocalAddress() || address.isLinkLocalAddress()
                    || address.isAnyLocalAddress()) {
                return Optional.empty();
            }
            return reader.tryCity(address).map(IpLocator::describe).filter(StringUtils::hasText);
        } catch (IOException | GeoIp2Exception | RuntimeException ex) {
            log.debug("GeoIP lookup failed cause={}", ex.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    private static String describe(CityResponse response) {
        String city = response.getCity() == null ? null : response.getCity().getName();
        String country = response.getCountry() == null ? null : response.getCountry().getName();
        String place = StringUtils.hasText(city) && StringUtils.hasText(country) ? city + ", " + country
                : StringUtils.hasText(country) ? country : city;
        return place == null || place.length() <= MAX_LENGTH ? place : place.substring(0, MAX_LENGTH);
    }

    @PreDestroy
    void close() throws IOException {
        if (reader != null) {
            reader.close();
        }
    }
}
