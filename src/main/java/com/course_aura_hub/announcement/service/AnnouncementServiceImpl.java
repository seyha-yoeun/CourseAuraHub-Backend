package com.course_aura_hub.announcement.service;

import com.course_aura_hub.announcement.dto.AnnouncementPageResponse;
import com.course_aura_hub.announcement.dto.AnnouncementRequest;
import com.course_aura_hub.announcement.dto.AnnouncementResponse;
import com.course_aura_hub.announcement.dto.AnnouncementUpdateRequest;
import com.course_aura_hub.announcement.dto.AudienceRequest;
import com.course_aura_hub.announcement.dto.AudienceSizeResponse;
import com.course_aura_hub.announcement.model.AnnouncementAudience;
import com.course_aura_hub.announcement.model.AnnouncementStatus;
import com.course_aura_hub.announcement.model.CourseAnnouncement;
import com.course_aura_hub.announcement.repository.AnnouncementAudienceRepository;
import com.course_aura_hub.announcement.repository.CourseAnnouncementRepository;
import com.course_aura_hub.auth.model.User;
import com.course_aura_hub.auth.repository.UserRepository;
import com.course_aura_hub.common.exception.BusinessRuleException;
import com.course_aura_hub.common.exception.ForbiddenActionException;
import com.course_aura_hub.common.exception.ResourceNotFoundException;
import com.course_aura_hub.common.security.Actor;
import com.course_aura_hub.course.model.Course;
import com.course_aura_hub.course.model.CourseStatus;
import com.course_aura_hub.course.service.CourseAccess;
import com.course_aura_hub.curriculum.model.Lesson;
import com.course_aura_hub.curriculum.repository.LessonRepository;
import com.course_aura_hub.learner.service.LearnerAccountService;
import com.course_aura_hub.notification.model.NotificationType;
import com.course_aura_hub.notification.service.NotificationService;
import com.course_aura_hub.student.model.Student;
import com.course_aura_hub.student.repository.StudentCourseRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.function.Function;

@Slf4j
@Service
@RequiredArgsConstructor
public class AnnouncementServiceImpl implements AnnouncementService {

    private static final int MAX_PAGE_SIZE = 50;
    private static final int PREVIEW_LENGTH = 160;
    private static final String FALLBACK_AUTHOR = "Course team";

    private final CourseAnnouncementRepository announcementRepository;
    private final AnnouncementAudienceRepository audienceRepository;
    private final LessonRepository lessonRepository;
    private final LearnerAccountService learnerAccountService;
    private final CourseAccess courseAccess;
    private final StudentCourseRepository studentCourseRepository;
    private final NotificationService notificationService;
    private final UserRepository userRepository;

    @Override
    @Transactional
    public AnnouncementResponse create(Actor actor, String slug, AnnouncementRequest request) {
        Course course = requireManaged(actor, slug);
        Instant now = Instant.now();
        AnnouncementStatus status = request.isDraft() ? AnnouncementStatus.DRAFT
                : request.publishAt() == null ? AnnouncementStatus.SENT : AnnouncementStatus.SCHEDULED;
        if (request.publishAt() != null) {
            requireSchedulable(request.publishAt(), now);
        }
        if (status != AnnouncementStatus.DRAFT) {
            requireCanGoOut(course, null, status == AnnouncementStatus.SENT ? now : request.publishAt());
        }

        CourseAnnouncement announcement = CourseAnnouncement.builder()
                .course(course)
                .authorId(actor.userId())
                .authorName(authorName(actor))
                .title(request.title().trim())
                .body(request.body().trim())
                .status(status == AnnouncementStatus.SENT ? AnnouncementStatus.DRAFT : status)
                .publishAt(request.publishAt())
                .build();
        if (request.audience() != null) {
            applyAudience(announcement, course, request.audience());
        }
        CourseAnnouncement saved = announcementRepository.save(announcement);
        if (status == AnnouncementStatus.SENT) {
            sendToSomeone(saved, now);
        } else {
            log.info("Announcement saved id={} courseId={} status={}", saved.getId(), course.getId(), status);
        }
        return AnnouncementResponse.from(saved);
    }

    @Override
    @Transactional
    public AnnouncementResponse update(Actor actor, String slug, Long id, AnnouncementUpdateRequest request) {
        Course course = requireManaged(actor, slug);
        CourseAnnouncement announcement = requireUnsent(course, id);
        Instant now = Instant.now();

        if (request.title() != null) {
            announcement.setTitle(request.title().trim());
        }
        if (request.body() != null) {
            announcement.setBody(request.body().trim());
        }
        if (request.audience() != null) {
            applyAudience(announcement, course, request.audience());
        }
        if (request.publishAt() != null) {
            requireSchedulable(request.publishAt(), now);
            announcement.setPublishAt(request.publishAt());
        }
        if (request.draft() != null) {
            announcement.setStatus(request.draft() ? AnnouncementStatus.DRAFT : AnnouncementStatus.SCHEDULED);
        }
        if (announcement.getStatus() == AnnouncementStatus.SCHEDULED) {
            if (announcement.getPublishAt() == null || !announcement.getPublishAt().isAfter(now)) {
                throw new BusinessRuleException("Pick a publish time in the future, or publish it now");
            }
            requireUsableAudience(announcement);
            requireCanGoOut(course, announcement.getId(), announcement.getPublishAt());
        }
        log.info("Announcement updated id={} courseId={} status={}", id, course.getId(), announcement.getStatus());
        return AnnouncementResponse.from(announcement);
    }

