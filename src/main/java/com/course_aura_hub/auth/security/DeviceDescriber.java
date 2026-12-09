package com.course_aura_hub.auth.security;

import java.util.Locale;

/**
 * Turns a user agent into something a person recognises, such as "Chrome on Windows". Deliberately small: the
 * label only helps someone spot their own devices, so the common browsers and systems are enough.
 */
public final class DeviceDescriber {

    public static final String UNKNOWN = "Unknown device";

    /** @param type desktop, mobile, tablet or unknown */
    public record Device(String label, String type) {
    }

    private DeviceDescriber() {
    }

    public static Device describe(String userAgent) {
        if (userAgent == null || userAgent.isBlank()) {
            return new Device(UNKNOWN, "unknown");
        }
        String browser = browser(userAgent);
        String system = system(userAgent);
        String label;
        if (browser != null && system != null) {
            label = browser + " on " + system;
        } else if (browser != null) {
            label = browser;
        } else if (system != null) {
            label = system;
        } else {
            label = UNKNOWN;
        }
        return new Device(label, type(userAgent, system));
    }

    // Order matters: Edge, Opera and Samsung Internet also say "Chrome", and Chrome also says "Safari"
    private static String browser(String ua) {
        if (ua.contains("Edg/") || ua.contains("EdgA/") || ua.contains("EdgiOS/")) {
            return "Edge";
        }
        if (ua.contains("OPR/") || ua.contains("Opera")) {
            return "Opera";
        }
        if (ua.contains("SamsungBrowser/")) {
            return "Samsung Internet";
        }
        if (ua.contains("Firefox/") || ua.contains("FxiOS/")) {
            return "Firefox";
        }
        if (ua.contains("Chrome/") || ua.contains("CriOS/") || ua.contains("Chromium/")) {
            return "Chrome";
        }
        if (ua.contains("Safari/") && ua.contains("Version/")) {
            return "Safari";
        }
        return null;
    }

    private static String system(String ua) {
        if (ua.contains("iPhone")) {
            return "iPhone";
        }
        if (ua.contains("iPad")) {
            return "iPad";
        }
        if (ua.contains("Android")) {
            return "Android";
        }
        if (ua.contains("Windows")) {
            return "Windows";
        }
        if (ua.contains("CrOS")) {
            return "ChromeOS";
        }
        if (ua.contains("Mac OS X") || ua.contains("Macintosh")) {
            return "macOS";
        }
        if (ua.contains("Linux")) {
            return "Linux";
        }
        return null;
    }

    private static String type(String ua, String system) {
        if ("iPad".equals(system) || ("Android".equals(system) && !ua.contains("Mobile"))) {
            return "tablet";
        }
        if ("iPhone".equals(system) || "Android".equals(system) || ua.toLowerCase(Locale.ROOT).contains("mobile")) {
            return "mobile";
        }
        return system == null ? "unknown" : "desktop";
    }
}
