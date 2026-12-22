package com.course_aura_hub.lessonrating.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;
import java.time.Instant;

/** A learner's thumbs up or down on a lesson. Instructors only ever see them counted, never who gave them. */
@Entity
@Table(name = "lesson_ratings")
@IdClass(LessonRating.Key.class)
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LessonRating {

    @Id
    @Column(name = "student_id", nullable = false, updatable = false)
    private Integer studentId;

    @Id
    @Column(name = "lesson_id", nullable = false, updatable = false)
    private Integer lessonId;

    @Column(name = "helpful", nullable = false)
    private boolean helpful;

    // Only with a thumbs down
    @Enumerated(EnumType.STRING)
    @Column(name = "reason", columnDefinition = "text")
    private LessonRatingReason reason;

    @Column(name = "comment", columnDefinition = "text")
    private String comment;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode
    public static class Key implements Serializable {
        private Integer studentId;
        private Integer lessonId;
    }
}
