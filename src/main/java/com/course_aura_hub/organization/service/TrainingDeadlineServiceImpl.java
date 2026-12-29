package com.course_aura_hub.organization.service;

import com.course_aura_hub.common.exception.BusinessRuleException;
import com.course_aura_hub.common.exception.ResourceNotFoundException;
import com.course_aura_hub.common.security.Actor;
import com.course_aura_hub.course.model.Course;
import com.course_aura_hub.course.repository.CourseRepository;
import com.course_aura_hub.notification.model.NotificationType;
import com.course_aura_hub.notification.service.NotificationService;
import com.course_aura_hub.organization.config.TrainingReminderProperties;
import com.course_aura_hub.organization.dto.OrganizationDtos;
import com.course_aura_hub.organization.model.Organization;
import com.course_aura_hub.organization.model.OrganizationMember;
import com.course_aura_hub.organization.model.OrganizationSeat;
import com.course_aura_hub.organization.model.SeatAssignment;
import com.course_aura_hub.organization.repository.OrganizationMemberRepository;
import com.course_aura_hub.organization.repository.OrganizationSeatRepository;
import com.course_aura_hub.organization.repository.SeatAssignmentRepository;
import com.course_aura_hub.student.repository.StudentCourseRepository;
import com.course_aura_hub.student.repository.StudentRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class TrainingDeadlineServiceImpl implements TrainingDeadlineService {

    private static final DateTimeFormatter DEADLINE =
            DateTimeFormatter.ofPattern("EEE d MMM yyyy, HH:mm", Locale.ENGLISH).withZone(ZoneOffset.UTC);

    private final OrganizationAccess access;
    private final OrganizationMemberRepository memberRepository;
    private final OrganizationSeatRepository seatRepository;
    private final SeatAssignmentRepository assignmentRepository;
    private final CourseRepository courseRepository;
    private final StudentRepository studentRepository;
    private final StudentCourseRepository studentCourseRepository;
    private final NotificationService notificationService;
    private final TrainingReminderProperties properties;

    @Override
    @Transactional
    public void setDeadline(Actor actor, String slug, String courseSlug, UUID memberId, Instant dueAt) {
        Organization organization = access.requireOrganization(slug);
        access.requireManager(organization, actor);
        if (!memberRepository.existsById(new OrganizationMember.Id(organization.getId(), memberId))) {
            throw ResourceNotFoundException.of("Member", memberId);
        }
        Course course = courseRepository.findBySlug(courseSlug).orElseThrow(() -> ResourceNotFoundException.of("Course", courseSlug));
        SeatAssignment assignment = seatRepository.findByOrganizationIdAndCourseId(organization.getId(), course.getId())
                .map(OrganizationSeat::getId)
                .flatMap(seatId -> assignmentRepository.findById(new SeatAssignment.Id(seatId, memberId)))
                .orElseThrow(() -> new BusinessRuleException("Assign this course to the member first"));
        if (Objects.equals(assignment.getDueAt(), dueAt)) {
            return;
        }
        if (dueAt != null && hasCompleted(memberId, course.getId())) {
            throw new BusinessRuleException("This member has already completed the course");
        }
        assignment.changeDeadline(dueAt, Instant.now().plus(properties.remindBefore()));
        if (dueAt != null) {
            notificationService.notifyUsers(List.of(memberId), NotificationType.COURSE_REMINDER, "Training deadline",
                    "%s asked you to finish %s by %s (UTC).".formatted(organization.getName(), course.getTitle(), readable(dueAt)),
                    "/learn/" + course.getSlug());
        }
        log.info("Training deadline set organizationId={} courseId={} userId={} dueAt={}",
                organization.getId(), course.getId(), memberId, dueAt);
    }

    @Override
    @Transactional(readOnly = true)
    public List<OrganizationDtos.OverdueTraining> findOverdue(Actor actor, String slug) {
        Organization organization = access.requireOrganization(slug);
        access.requireManager(organization, actor);
        return assignmentRepository.findOverdue(organization.getId(), Instant.now()).stream()
                .map(row -> new OrganizationDtos.OverdueTraining(row.getUserId(),
                        fullName(row.getFirstName(), row.getLastName()), row.getEmail(), row.getCourseSlug(),
                        row.getCourseTitle(), row.getDueAt(), row.getCompletedLessons().intValue(), row.getTotalLessons().intValue()))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<OrganizationDtos.MyTraining> findMine(UUID userId) {
        Instant now = Instant.now();
        return assignmentRepository.findUnfinishedWithDeadline(userId).stream()
                .map(row -> new OrganizationDtos.MyTraining(row.getOrganizationName(), row.getCourseSlug(),
                        row.getCourseTitle(), row.getDueAt(), row.getDueAt().isBefore(now),
                        row.getCompletedLessons().intValue(), row.getTotalLessons().intValue()))
                .toList();
    }

    @Override
    @Transactional
    public int remindDue() {
        Instant now = Instant.now();
        Limit limit = Limit.of(properties.batchSize());
        List<SeatAssignmentRepository.DueTraining> soon =
                assignmentRepository.findDueSoon(now, now.plus(properties.remindBefore()), limit);
        for (SeatAssignmentRepository.DueTraining row : soon) {
            // No row: a manager moved the deadline since it was read
            if (assignmentRepository.markDueSoonNotified(row.getSeatId(), row.getUserId(), row.getDueAt(), now) == 1) {
                notificationService.notifyUsers(List.of(row.getUserId()), NotificationType.COURSE_REMINDER, "Training due soon",
                        "Finish %s by %s (UTC).".formatted(row.getCourseTitle(), readable(row.getDueAt())),
                        "/learn/" + row.getCourseSlug());
            }
        }
        List<SeatAssignmentRepository.DueTraining> overdue = assignmentRepository.findNewlyOverdue(now, limit);
        for (SeatAssignmentRepository.DueTraining row : overdue) {
            if (assignmentRepository.markOverdueNotified(row.getSeatId(), row.getUserId(), row.getDueAt(), now) == 1) {
                notificationService.notifyUsers(List.of(row.getUserId()), NotificationType.COURSE_REMINDER, "Training overdue",
                        "%s was due on %s (UTC). You can still finish it.".formatted(row.getCourseTitle(), readable(row.getDueAt())),
                        "/learn/" + row.getCourseSlug());
            }
        }
        return Math.max(soon.size(), overdue.size());
    }

    static String readable(Instant dueAt) {
        return DEADLINE.format(dueAt);
    }

    private boolean hasCompleted(UUID userId, Integer courseId) {
        return studentRepository.findByUserId(userId)
                .flatMap(student -> studentCourseRepository.findByStudentIdAndCourseId(student.getId(), courseId))
                .map(link -> link.isCompleted())
                .orElse(false);
    }

    private static String fullName(String firstName, String lastName) {
        return ((firstName == null ? "" : firstName) + " " + (lastName == null ? "" : lastName)).trim();
    }
}