    @Override
    @Transactional
    public AnnouncementResponse publish(Actor actor, String slug, Long id) {
        Course course = requireManaged(actor, slug);
        CourseAnnouncement announcement = requireUnsent(course, id);
        Instant now = Instant.now();
        requireUsableAudience(announcement);
        requireCanGoOut(course, announcement.getId(), now);
        sendToSomeone(announcement, now);
        return AnnouncementResponse.from(announcement);
    }

    @Override
    @Transactional
    public int sendDue(int batchSize) {
        Instant now = Instant.now();
        List<CourseAnnouncement> due = announcementRepository.findDue(now, PageRequest.of(0, batchSize));
        for (CourseAnnouncement announcement : due) {
            if (announcement.getCourse().getStatus() == CourseStatus.PUBLISHED && announcement.hasUsableAudience()) {
                send(announcement, now);
            } else {
                // Nobody should hear from a course that was unpublished meanwhile, and a group whose lesson was
                // deleted can't be worked out; staff find it back in drafts
                announcement.setStatus(AnnouncementStatus.DRAFT);
                log.info("Scheduled announcement id={} went back to draft: course {} isn't published or its "
                        + "audience's lesson is gone", announcement.getId(), announcement.getCourse().getId());
            }
        }
        return due.size();
    }

    @Override
    @Transactional(readOnly = true)
    public AnnouncementPageResponse findForManager(Actor actor, String slug, int page, int size) {
        Course course = requireManaged(actor, slug);
        return toPage(announcementRepository.findByCourseIdOrderByCreatedAtDescIdDesc(
                course.getId(), pageRequest(page, size)), AnnouncementResponse::from);
    }

    @Override
    @Transactional(readOnly = true)
    public AudienceSizeResponse countAudience(Actor actor, String slug, AudienceRequest audience) {
        Course course = requireManaged(actor, slug);
        CourseAnnouncement preview = CourseAnnouncement.builder().course(course).build();
        applyAudience(preview, course, audience);
        return new AudienceSizeResponse(findRecipients(preview, Instant.now()).size());
    }

    @Override
    @Transactional
    public void delete(Actor actor, String slug, Long id) {
        Course course = requireManaged(actor, slug);
        CourseAnnouncement announcement = announcementRepository.findByIdAndCourseId(id, course.getId())
                .orElseThrow(() -> ResourceNotFoundException.of("Announcement", id));
        announcementRepository.delete(announcement);
        log.info("Announcement deleted id={} courseId={}", id, course.getId());
    }

    @Override
    @Transactional(readOnly = true)
    public AnnouncementPageResponse findForLearner(Actor actor, String slug, int page, int size) {
        Course course = courseAccess.requireCourse(slug);
        boolean staff = courseAccess.canManage(course, actor);
        if (!staff && !studentCourseRepository.isUserEnrolled(actor.email(), course.getId())) {
            throw new ForbiddenActionException("Enroll in this course to read its announcements");
        }
        PageRequest request = pageRequest(page, size);
        if (staff) {
            return toPage(announcementRepository.findByCourseIdAndStatusOrderBySentAtDescIdDesc(
                    course.getId(), AnnouncementStatus.SENT, request), AnnouncementResponse::from);
        }
        Integer studentId = learnerAccountService.findCurrentStudent(actor.email()).map(Student::getId).orElse(-1);
        return toPage(announcementRepository.findSentToLearner(course.getId(), studentId, request),
                AnnouncementResponse::forLearner);
    }

    /** For sending by hand: a group nobody is in is a mistake worth pointing out. */
    private void sendToSomeone(CourseAnnouncement announcement, Instant now) {
        if (send(announcement, now) == 0 && announcement.getAudience() != AnnouncementAudience.ALL) {
            throw new BusinessRuleException("No learners are in this group right now");
        }
    }

    /**
     * Saves it as sent and notifies every learner in its audience as it is now.
     *
     * @return how many learners that is
     */
    private int send(CourseAnnouncement announcement, Instant now) {
        Course course = announcement.getCourse();
        announcement.setStatus(AnnouncementStatus.SENT);
        announcement.setSentAt(now);
        List<Integer> studentIds = findRecipients(announcement, now);
        announcement.setRecipientCount(studentIds.size());
        if (announcement.getAudience() != AnnouncementAudience.ALL) {
            announcement.setRecipientIds(new HashSet<>(studentIds));
        }
        announcementRepository.save(announcement);

        // The link is unique per announcement, so an unread earlier one never suppresses this one
        notificationService.notifyStudentsOnce(
                studentIds,
                NotificationType.ANNOUNCEMENT,
                course.getTitle() + ": " + announcement.getTitle(),
                preview(announcement.getBody()),
                "/learn/" + course.getSlug() + "?announcement=" + announcement.getId()
        );
        log.info("Announcement sent id={} courseId={} audience={} recipients={}", announcement.getId(),
                course.getId(), announcement.getAudience(), studentIds.size());
        return studentIds.size();
    }

