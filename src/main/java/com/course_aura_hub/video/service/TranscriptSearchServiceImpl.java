package com.course_aura_hub.video.service;

import com.course_aura_hub.common.exception.BusinessRuleException;
import com.course_aura_hub.common.exception.ResourceNotFoundException;
import com.course_aura_hub.common.security.Actor;
import com.course_aura_hub.course.model.Course;
import com.course_aura_hub.course.model.CourseStatus;
import com.course_aura_hub.course.service.CourseAccess;
import com.course_aura_hub.curriculum.model.CourseSection;
import com.course_aura_hub.curriculum.model.Lesson;
import com.course_aura_hub.curriculum.model.LessonType;
import com.course_aura_hub.curriculum.repository.CourseSectionRepository;
import com.course_aura_hub.curriculum.repository.LessonProgressRepository;
import com.course_aura_hub.curriculum.service.LessonAvailability;
import com.course_aura_hub.learner.service.LearnerAccountService;
import com.course_aura_hub.student.model.Student;
import com.course_aura_hub.student.repository.StudentCourseRepository;
import com.course_aura_hub.video.dto.VideoDtos;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

@Service
@RequiredArgsConstructor
public class TranscriptSearchServiceImpl implements TranscriptSearchService {

    private static final int MIN_QUERY = 2;
    private static final int MAX_QUERY = 100;
    private static final int MAX_WORDS = 8;
    private static final int MAX_MATCHES = 30;

    private final CourseAccess courseAccess;
    private final CourseSectionRepository sectionRepository;
    private final LessonProgressRepository progressRepository;
    private final LessonAvailability lessonAvailability;
    private final LearnerAccountService learnerAccountService;
    private final StudentCourseRepository studentCourseRepository;
    private final NamedParameterJdbcTemplate jdbc;

    @Override
    @Transactional(readOnly = true)
    public VideoDtos.TranscriptSearch search(Actor actor, String courseSlug, String query) {
        String phrase = query == null ? "" : query.strip();
        if (phrase.length() < MIN_QUERY) {
            throw new BusinessRuleException("Type at least " + MIN_QUERY + " characters to search");
        }
        if (phrase.length() > MAX_QUERY) {
            throw new BusinessRuleException("Search for at most " + MAX_QUERY + " characters");
        }
        List<Integer> lessonIds = watchableVideos(courseAccess.requireCourse(courseSlug), actor);
        if (lessonIds.isEmpty()) {
            return new VideoDtos.TranscriptSearch(0, false, List.of());
        }

        MapSqlParameterSource params = new MapSqlParameterSource("lessonIds", lessonIds)
                .addValue("phrase", pattern(phrase))
                .addValue("limit", MAX_MATCHES + 1);
        Integer searched = jdbc.queryForObject("""
                select count(distinct lesson_id) from lesson_captions
                where lesson_id in (:lessonIds) and indexed_ref = file_ref
                """, params, Integer.class);

        StringBuilder words = new StringBuilder();
        // Khmer has no spaces between words, so there the whole phrase is one "word"
        String[] terms = phrase.split("\\s+", MAX_WORDS);
        for (int i = 0; i < terms.length; i++) {
            words.append(" and p.text ilike :word").append(i);
            params.addValue("word" + i, pattern(terms[i]));
        }
        List<VideoDtos.TranscriptMatch> matches = jdbc.query("""
                select l.id, l.title, s.title as section, c.language, p.start_seconds, p.text
                from lesson_caption_passages p
                join lesson_captions c on c.id = p.caption_id and c.indexed_ref = c.file_ref
                join lessons l on l.id = c.lesson_id
                join course_sections s on s.id = l.section_id
                where l.id in (:lessonIds)%s
                order by (p.text ilike :phrase) desc, s.position, s.id, l.position, l.id, p.start_seconds, c.language
                limit :limit
                """.formatted(words), params, (rs, row) -> new VideoDtos.TranscriptMatch(rs.getInt("id"),
                rs.getString("title"), rs.getString("section"), rs.getString("language"), rs.getInt("start_seconds"),
                rs.getString("text")));
        boolean more = matches.size() > MAX_MATCHES;
        return new VideoDtos.TranscriptSearch(searched == null ? 0 : searched, more,
                more ? List.copyOf(matches.subList(0, MAX_MATCHES)) : matches);
    }

    /** The same rules as {@link VideoServiceImpl} applies to one lesson. */
    private List<Integer> watchableVideos(Course course, Actor actor) {
        List<CourseSection> sections = sectionRepository.findByCourseIdOrderByPositionAscIdAsc(course.getId());
        Predicate<Lesson> watchable;
        if (courseAccess.canManage(course, actor)) {
            watchable = lesson -> true;
        } else {
            Optional<Integer> learner = learnerAccountService.findCurrentStudent(actor.email())
                    .map(Student::getId)
                    .filter(id -> studentCourseRepository.existsByStudentIdAndCourseId(id, course.getId()));
            if (learner.isPresent()) {
                Set<Integer> completed = Set.copyOf(progressRepository.findCompletedLessonIds(learner.get(), course.getId()));
                Set<Integer> locked = lessonAvailability.locksFor(course, learner.get(), sections, completed).keySet();
                watchable = lesson -> !locked.contains(lesson.getId());
            } else if (course.getStatus() == CourseStatus.PUBLISHED) {
                watchable = Lesson::isPreview;
            } else {
                throw ResourceNotFoundException.of("Course", course.getSlug());
            }
        }
        return sections.stream()
                .flatMap(section -> section.getLessons().stream())
                .filter(lesson -> lesson.getType() == LessonType.VIDEO)
                .filter(watchable)
                .map(Lesson::getId)
                .toList();
    }

    /** Matches the text anywhere; its own % and _ match themselves. */
    private static String pattern(String text) {
        return "%" + text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }
}
