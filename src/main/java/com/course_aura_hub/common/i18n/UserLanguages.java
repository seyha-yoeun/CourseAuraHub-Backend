package com.course_aura_hub.common.i18n;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Which language to write to someone in: their own choice, or else the platform default. */
@Component
@RequiredArgsConstructor
public class UserLanguages {

    private final NamedParameterJdbcTemplate jdbc;

    public Language platformDefault() {
        List<String> found = jdbc.queryForList(
                "select default_language from platform_settings order by id limit 1", Map.of(), String.class);
        Language language = found.isEmpty() ? null : Language.parse(found.getFirst());
        return language == null ? Language.EN : language;
    }

    /** One entry per known user; callers fall back to {@link #platformDefault()} for anyone missing. */
    public Map<UUID, Language> of(Collection<UUID> userIds) {
        Map<UUID, Language> languages = new HashMap<>();
        if (userIds.isEmpty()) {
            return languages;
        }
        Language fallback = platformDefault();
        jdbc.query("select id, language from users where id in (:ids)", new MapSqlParameterSource("ids", userIds), rs -> {
            Language chosen = Language.parse(rs.getString("language"));
            languages.put(rs.getObject("id", UUID.class), chosen == null ? fallback : chosen);
        });
        return languages;
    }

    public Language of(UUID userId) {
        return userId == null ? platformDefault() : of(List.of(userId)).getOrDefault(userId, platformDefault());
    }

    /** The account's language for this address, or the platform default when there's no account (yet) or no choice. */
    public Language ofEmail(String email) {
        return ofEmail(email, null);
    }

    /**
     * Like {@link #ofEmail(String)}, but an address without an account gets {@code noAccount}, such as the language of
     * the person who invited them.
     */
    public Language ofEmail(String email, Language noAccount) {
        List<String> found = email == null ? List.of()
                : jdbc.queryForList("select coalesce(language, '') from users where lower(email) = lower(:email)",
                        new MapSqlParameterSource("email", email.trim()), String.class);
        if (found.isEmpty() && noAccount != null) {
            return noAccount;
        }
        Language chosen = found.isEmpty() ? null : Language.parse(found.getFirst());
        return chosen == null ? platformDefault() : chosen;
    }
}