    private List<Integer> findRecipients(CourseAnnouncement announcement, Instant now) {
        Lesson lesson = announcement.getAudienceLesson();
        return audienceRepository.findStudentIds(announcement.getAudience(), announcement.getCourse().getId(),
                announcement.getAudienceDays(), lesson == null ? null : lesson.getId(), now);
    }

    /** Sets the whole audience; days and lesson are dropped when the group doesn't use them. */
    private void applyAudience(CourseAnnouncement announcement, Course course, AudienceRequest request) {
        AnnouncementAudience audience = AnnouncementAudience.fromValue(request.type());
        Lesson lesson = null;
        if (audience == AnnouncementAudience.STUCK) {
            if (request.lessonId() == null) {
                throw new BusinessRuleException("Pick the lesson learners are stuck on");
            }
            lesson = lessonRepository.findByIdAndCourseId(request.lessonId(), course.getId())
                    .orElseThrow(() -> ResourceNotFoundException.of("Lesson", request.lessonId()));
        }
        Integer days = null;
        if (audience.defaultDays() != null) {
            days = request.days() == null ? audience.defaultDays() : request.days();
        }
        announcement.setAudience(audience);
        announcement.setAudienceDays(days);
        announcement.setAudienceLesson(lesson);
    }

    private static void requireUsableAudience(CourseAnnouncement announcement) {
        if (!announcement.hasUsableAudience()) {
            throw new BusinessRuleException("The lesson for this group was deleted. Pick another audience");
        }
    }

    private CourseAnnouncement requireUnsent(Course course, Long id) {
        CourseAnnouncement announcement = announcementRepository.findByIdAndCourseId(id, course.getId())
                .orElseThrow(() -> ResourceNotFoundException.of("Announcement", id));
        if (announcement.isSent()) {
            throw new BusinessRuleException("This announcement was already sent");
        }
        return announcement;
    }

    private static void requireSchedulable(Instant publishAt, Instant now) {
        if (!publishAt.isAfter(now)) {
            throw new BusinessRuleException("Publish time must be in the future");
        }
        if (publishAt.isAfter(now.plus(Duration.ofDays(MAX_SCHEDULE_DAYS)))) {
            throw new BusinessRuleException(
                    "An announcement can be scheduled at most " + MAX_SCHEDULE_DAYS + " days ahead");
        }
    }

    /**
     * Only published courses announce, and at most {@link #DAILY_LIMIT} within a day either side of {@code at},
     * counting scheduled ones, so no 24 hours ever hold more than that.
     */
    private void requireCanGoOut(Course course, Long excludeId, Instant at) {
        if (course.getStatus() != CourseStatus.PUBLISHED) {
            throw new BusinessRuleException("Only published courses can send announcements");
        }
        Duration day = Duration.ofDays(1);
        long nearby = announcementRepository.countGoingOutBetween(
                course.getId(), excludeId == null ? -1L : excludeId, at.minus(day), at.plus(day));
        if (nearby >= DAILY_LIMIT) {
            throw new BusinessRuleException("A course can send at most " + DAILY_LIMIT + " announcements a day");
        }
    }

    private static PageRequest pageRequest(int page, int size) {
        return PageRequest.of(Math.max(page, 0), Math.max(1, Math.min(size, MAX_PAGE_SIZE)));
    }

    private static AnnouncementPageResponse toPage(
            Page<CourseAnnouncement> result, Function<CourseAnnouncement, AnnouncementResponse> mapper) {
        return new AnnouncementPageResponse(
                result.map(mapper).getContent(),
                result.getNumber(),
                result.getSize(),
                result.getTotalElements(),
                result.getTotalPages()
        );
    }

    private Course requireManaged(Actor actor, String slug) {
        Course course = courseAccess.requireCourse(slug);
        courseAccess.requireManager(course, actor);
        return course;
    }

    private String authorName(Actor actor) {
        return userRepository.findById(actor.userId())
                .map(AnnouncementServiceImpl::fullName)
                .filter(StringUtils::hasText)
                .orElse(FALLBACK_AUTHOR);
    }

    private static String fullName(User user) {
        String first = user.getFirstName() == null ? "" : user.getFirstName().trim();
        String last = user.getLastName() == null ? "" : user.getLastName().trim();
        return (first + " " + last).trim();
    }

    private static String preview(String body) {
        String flat = body.replaceAll("\\s+", " ");
        return flat.length() <= PREVIEW_LENGTH ? flat : flat.substring(0, PREVIEW_LENGTH - 1) + "…";
    }
}
