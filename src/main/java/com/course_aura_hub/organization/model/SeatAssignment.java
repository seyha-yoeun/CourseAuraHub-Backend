package com.course_aura_hub.organization.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;
import java.time.Instant;
import java.util.UUID;

/** A member using one seat. The seat stays used after they leave, because their enrollment stays. */
@Entity
@Table(name = "organization_seat_assignments")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SeatAssignment {

    @EmbeddedId
    private Id id;

    @Column(name = "assigned_by")
    private UUID assignedBy;

    @Column(name = "assigned_at", nullable = false, updatable = false)
    private Instant assignedAt;

    /** When the organization wants the course finished; null means no deadline. */
    @Column(name = "due_at")
    private Instant dueAt;

    @Column(name = "due_soon_notified_at")
    private Instant dueSoonNotifiedAt;

    @Column(name = "overdue_notified_at")
    private Instant overdueNotifiedAt;

    /**
     * Sets, moves or removes the deadline and starts its reminders over. The member is told about the deadline when it
     * is set, so one that is already closer than {@code remindUntil} gets no separate "due soon" reminder.
     */
    public void changeDeadline(Instant dueAt, Instant remindUntil) {
        this.dueAt = dueAt;
        this.dueSoonNotifiedAt = dueAt != null && !dueAt.isAfter(remindUntil) ? Instant.now() : null;
        this.overdueNotifiedAt = null;
    }

    @PrePersist
    void onCreate() {
        if (assignedAt == null) {
            assignedAt = Instant.now();
        }
    }

    @Embeddable
    @Getter
    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode
    public static class Id implements Serializable {

        @Column(name = "seat_id", nullable = false)
        private Integer seatId;

        @Column(name = "user_id", nullable = false)
        private UUID userId;
    }
}
