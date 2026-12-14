package com.course_aura_hub.recommendation.service;

import com.course_aura_hub.common.exception.ResourceNotFoundException;
import com.course_aura_hub.course.dto.CourseResponse;
import com.course_aura_hub.course.mapper.CourseAssembler;
import com.course_aura_hub.course.model.Course;
import com.course_aura_hub.course.model.CourseStatus;
import com.course_aura_hub.course.repository.CourseRepository;
import com.course_aura_hub.learner.service.LearnerAccountService;
import com.course_aura_hub.recommendation.dto.RecommendationDtos;
import com.course_aura_hub.recommendation.repository.RecommendationRepository;
import com.course_aura_hub.student.model.Student;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RecommendationServiceImpl implements RecommendationService {

    // Matches no student, so the query falls back to popular courses
    private static final int NO_STUDENT = -1;
    // A learner with fewer enrolled or saved courses than this gets trending courses mixed in
    static final int NEW_LEARNER_SEEDS = 3;
    // Every third suggestion for a new learner is a trending course
    static final int TRENDING_EVERY = 3;
    static final Duration TRENDING_WINDOW = Duration.ofDays(14);
    // The nightly ranking is used while it is this fresh; after that the live query takes over
    static final Duration PRECOMPUTED_MAX_AGE = Duration.ofHours(48);

    private final RecommendationRepository recommendationRepository;
    private final CourseRepository courseRepository;
    private final CourseAssembler courseAssembler;
    private final LearnerAccountService learnerAccountService;

    @Override
    public List<CourseResponse> related(String slug, Integer limit) {
        Course course = courseRepository.findBySlug(slug)
                .filter(found -> found.getStatus() == CourseStatus.PUBLISHED)
                .orElseThrow(() -> ResourceNotFoundException.of("Course", slug));
        List<Integer> ids = recommendationRepository.findRelatedCourseIds(
                course.getId(), course.getCategory(), clamp(limit, DEFAULT_LIMIT, MAX_LIMIT));
        log.debug("Related courses for slug={} count={}", slug, ids.size());
        return load(ids);
    }

    @Override
    public List<CourseResponse> forLearner(String email, Integer limit) {
        int studentId = learnerAccountService.findCurrentStudent(email)
                .map(Student::getId)
                .orElse(NO_STUDENT);
        int size = clamp(limit, DEFAULT_LIMIT, MAX_LIMIT);
        long seeds = studentId == NO_STUDENT ? 0 : recommendationRepository.countSeeds(studentId);

        List<Integer> own = ownSuggestions(studentId, size);
        List<Integer> ids = own;
        if (seeds < NEW_LEARNER_SEEDS) {
            List<Integer> trending = recommendationRepository.findTrendingCourseIds(
                    studentId, Instant.now().minus(TRENDING_WINDOW), size);
            ids = seeds == 0
                    ? RecommendationMix.trendingFirst(trending, own, size)
                    : RecommendationMix.interleave(own, trending, TRENDING_EVERY, size);
        }
        log.debug("Recommendations for studentId={} seeds={} count={}", studentId, seeds, ids.size());
        return load(ids);
    }

    @Override
    public List<RecommendationDtos.BecauseYouFinished> becauseYouFinished(String email, Integer courses, Integer limit) {
        Integer studentId = learnerAccountService.findCurrentStudent(email).map(Student::getId).orElse(null);
        if (studentId == null) {
            return List.of();
        }
        int size = clamp(limit, DEFAULT_LIMIT, MAX_LIMIT);
        List<Integer> finishedIds = recommendationRepository.findFinishedCourseIds(
                studentId, clamp(courses, DEFAULT_SECTIONS, MAX_SECTIONS));
        Map<Integer, Course> finished = byId(finishedIds);

        // A course shows up under one finished course only, the most recent
        Set<Integer> shown = new HashSet<>();
        List<RecommendationDtos.BecauseYouFinished> sections = new ArrayList<>();
        for (Integer finishedId : finishedIds) {
            Course course = finished.get(finishedId);
            if (course == null) {
                continue;
            }
            List<Integer> ids = new ArrayList<>();
            for (Integer candidate : recommendationRepository.findCourseIdsFollowingOn(
                    studentId, finishedId, course.getCategory(), size + shown.size())) {
                if (ids.size() < size && shown.add(candidate)) {
                    ids.add(candidate);
                }
            }
            if (!ids.isEmpty()) {
                sections.add(new RecommendationDtos.BecauseYouFinished(
                        new RecommendationDtos.FinishedCourse(course.getSlug(), course.getTitle()), load(ids)));
            }
        }
        log.debug("Because-you-finished for studentId={} finished={} sections={}",
                studentId, finishedIds.size(), sections.size());
        return sections;
    }

    /** The nightly ranking while it is fresh and still fills the list, otherwise the live one. */
    private List<Integer> ownSuggestions(int studentId, int size) {
        if (studentId != NO_STUDENT) {
            List<Integer> precomputed = recommendationRepository.findPrecomputedCourseIds(
                    studentId, Instant.now().minus(PRECOMPUTED_MAX_AGE), size);
            if (precomputed.size() == size) {
                return precomputed;
            }
        }
        return recommendationRepository.findCourseIdsForStudent(studentId, size);
    }

    private Map<Integer, Course> byId(List<Integer> ids) {
        return courseRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(Course::getId, Function.identity()));
    }

    private List<CourseResponse> load(List<Integer> ids) {
        Map<Integer, Course> byId = byId(ids);
        // Keep the ranking order from the query; learners see the current (sale) price
        return ids.stream()
                .map(byId::get)
                .filter(Objects::nonNull)
                .map(course -> courseAssembler.toPublicResponse(course, null))
                .toList();
    }

    private static int clamp(Integer value, int fallback, int max) {
        if (value == null) {
            return fallback;
        }
        return Math.max(1, Math.min(value, max));
    }
}
