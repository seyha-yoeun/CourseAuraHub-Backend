package com.course_aura_hub.file.storage;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Download links name the file twice: a safe ASCII name, and the exact one for browsers that read RFC 5987. */
class S3ObjectStoreDispositionTest {

    @Test
    void plainNames_stayAsTheyAre() {
        assertThat(S3ObjectStore.attachmentDisposition("notes v2.pdf"))
                .isEqualTo("attachment; filename=\"notes v2.pdf\"; filename*=UTF-8''notes%20v2.pdf");
    }

    @Test
    void khmerQuotesAndBackslashes_areSafe() {
        assertThat(S3ObjectStore.attachmentDisposition("មេរៀន\"1\\.pdf"))
                // Five Khmer letters, the quote and the backslash each become _
                .startsWith("attachment; filename=\"______1_.pdf\"")
                .contains("filename*=UTF-8''%E1%9E%98");
        assertThat(S3ObjectStore.attachmentDisposition(null)).contains("filename=\"download\"");
    }
}
