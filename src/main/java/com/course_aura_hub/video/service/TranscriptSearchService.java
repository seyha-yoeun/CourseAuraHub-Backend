package com.course_aura_hub.video.service;

import com.course_aura_hub.common.security.Actor;
import com.course_aura_hub.video.dto.VideoDtos;

public interface TranscriptSearchService {

    /**
     * Finds where something is said in a course's videos. Looks only in lessons the viewer can watch now: all of
     * them for the course's staff, the open ones for enrolled learners, free previews for everyone else.
     *
     * @param query every word must be in the passage; part of a word is enough
     */
    VideoDtos.TranscriptSearch search(Actor actor, String courseSlug, String query);
}
