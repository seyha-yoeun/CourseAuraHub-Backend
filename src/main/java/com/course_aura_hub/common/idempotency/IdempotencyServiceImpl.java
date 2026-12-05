package com.course_aura_hub.common.idempotency;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

/**
 * Each statement runs on its own (no transaction around them): the key is claimed and committed before the
 * request runs, so a duplicate arriving at the same moment sees it in progress, and the money action keeps its own
 * transaction untouched.
 */
@Service
@RequiredArgsConstructor
public class IdempotencyServiceImpl implements IdempotencyService {

    private record Existing(long id, String requestHash, String status, Integer responseStatus, String contentType,
                            String body, boolean expired, boolean stale) {
    }

    private final NamedParameterJdbcTemplate jdbc;
    private final IdempotencyProperties properties;

    @Override
    public Outcome begin(UUID userId, String key, String method, String path, String requestHash) {
        MapSqlParameterSource params = new MapSqlParameterSource("userId", userId)
                .addValue("key", key)
                .addValue("method", method)
                .addValue("path", path)
                .addValue("hash", requestHash)
                .addValue("ttlSeconds", properties.ttl().toSeconds())
                .addValue("timeoutSeconds", properties.inProgressTimeout().toSeconds());
        // Twice at most: an expired row is deleted once, then the key starts afresh
        for (int round = 0; round < 2; round++) {
            List<Long> inserted = jdbc.queryForList("""
                    insert into idempotency_keys (user_id, idempotency_key, method, path, request_hash)
                    values (:userId, :key, :method, :path, :hash)
                    on conflict (user_id, idempotency_key) do nothing
                    returning id
                    """, params, Long.class);
            if (!inserted.isEmpty()) {
                return new Started(inserted.getFirst());
            }
            List<Existing> found = jdbc.query("""
                    select id, request_hash, status, response_status, response_content_type, response_body,
                           created_at < now() - make_interval(secs => :ttlSeconds) as expired,
                           updated_at < now() - make_interval(secs => :timeoutSeconds) as stale
                    from idempotency_keys
                    where user_id = :userId and idempotency_key = :key
                    """, params, (rs, row) -> new Existing(rs.getLong("id"), rs.getString("request_hash"),
                    rs.getString("status"), (Integer) rs.getObject("response_status"), rs.getString("response_content_type"),
                    rs.getString("response_body"), rs.getBoolean("expired"), rs.getBoolean("stale")));
            if (found.isEmpty()) {
                // Deleted (purged or abandoned) between the two statements: claim it again
                continue;
            }
            Existing existing = found.getFirst();
            if (existing.expired()) {
                jdbc.update("delete from idempotency_keys where id = :id", new MapSqlParameterSource("id", existing.id()));
                continue;
            }
            if (!existing.requestHash().equals(requestHash)) {
                return new Mismatch();
            }
            if ("COMPLETED".equals(existing.status()) && existing.responseStatus() != null) {
                return new Replay(existing.responseStatus(), existing.contentType(), existing.body());
            }
            if (existing.stale()) {
                // The first try never finished (its server stopped): this retry takes it over
                List<Long> taken = jdbc.queryForList("""
                        update idempotency_keys set updated_at = now()
                        where id = :id and status = 'IN_PROGRESS'
                          and updated_at < now() - make_interval(secs => :timeoutSeconds)
                        returning id
                        """, new MapSqlParameterSource("id", existing.id())
                        .addValue("timeoutSeconds", properties.inProgressTimeout().toSeconds()), Long.class);
                if (!taken.isEmpty()) {
                    return new Started(taken.getFirst());
                }
            }
            return new InProgress();
        }
        return new InProgress();
    }

    @Override
    public void complete(long id, int status, String contentType, String body) {
        jdbc.update("""
                update idempotency_keys
                set status = 'COMPLETED', response_status = :status, response_content_type = :contentType,
                    response_body = :body, updated_at = now()
                where id = :id and status = 'IN_PROGRESS'
                """, new MapSqlParameterSource("id", id).addValue("status", status)
                .addValue("contentType", contentType).addValue("body", body));
    }

    @Override
    public void abandon(long id) {
        jdbc.update("delete from idempotency_keys where id = :id and status = 'IN_PROGRESS'",
                new MapSqlParameterSource("id", id));
    }

    @Override
    public int purgeExpired() {
        return jdbc.update("delete from idempotency_keys where created_at < now() - make_interval(secs => :ttlSeconds)",
                new MapSqlParameterSource("ttlSeconds", properties.ttl().toSeconds()));
    }
}
