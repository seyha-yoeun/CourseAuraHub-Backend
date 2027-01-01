package com.course_aura_hub.video.service;

import com.course_aura_hub.file.storage.ObjectStore;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Copies the text of new and replaced caption files into the database, where it can be searched. */
@Slf4j
@Component
public class TranscriptIndexer {

    private static final int BATCH = 200;

    private final ObjectStore objectStore;
    private final JdbcTemplate jdbcTemplate;
    private final TransactionTemplate transaction;

    public TranscriptIndexer(ObjectStore objectStore, JdbcTemplate jdbcTemplate, PlatformTransactionManager transactionManager) {
        this.objectStore = objectStore;
        this.jdbcTemplate = jdbcTemplate;
        this.transaction = new TransactionTemplate(transactionManager);
    }

    private record Caption(Integer id, String fileRef) {
    }

    public void indexPending() {
        List<Caption> pending = jdbcTemplate.query("""
                select id, file_ref from lesson_captions
                where indexed_ref is distinct from file_ref and index_after <= now()
                order by index_after, id limit ?
                """, (rs, row) -> new Caption(rs.getInt("id"), rs.getString("file_ref")), BATCH);
        for (Caption caption : pending) {
            try {
                // The file is read outside the transaction, so a slow store holds no database locks
                String key = caption.fileRef().substring(VideoServiceImpl.STORAGE_PREFIX.length());
                byte[] vtt = objectStore.read(key, VideoServiceImpl.MAX_CAPTION_BYTES);
                List<WebVtt.Passage> passages = WebVtt.passages(new String(vtt, StandardCharsets.UTF_8));
                transaction.executeWithoutResult(status -> save(caption, passages));
            } catch (RuntimeException ex) {
                log.warn("Caption not indexed captionId={}: {}", caption.id(), ex.getMessage());
                // 5 minutes, 20 minutes, 80 minutes... up to a day, as the file may be missing for good
                jdbcTemplate.update("""
                        update lesson_captions set index_attempts = index_attempts + 1,
                            index_after = now() + least(interval '1 day', interval '5 minutes' * power(4, least(index_attempts, 5)))
                        where id = ? and file_ref = ? and indexed_ref is distinct from file_ref
                        """, caption.id(), caption.fileRef());
            }
        }
    }

    private void save(Caption caption, List<WebVtt.Passage> passages) {
        // Also locks the caption. Nothing to do when it was removed or got another file in the meantime
        int current = jdbcTemplate.update("update lesson_captions set indexed_ref = file_ref, index_attempts = 0 where id = ? and file_ref = ?",
                caption.id(), caption.fileRef());
        if (current == 0) {
            return;
        }
        jdbcTemplate.update("delete from lesson_caption_passages where caption_id = ?", caption.id());
        List<Object[]> rows = new ArrayList<>();
        for (WebVtt.Passage passage : passages) {
            rows.add(new Object[]{caption.id(), rows.size(), passage.startSeconds(), passage.text()});
        }
        jdbcTemplate.batchUpdate("insert into lesson_caption_passages (caption_id, position, start_seconds, text) values (?, ?, ?, ?)", rows);
    }
}
