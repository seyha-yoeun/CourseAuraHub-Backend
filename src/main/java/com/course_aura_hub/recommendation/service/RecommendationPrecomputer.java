package com.course_aura_hub.recommendation.service;

import com.course_aura_hub.recommendation.repository.RecommendationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Ranks every learner who has an enrolled or saved course and stores their top courses in
 * {@code learner_recommendations}, so reads don't run the scoring query. Reads still apply today's filters.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RecommendationPrecomputer {

    static final int BATCH_SIZE = 200;

    private static final String UPSERT = """
            insert into learner_recommendations (student_id, course_id, rank, computed_at)
            values (?, ?, ?, ?)
            on conflict (student_id, course_id) do update set rank = excluded.rank, computed_at = excluded.computed_at
            """;

    private final RecommendationRepository recommendationRepository;
    private final JdbcTemplate jdbcTemplate;

    /** Recomputes every learner's ranking, then drops rows this run didn't write. Returns the learners ranked. */
    public int precompute() {
        Timestamp runAt = Timestamp.from(Instant.now());
        int learners = 0;
        int afterId = 0;
        List<Integer> batch;
        while (!(batch = recommendationRepository.findStudentIdsWithSeeds(afterId, BATCH_SIZE)).isEmpty()) {
            List<Object[]> rows = new ArrayList<>();
            for (Integer studentId : batch) {
                List<Integer> ranked = recommendationRepository.findCourseIdsForStudent(
                        studentId, RecommendationService.MAX_LIMIT);
                for (int index = 0; index < ranked.size(); index++) {
                    rows.add(new Object[]{studentId, ranked.get(index), index + 1, runAt});
                }
            }
            if (!rows.isEmpty()) {
                jdbcTemplate.batchUpdate(UPSERT, rows);
            }
            learners += batch.size();
            afterId = batch.getLast();
        }
        // Courses that fell out of a ranking, and learners with nothing enrolled or saved any more
        int removed = jdbcTemplate.update("delete from learner_recommendations where computed_at < ?", runAt);
        log.info("Precomputed recommendations learners={} staleRowsRemoved={}", learners, removed);
        return learners;
    }
}
