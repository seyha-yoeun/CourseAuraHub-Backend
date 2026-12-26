package com.course_aura_hub.assignment.service;

import com.course_aura_hub.assignment.dto.AssignmentGradeRequest;
import com.course_aura_hub.assignment.dto.AssignmentRequest;
import com.course_aura_hub.assignment.dto.AssignmentResponse;
import com.course_aura_hub.assignment.dto.AssignmentSubmitRequest;
import com.course_aura_hub.assignment.dto.RubricCriterionRequest;
import com.course_aura_hub.assignment.dto.RubricScoreRequest;
import com.course_aura_hub.assignment.dto.SubmissionPageResponse;
import com.course_aura_hub.assignment.dto.SubmissionResponse;
import com.course_aura_hub.assignment.dto.SubmissionReviewResponse;
import com.course_aura_hub.assignment.model.Assignment;
import com.course_aura_hub.assignment.model.AssignmentSubmission;
import com.course_aura_hub.assignment.model.RubricCriterion;
import com.course_aura_hub.assignment.model.RubricScore;
import com.course_aura_hub.assignment.model.SubmissionStatus;
import com.course_aura_hub.assignment.repository.AssignmentRepository;
import com.course_aura_hub.assignment.repository.AssignmentSubmissionRepository;
import com.course_aura_hub.common.exception.BusinessRuleException;
import com.course_aura_hub.common.exception.ForbiddenActionException;
import com.course_aura_hub.common.exception.ResourceNotFoundException;
import com.course_aura_hub.common.security.Actor;
import com.course_aura_hub.course.model.Course;
import com.course_aura_hub.course.service.CourseAccess;
import com.course_aura_hub.curriculum.model.Lesson;
import com.course_aura_hub.curriculum.model.LessonType;
import com.course_aura_hub.curriculum.repository.LessonRepository;
import com.course_aura_hub.curriculum.service.LessonAvailability;
import com.course_aura_hub.curriculum.service.LessonProgressService;
import com.course_aura_hub.file.model.FilePurpose;
import com.course_aura_hub.file.service.FileService;
import com.course_aura_hub.learner.service.LearnerAccountService;
import com.course_aura_hub.notification.model.NotificationType;
import com.course_aura_hub.notification.service.NotificationService;
import com.course_aura_hub.student.model.Student;
import com.course_aura_hub.student.repository.StudentCourseRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class AssignmentServiceImpl implements AssignmentService {

    private static final int MAX_PAGE_SIZE = 50;

    private final AssignmentRepository assignmentRepository;
    private final AssignmentSubmissionRepository submissionRepository;
    private final LessonRepository lessonRepository;
    private final LessonProgressService lessonProgressService;
    private final StudentCourseRepository studentCourseRepository;
    private final LearnerAccountService learnerAccountService;
    private final LessonAvailability lessonAvailability;
    private final CourseAccess courseAccess;
    private final FileService fileService;
    private final NotificationService notificationService;

    @Override
    @Transactional(readOnly = true)
    public AssignmentResponse findForLearner(Actor actor, Integer lessonId) {
        Lesson lesson = findLesson(lessonId);
        Course course = lesson.getSection().getCourse();
        boolean staff = courseAccess.canManage(course, actor);
        if (!staff && !studentCourseRepository.isUserEnrolled(actor.email(), course.getId())) {
            throw new ForbiddenActionException("Enroll in this course to see its assignments");
        }
        if (!staff) {
            learnerAccountService.findCurrentStudent(actor.email())
                    .ifPresent(student -> lessonAvailability.requireAvailable(lesson, student.getId()));
        }
        return assignmentRepository.findByLessonId(lessonId)
                .map(assignment -> toResponse(assignment, learnerAccountService.findCurrentStudent(actor.email())
                        .flatMap(student -> submissionRepository.findByAssignmentIdAndStudentId(assignment.getId(), student.getId()))
                        .orElse(null)))
                .orElse(null);
    }

    @Override
    @Transactional
    public AssignmentResponse submit(Actor actor, Integer lessonId, AssignmentSubmitRequest request) {
        Lesson lesson = findLesson(lessonId);
        Course course = lesson.getSection().getCourse();
        Assignment assignment = assignmentRepository.findByLessonId(lessonId)
                .orElseThrow(() -> ResourceNotFoundException.of("Assignment", lessonId));
        Student student = learnerAccountService.currentStudent(actor.email());
        if (!studentCourseRepository.existsByStudentIdAndCourseId(student.getId(), course.getId())) {
            throw new ForbiddenActionException("Enroll in this course to submit work");
        }
        lessonAvailability.requireAvailable(lesson, student.getId());

        String fileUrl = StringUtils.hasText(request.fileUrl()) ? request.fileUrl().trim() : null;
        String comment = StringUtils.hasText(request.comment()) ? request.comment().trim() : null;
        if (fileUrl == null && comment == null) {
            throw new BusinessRuleException("Attach a file or write a comment");
        }
        if (fileUrl != null) {
            fileService.requireOwned(fileUrl, actor.email(), FilePurpose.ASSIGNMENT_SUBMISSION);
        }

        AssignmentSubmission submission = submissionRepository
                .findByAssignmentIdAndStudentId(assignment.getId(), student.getId())
                .orElseGet(() -> AssignmentSubmission.builder().assignment(assignment).student(student).build());
        if (submission.passed()) {
            throw new BusinessRuleException("You've already passed this assignment");
        }
        submission.setFileUrl(fileUrl);
        submission.setFileName(fileUrl == null ? null : request.fileName());
        submission.setComment(comment);
        submission.setStatus(SubmissionStatus.SUBMITTED);
        submission.setScore(null);
        submission.setFeedback(null);
        submission.setRubricScores(null);
        submission.setGradedBy(null);
        submission.setGradedAt(null);
        submission.setSubmittedAt(Instant.now());
        AssignmentSubmission saved = submissionRepository.save(submission);

        String message = "%s submitted work for %s.".formatted(student.getName(), lesson.getTitle());
        if (course.getOwnerId() == null) {
            notificationService.notifyAdmins(NotificationType.ASSIGNMENT, "New submission", message, "/instructor/submissions");
        } else {
            notificationService.notifyUsers(
                    List.of(course.getOwnerId()), NotificationType.ASSIGNMENT, "New submission", message, "/instructor/submissions");
        }
        return toResponse(assignment, saved);
    }

    @Override
    @Transactional(readOnly = true)
    public AssignmentResponse findForStaff(Actor actor, Integer lessonId) {
        Lesson lesson = findLesson(lessonId);
        courseAccess.requireManager(lesson.getSection().getCourse(), actor);
        return assignmentRepository.findByLessonId(lessonId).map(assignment -> toResponse(assignment, null)).orElse(null);
    }

    @Override
    @Transactional
    public AssignmentResponse save(Actor actor, Integer lessonId, AssignmentRequest request) {
        Lesson lesson = findLesson(lessonId);
        courseAccess.requireManager(lesson.getSection().getCourse(), actor);
        if (lesson.getType() == LessonType.QUIZ) {
            throw new BusinessRuleException("A quiz lesson can't also have an assignment");
        }
        Assignment assignment = assignmentRepository.findByLessonId(lessonId)
                .orElseGet(() -> Assignment.builder().lesson(lesson).build());
        assignment.setInstructions(request.instructions().trim());
        assignment.setPassScore(request.passScore());
        assignment.setRequired(request.required());
        if (request.rubric() != null) {
            assignment.setRubric(toRubric(request.rubric(), assignment.getRubric()));
        }
        return toResponse(assignmentRepository.save(assignment), null);
    }

    @Override
    @Transactional
    public void delete(Actor actor, Integer lessonId) {
        Lesson lesson = findLesson(lessonId);
        courseAccess.requireManager(lesson.getSection().getCourse(), actor);
        assignmentRepository.findByLessonId(lessonId).ifPresent(assignmentRepository::delete);
    }

    @Override
    @Transactional(readOnly = true)
    public SubmissionPageResponse findUngraded(Actor actor, int page, int size) {
        PageRequest request = PageRequest.of(
                Math.max(0, page),
                Math.max(1, Math.min(size, MAX_PAGE_SIZE)),
                Sort.by(Sort.Direction.ASC, "submittedAt", "id")
        );
        Page<AssignmentSubmission> submissions = actor.admin()
                ? submissionRepository.findByStatus(SubmissionStatus.SUBMITTED, request)
                : submissionRepository.findByStatusAndCourseOwner(SubmissionStatus.SUBMITTED, actor.userId(), request);
        return new SubmissionPageResponse(
                submissions.map(this::toReviewResponse).getContent(),
                submissions.getNumber(),
                submissions.getSize(),
                submissions.getTotalElements(),
                submissions.getTotalPages()
        );
    }

    @Override
    @Transactional
    public SubmissionReviewResponse grade(Actor actor, Integer submissionId, AssignmentGradeRequest request) {
        AssignmentSubmission submission = submissionRepository.findByIdForUpdate(submissionId)
                .orElseThrow(() -> ResourceNotFoundException.of("Submission", submissionId));
        Lesson lesson = submission.getAssignment().getLesson();
        Course course = lesson.getSection().getCourse();
        courseAccess.requireManager(course, actor);

        List<RubricCriterion> rubric = submission.getAssignment().getRubric();
        List<RubricScore> rubricScores = rubric.isEmpty() ? null : scoreRubric(rubric, request.rubricScores());
        if (rubricScores == null && request.score() == null) {
            throw new BusinessRuleException("Score is required");
        }
        int score = rubricScores == null ? request.score() : percent(rubricScores);

        submission.setStatus(SubmissionStatus.GRADED);
        submission.setScore(score);
        submission.setRubricScores(rubricScores);
        submission.setFeedback(StringUtils.hasText(request.feedback()) ? request.feedback().trim() : null);
        submission.setGradedBy(actor.userId());
        submission.setGradedAt(Instant.now());

        if (submission.passed()) {
            lessonProgressService.completeForStudent(submission.getStudent().getId(), lesson.getId());
        }
        notificationService.notifyStudent(
                submission.getStudent().getId(),
                NotificationType.ASSIGNMENT,
                submission.passed() ? "Assignment passed" : "Assignment graded",
                "%s: %d/100.".formatted(lesson.getTitle(), score),
                "/learn/%s?lesson=%d".formatted(course.getSlug(), lesson.getId())
        );
        log.info("Graded submission id={} score={} by user={}", submissionId, score, actor.userId());
        return toReviewResponse(submission);
    }

    /** An unchanged criterion keeps its id; a new or edited one gets a new id. */
    private static List<RubricCriterion> toRubric(List<RubricCriterionRequest> requested, List<RubricCriterion> current) {
        Set<String> titles = new HashSet<>();
        List<RubricCriterion> rubric = new ArrayList<>();
        for (RubricCriterionRequest criterion : requested) {
            String title = criterion.title().trim();
            String description = trimToNull(criterion.description());
            int maxPoints = criterion.maxPoints();
            if (!titles.add(title.toLowerCase(Locale.ROOT))) {
                throw new BusinessRuleException("Two criteria are both called \"%s\"".formatted(title));
            }
            String id = current.stream()
                    .filter(existing -> existing.equals(new RubricCriterion(existing.id(), title, description, maxPoints)))
                    .map(RubricCriterion::id)
                    .findFirst()
                    .orElseGet(() -> UUID.randomUUID().toString());
            rubric.add(new RubricCriterion(id, title, description, maxPoints));
        }
        return rubric;
    }

    /** Every criterion needs exactly one score, given against the rubric as it is now. */
    private static List<RubricScore> scoreRubric(List<RubricCriterion> rubric, List<RubricScoreRequest> given) {
        if (given == null || given.isEmpty()) {
            throw new BusinessRuleException("This assignment has a rubric: give points for every criterion");
        }
        Map<String, RubricScoreRequest> byCriterion = new HashMap<>();
        for (RubricScoreRequest score : given) {
            if (byCriterion.put(score.criterionId(), score) != null) {
                throw new BusinessRuleException("A criterion was scored twice");
            }
        }
        Set<String> criterionIds = new HashSet<>();
        rubric.forEach(criterion -> criterionIds.add(criterion.id()));
        if (!criterionIds.containsAll(byCriterion.keySet())) {
            throw new BusinessRuleException("The rubric has changed. Reload the page and grade again");
        }
        return rubric.stream().map(criterion -> {
            RubricScoreRequest score = byCriterion.get(criterion.id());
            if (score == null) {
                throw new BusinessRuleException("Give points for \"%s\"".formatted(criterion.title()));
            }
            if (score.points() > criterion.maxPoints()) {
                throw new BusinessRuleException(
                        "\"%s\" is worth up to %d points".formatted(criterion.title(), criterion.maxPoints()));
            }
            return new RubricScore(criterion.id(), criterion.title(), criterion.description(), criterion.maxPoints(),
                    score.points(), trimToNull(score.comment()));
        }).toList();
    }

    /** Points earned out of all points, as a 0 to 100 score. */
    private static int percent(List<RubricScore> scores) {
        int earned = scores.stream().mapToInt(RubricScore::points).sum();
        int possible = scores.stream().mapToInt(RubricScore::maxPoints).sum();
        return (int) Math.round(100.0 * earned / possible);
    }

    private static String trimToNull(String value) {
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    private Lesson findLesson(Integer lessonId) {
        return lessonRepository.findDetailedById(lessonId)
                .orElseThrow(() -> ResourceNotFoundException.of("Lesson", lessonId));
    }

    private AssignmentResponse toResponse(Assignment assignment, AssignmentSubmission submission) {
        return new AssignmentResponse(
                assignment.getId(),
                assignment.getLesson().getId(),
                assignment.getInstructions(),
                assignment.getPassScore(),
                assignment.isRequired(),
                assignment.getRubric(),
                submission == null ? null : toResponse(submission)
        );
    }

    private SubmissionResponse toResponse(AssignmentSubmission submission) {
        return new SubmissionResponse(
                submission.getId(),
                fileService.playableUrl(submission.getFileUrl()),
                submission.getFileName(),
                submission.getComment(),
                submission.getStatus().name(),
                submission.getScore(),
                submission.passed(),
                submission.getFeedback(),
                submission.getRubricScores(),
                submission.getSubmittedAt(),
                submission.getGradedAt()
        );
    }

    private SubmissionReviewResponse toReviewResponse(AssignmentSubmission submission) {
        Lesson lesson = submission.getAssignment().getLesson();
        Course course = lesson.getSection().getCourse();
        return new SubmissionReviewResponse(
                submission.getStudent().getName(),
                lesson.getId(),
                lesson.getTitle(),
                course.getSlug(),
                course.getTitle(),
                submission.getAssignment().getPassScore(),
                submission.getAssignment().getRubric(),
                toResponse(submission)
        );
    }
}
