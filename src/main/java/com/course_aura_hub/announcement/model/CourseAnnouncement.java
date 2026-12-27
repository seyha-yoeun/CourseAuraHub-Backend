package com.course_aura_hub.announcement.model;

import com.course_aura_hub.course.model.Course;
import com.course_aura_hub.curriculum.model.Lesson;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * A message from a course's staff to everyone enrolled, or to a group of them. The author's name is copied so it survives the account.
 * Drafts and scheduled ones are visible to the course's staff only until they are sent.
 */
@Entity
@Table(name = "course_announcements")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CourseAnnouncement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", updatable = false, nullable = false)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "course_id", nullable = false, updatable = false)
    private Course course;

    @Column(name = "author_id", updatable = false)
    private UUID authorId;

    @Column(name = "author_name", nullable = false, updatable = false, columnDefinition = "text")
    private String authorName;

    @Column(name = "title", nullable = false, columnDefinition = "text")
    private String title;

    @Column(name = "body", nullable = false, columnDefinition = "text")
    private String body;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, columnDefinition = "text")
    private AnnouncementStatus status = AnnouncementStatus.SENT;

    // When a scheduled announcement goes out; a draft may keep a planned time too
    @Column(name = "publish_at")
    private Instant publishAt;

    @Column(name = "sent_at")
    private Instant sentAt;

    @Builder.Default
    @Enumerated(EnumType.STRING)
    @Column(name = "audience", nullable = false, columnDefinition = "text")
    private AnnouncementAudience audience = AnnouncementAudience.ALL;

    // Days without activity, for INACTIVE and STUCK
    @Column(name = "audience_days")
    private Integer audienceDays;

    // For STUCK; the database clears it when the lesson is deleted
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "audience_lesson_id")
    private Lesson audienceLesson;

    @Column(name = "recipient_count")
    private Integer recipientCount;

    // Student ids it was sent to; empty for ALL, which everyone enrolled can read
    @Builder.Default
    @ElementCollection(fetch = FetchType.LAZY)
    @CollectionTable(name = "course_announcement_recipients", joinColumns = @JoinColumn(name = "announcement_id"))
    @Column(name = "student_id", nullable = false)
    private Set<Integer> recipientIds = new HashSet<>();

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @PrePersist
    void onCreate() {
        if (createdAt == null) {
            createdAt = Instant.now();
        }
    }

    /** False when the lesson learners were stuck on is gone. */
    public boolean hasUsableAudience() {
        return audience != AnnouncementAudience.STUCK || audienceLesson != null;
    }

    public boolean isSent() {
        return status == AnnouncementStatus.SENT;
    }
}
