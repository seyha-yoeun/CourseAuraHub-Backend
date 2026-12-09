package com.course_aura_hub.common.i18n;

import java.util.Locale;

/** Languages the backend writes emails and notifications in. English is the source text. */
public enum Language {
    EN,
    KM;

    public String code() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** "km", "km-KH" or "KM" give Khmer, "en..." English; anything else is null. */
    public static Language parse(String value) {
        if (value == null) {
            return null;
        }
        String tag = value.trim().toLowerCase(Locale.ROOT);
        if (tag.startsWith("km")) {
            return KM;
        }
        return tag.startsWith("en") ? EN : null;
    }

    /** The first language of an Accept-Language header, if it is one of ours. */
    public static Language fromAcceptLanguage(String header) {
        if (header == null || header.isBlank()) {
            return null;
        }
        return parse(header.split(",")[0].split(";")[0]);
    }
}
