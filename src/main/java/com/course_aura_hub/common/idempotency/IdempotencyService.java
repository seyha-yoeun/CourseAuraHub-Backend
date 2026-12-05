package com.course_aura_hub.common.idempotency;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;

/** Stores Idempotency-Key requests and their responses, so a repeat gets the first answer instead of running again. */
public interface IdempotencyService {

    /** What to do with a request that carries a key. */
    sealed interface Outcome permits Started, Replay, InProgress, Mismatch {
    }

    /** First time (or a lost first try): run it, then {@link #complete} or {@link #abandon} this id. */
    record Started(long id) implements Outcome {
    }

    /** Already done: send this response again. */
    record Replay(int status, String contentType, String body) implements Outcome {
    }

    /** The first request with this key is still running. */
    record InProgress() implements Outcome {
    }

    /** The key was used for a different request (another path or body). */
    record Mismatch() implements Outcome {
    }

    Outcome begin(UUID userId, String key, String method, String path, String requestHash);

    /** Stores the response the first request got. */
    void complete(long id, int status, String contentType, String body);

    /** Frees the key (the request failed on our side), so a retry with it runs again. */
    void abandon(long id);

    /** Deletes keys older than the time to live. */
    int purgeExpired();

    /** SHA-256 of method, path and body: what makes two requests "the same". */
    static String requestHash(String method, String path, byte[] body) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update((method + " " + path + "\n").getBytes(StandardCharsets.UTF_8));
            digest.update(body);
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is not available", ex);
        }
    }
}
