package com.course_aura_hub.follow.service;

import com.course_aura_hub.auth.model.Role;
import com.course_aura_hub.auth.model.User;
import com.course_aura_hub.auth.repository.UserRepository;
import com.course_aura_hub.common.exception.BusinessRuleException;
import com.course_aura_hub.common.exception.ResourceNotFoundException;
import com.course_aura_hub.course.model.Course;
import com.course_aura_hub.follow.dto.FollowDtos;
import com.course_aura_hub.follow.repository.InstructorFollowRepository;
import com.course_aura_hub.instructor.model.InstructorProfile;
import com.course_aura_hub.instructor.repository.InstructorProfileRepository;
import com.course_aura_hub.notification.model.NotificationType;
import com.course_aura_hub.notification.service.NotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class InstructorFollowServiceImpl implements InstructorFollowService {

    private final InstructorFollowRepository followRepository;
    private final InstructorProfileRepository profileRepository;
    private final UserRepository userRepository;
    private final NotificationService notificationService;

    @Override
    @Transactional
    public FollowDtos.FollowStatus follow(UUID userId, String handle) {
        Instructor instructor = requireInstructor(handle);
        if (instructor.userId().equals(userId)) {
            throw new BusinessRuleException("You can't follow yourself");
        }
        if (followRepository.follow(userId, instructor.userId())) {
            log.info("Instructor followed userId={} instructorId={}", userId, instructor.userId());
        }
        return status(instructor, userId);
    }

    @Override
    @Transactional
    public FollowDtos.FollowStatus unfollow(UUID userId, String handle) {
        Instructor instructor = requireInstructor(handle);
        if (followRepository.unfollow(userId, instructor.userId())) {
            log.info("Instructor unfollowed userId={} instructorId={}", userId, instructor.userId());
        }
        return status(instructor, userId);
    }

    @Override
    @Transactional(readOnly = true)
    public FollowDtos.FollowStatus status(UUID userId, String handle) {
        return status(requireInstructor(handle), userId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<FollowDtos.FollowedInstructor> findFollowed(UUID userId) {
        return followRepository.findFollowed(userId).stream()
                .map(row -> new FollowDtos.FollowedInstructor(
                        row.handle(), row.name(), row.headline(), row.avatarUrl(), row.followedAt()))
                .toList();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void announceCourse(Course course) {
        ownerName(course).ifPresent(name -> {
            List<UUID> followers = followRepository.findFollowerIds(course.getOwnerId(), null);
            notificationService.notifyUsers(followers, NotificationType.INSTRUCTOR_UPDATE,
                    "New course from %s".formatted(name),
                    "%s published %s.".formatted(name, course.getTitle()),
                    "/courses/" + course.getSlug());
            log.info("Told {} followers about course id={}", followers.size(), course.getId());
        });
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void announceLiveSession(Course course, String sessionTitle, String when) {
        ownerName(course).ifPresent(name -> {
            List<UUID> followers = followRepository.findFollowerIds(course.getOwnerId(), course.getId());
            notificationService.notifyUsers(followers, NotificationType.INSTRUCTOR_UPDATE,
                    "Live class from %s".formatted(name),
                    "%s scheduled %s on %s (UTC).".formatted(name, sessionTitle, when),
                    "/courses/" + course.getSlug());
            log.info("Told {} followers about a live class in course id={}", followers.size(), course.getId());
        });
    }

    private FollowDtos.FollowStatus status(Instructor instructor, UUID userId) {
        boolean following = userId != null && followRepository.isFollowing(userId, instructor.userId());
        return new FollowDtos.FollowStatus(instructor.handle(), following, followRepository.countFollowers(instructor.userId()));
    }

    /** Only instructors who can still teach can be followed, the same ones whose profile is public. */
    private Instructor requireInstructor(String handle) {
        InstructorProfile profile = profileRepository.findByHandle(handle.toLowerCase(Locale.ROOT))
                .orElseThrow(() -> ResourceNotFoundException.of("Instructor", handle));
        userRepository.findById(profile.getUserId())
                .filter(User::isEnabled)
                .filter(user -> user.getRole() == Role.ROLE_INSTRUCTOR || user.getRole() == Role.ROLE_ADMIN)
                .orElseThrow(() -> ResourceNotFoundException.of("Instructor", handle));
        return new Instructor(profile.getUserId(), profile.getHandle());
    }

    private Optional<String> ownerName(Course course) {
        if (course.getOwnerId() == null) {
            return Optional.empty();
        }
        return userRepository.findById(course.getOwnerId())
                .map(user -> ((user.getFirstName() == null ? "" : user.getFirstName()) + " "
                        + (user.getLastName() == null ? "" : user.getLastName())).trim())
                .filter(StringUtils::hasText);
    }

    private record Instructor(UUID userId, String handle) {
    }
}
