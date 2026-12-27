package com.course_aura_hub.announcement.service;

import com.course_aura_hub.announcement.dto.AnnouncementPageResponse;
import com.course_aura_hub.announcement.dto.AnnouncementRequest;
import com.course_aura_hub.announcement.dto.AnnouncementResponse;
import com.course_aura_hub.announcement.dto.AnnouncementUpdateRequest;
import com.course_aura_hub.announcement.dto.AudienceRequest;
import com.course_aura_hub.announcement.dto.AudienceSizeResponse;
import com.course_aura_hub.common.security.Actor;

public interface AnnouncementService {

    /** Most announcements a course can send in a rolling day, so learners aren't spammed. */
    int DAILY_LIMIT = 5;

    /** How far ahead an announcement can be scheduled. */
    int MAX_SCHEDULE_DAYS = 90;

    /**
     * Saves the announcement. Sent now, every learner in its audience is notified in the same transaction; a draft or a
     * scheduled one notifies nobody yet.
     */
    AnnouncementResponse create(Actor actor, String slug, AnnouncementRequest request);

    /** Edits a draft or scheduled announcement. Sent ones can't change. */
    AnnouncementResponse update(Actor actor, String slug, Long id, AnnouncementUpdateRequest request);

    /** Sends a draft or scheduled announcement now. */
    AnnouncementResponse publish(Actor actor, String slug, Long id);

    /**
     * Sends scheduled announcements whose time has come.
     *
     * @return how many were handled; fewer than {@code batchSize} means none are left
     */
    int sendDue(int batchSize);

    AnnouncementPageResponse findForManager(Actor actor, String slug, int page, int size);

    /** How many learners the audience holds right now. A scheduled announcement decides again when it goes out. */
    AudienceSizeResponse countAudience(Actor actor, String slug, AudienceRequest audience);

    void delete(Actor actor, String slug, Long id);

    /** Announcements sent to everyone or to a group the learner was in; course staff can read them all. */
    AnnouncementPageResponse findForLearner(Actor actor, String slug, int page, int size);
}
