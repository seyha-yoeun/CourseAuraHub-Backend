package com.course_aura_hub.lessonrating.service;

import com.course_aura_hub.common.exception.BusinessRuleException;
import com.course_aura_hub.common.exception.ForbiddenActionException;
import com.course_aura_hub.common.exception.ResourceNotFoundException;
import com.course_aura_hub.common.security.Actor;
import com.course_aura_hub.course.model.Course;
import com.course_aura_hub.course.service.CourseAccess;
import com.course_aura_hub.curriculum.model.Lesson;
import com.course_aura_hub.curriculum.repository.LessonRepository;
import com.course_aura_hub.learner.service.LearnerAccountService;
import com.course_aura_hub.lessonrating.dto.LessonRatingRequest;
import com.course_aura_hub.lessonrating.dto.LessonRatingResponse;
import com.course_aura_hub.lessonrating.dto.LessonRatingSummaryResponse;
import com.course_aura_hub.lessonrating.model.LessonRating;
import com.course_aura_hub.lessonrating.model.LessonRatingReason;
import com.course_aura_hub.lessonrating.repository.LessonRatingRepository;
import com.course_aura_hub.student.model.Student;
import com.course_aura_hub.student.repository.StudentCourseRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class LessonRatingServiceImpl implements LessonRatingService {

    private static final int COMMENTS_PER_LESSON = 3;

    private final LessonRatingRepository ratingRepository;
    private final LessonRepository lessonRepository;
    private final StudentCourseRepository studentCourseRepository;
    private final LearnerAccountService learnerAccountService;
    private final CourseAccess courseAccess;

    @Override
    @Transactional(readOnly = true)
    public Optional<LessonRatingResponse> findMine(String email, Integer lessonId) {
        return learnerAccountService.findCurrentStudent(email)
                .flatMap(student -> ratingRepository.findById(new LessonRating.Key(student.getId(), lessonId)))
                .map(LessonRatingResponse::from);
    }

    @Override
    @Transactional
    public LessonRatingResponse rate(String email, Integer lessonId, LessonRatingRequest request) {
        Lesson lesson = lessonRepository.findDetailedById(lessonId)
                .orElseThrow(() -> ResourceNotFoundException.of("Lesson", lessonId));
        Student student = learnerAccountService.currentStudent(email);
        Integer courseId = lesson.getSection().getCourse().getId();
        if (!studentCourseRepository.existsByStudentIdAndCourseId(student.getId(), courseId)) {
            throw new ForbiddenActionException("Enroll in this course to rate its lessons");
        }
        boolean helpful = request.helpful();
        LessonRatingReason reason = StringUtils.hasText(request.reason())
                ? LessonRatingReason.fromValue(request.reason())
                : null;
        if (helpful && reason != null) {
            throw new BusinessRuleException("A reason goes with a thumbs down only");
        }

        LessonRating rating = ratingRepository.findById(new LessonRating.Key(student.getId(), lessonId))
                .orElseGet(() -> LessonRating.builder().studentId(student.getId()).lessonId(lessonId).build());
        rating.setHelpful(helpful);
        rating.setReason(reason);
        rating.setComment(StringUtils.hasText(request.comment()) ? request.comment().trim() : null);
        LessonRating saved = ratingRepository.save(rating);
        log.info("Lesson rated lessonId={} studentId={} helpful={}", lessonId, student.getId(), helpful);
        return LessonRatingResponse.from(saved);
    }

    @Override
    @Transactional
    public void delete(String email, Integer lessonId) {
        learnerAccountService.findCurrentStudent(email)
                .flatMap(student -> ratingRepository.findById(new LessonRating.Key(student.getId(), lessonId)))
                .ifPresent(ratingRepository::delete);
    }

    @Override
    @Transactional(readOnly = true)
    public List<LessonRatingSummaryResponse> summary(Actor actor, String slug) {
        Course course = courseAccess.requireCourse(slug);
        courseAccess.requireManager(course, actor);

        Map<Integer, Map<String, Long>> reasons = new HashMap<>();
        ratingRepository.findReasonCountsByCourseId(course.getId()).forEach(row -> reasons
                .computeIfAbsent(row.getLessonId(), id -> new HashMap<>())
                .put(row.getReason().toLowerCase(Locale.ROOT), row.getCount()));
        Map<Integer, List<String>> comments = new HashMap<>();
        ratingRepository.findRecentCommentsByCourseId(course.getId(), COMMENTS_PER_LESSON).forEach(row -> comments
                .computeIfAbsent(row.getLessonId(), id -> new ArrayList<>())
                .add(row.getComment()));

        return ratingRepository.findTotalsByCourseId(course.getId()).stream()
                .map(totals -> {
                    long total = totals.getHelpful() + totals.getNotHelpful();
                    int percent = (int) Math.round(100.0 * totals.getHelpful() / total);
                    return new LessonRatingSummaryResponse(
                            totals.getLessonId(),
                            totals.getTitle(),
                            totals.getSectionTitle(),
                            totals.getHelpful(),
                            totals.getNotHelpful(),
                            percent,
                            total >= MIN_RATINGS_TO_FLAG && percent < FLAG_BELOW_PERCENT,
                            mostCommonFirst(reasons.getOrDefault(totals.getLessonId(), Map.of())),
                            comments.getOrDefault(totals.getLessonId(), List.of()));
                })
                // Least helpful first; among equals, the one with more unhappy learners. Stable, so curriculum order
                // breaks the remaining ties.
                .sorted(Comparator.comparingInt(LessonRatingSummaryResponse::helpfulPercent)
                        .thenComparing(Comparator.comparingLong(LessonRatingSummaryResponse::notHelpful).reversed()))
                .toList();
    }

    private static Map<String, Long> mostCommonFirst(Map<String, Long> counts) {
        Map<String, Long> ordered = new LinkedHashMap<>();
        counts.entrySet().stream()
                .sorted(Map.Entry.<String, Long>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
                .forEach(entry -> ordered.put(entry.getKey(), entry.getValue()));
        return ordered;
    }
}
