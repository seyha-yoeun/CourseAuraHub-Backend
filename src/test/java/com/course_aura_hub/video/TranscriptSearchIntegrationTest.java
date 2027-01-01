package com.course_aura_hub.video;

import com.course_aura_hub.file.storage.ObjectStore;
import com.course_aura_hub.learner.LearnerIntegrationTestSupport;
import com.course_aura_hub.video.service.TranscriptIndexer;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TranscriptSearchIntegrationTest extends LearnerIntegrationTestSupport {

    @MockitoBean
    private ObjectStore objectStore;
    @Autowired
    private TranscriptIndexer indexer;

    private TestUser admin;
    private String slug;
    private int sectionId;

    @BeforeEach
    void createCourse() throws Exception {
        reset(objectStore);
        admin = registerAdmin();
        String course = mockMvc.perform(asJson(admin, post("/api/v1/courses"),
                        Map.of("title", "Spoken " + System.nanoTime(), "status", "published")))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        slug = JsonPath.read(course, "$.data.slug");
        String section = mockMvc.perform(asJson(admin, post("/api/v1/courses/" + slug + "/sections"), Map.of("title", "Basics")))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        sectionId = JsonPath.read(section, "$.data.id");
    }

    @Test
    void findsTheMomentSomethingIsSaid() throws Exception {
        int lesson = video("Functions", false, 0);
        caption(lesson, "en", "00:05.000 --> 00:09.000\nA function that calls itself: this is recursion.\n\n"
                + "01:10.000 --> 01:14.000\nIt is 100% done.");
        caption(lesson, "km", "00:07.000 --> 00:09.000\nអនុគមន៍ដែលហៅខ្លួនឯង");
        indexer.indexPending();
        TestUser learner = registerUser();
        enroll(learner, slug);

        // Words in any order, upper or lower case
        search(learner, "RECURSION function").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.lessonsSearched").value(1))
                .andExpect(jsonPath("$.data.hasMore").value(false))
                .andExpect(jsonPath("$.data.matches.length()").value(1))
                .andExpect(jsonPath("$.data.matches[0].lessonId").value(lesson))
                .andExpect(jsonPath("$.data.matches[0].lessonTitle").value("Functions"))
                .andExpect(jsonPath("$.data.matches[0].sectionTitle").value("Basics"))
                .andExpect(jsonPath("$.data.matches[0].startSeconds").value(5));
        search(learner, "ហៅខ្លួន").andExpect(jsonPath("$.data.matches[0].language").value("km"));
        // A percent sign is just a character
        search(learner, "0%").andExpect(jsonPath("$.data.matches[0].startSeconds").value(70));
        search(learner, "%%").andExpect(jsonPath("$.data.matches.length()").value(0));
        search(learner, " a ").andExpect(status().isBadRequest());
    }

    @Test
    void coversOnlyLessonsTheViewerCanWatch() throws Exception {
        caption(video("Preview", true, 0), "en", "00:01.000 --> 00:02.000\nshared word one");
        caption(video("Open", false, 0), "en", "00:01.000 --> 00:02.000\nshared word two");
        caption(video("Later", false, 7), "en", "00:01.000 --> 00:02.000\nshared word three");
        indexer.indexPending();
        TestUser learner = registerUser();
        enroll(learner, slug);

        search(registerUser(), "shared").andExpect(jsonPath("$.data.matches.length()").value(1))
                .andExpect(jsonPath("$.data.matches[0].lessonTitle").value("Preview"));
        search(learner, "shared").andExpect(jsonPath("$.data.matches.length()").value(2))
                .andExpect(jsonPath("$.data.lessonsSearched").value(2));
        search(admin, "shared").andExpect(jsonPath("$.data.matches.length()").value(3));

        jdbcTemplate.update("update courses set status = 'DRAFT' where slug = ?", slug);
        search(registerUser(), "shared").andExpect(status().isNotFound());
    }

    @Test
    void aReplacedFileReplacesTheText_andAFailedReadIsTriedLater() throws Exception {
        int lesson = video("Changing", true, 0);
        caption(lesson, "en", "00:01.000 --> 00:02.000\nold words");
        indexer.indexPending();
        search(admin, "old words").andExpect(jsonPath("$.data.matches.length()").value(1));

        String key = "private/captions/" + UUID.randomUUID() + ".vtt";
        when(objectStore.read(eq(key), anyInt())).thenThrow(new IllegalStateException("Storage is down"));
        jdbcTemplate.update("update lesson_captions set file_ref = ?, index_after = now() where lesson_id = ?", "storage://" + key, lesson);
        // The old text no longer counts, even before the new file is read
        search(admin, "old words").andExpect(jsonPath("$.data.matches.length()").value(0));
        indexer.indexPending();
        Boolean waiting = jdbcTemplate.queryForObject(
                "select index_attempts > 0 and index_after > now() from lesson_captions where lesson_id = ?", Boolean.class, lesson);
        assertThat(waiting).isTrue();

        reset(objectStore);
        when(objectStore.read(eq(key), anyInt())).thenReturn(vtt("00:03.000 --> 00:04.000\nnew words"));
        jdbcTemplate.update("update lesson_captions set index_after = now() where lesson_id = ?", lesson);
        indexer.indexPending();
        search(admin, "new words").andExpect(jsonPath("$.data.matches[0].startSeconds").value(3));
    }

    private ResultActions search(TestUser user, String query) throws Exception {
        return mockMvc.perform(as(user, get("/api/v1/me/courses/" + slug + "/transcript-search").param("q", query)));
    }

    private int video(String title, boolean preview, int releaseAfterDays) throws Exception {
        Map<String, Object> body = new HashMap<>(Map.of("title", title, "type", "video", "durationMinutes", 5, "preview", preview));
        if (releaseAfterDays > 0) {
            body.put("releaseAfterDays", releaseAfterDays);
        }
        String lesson = mockMvc.perform(asJson(admin, post("/api/v1/courses/" + slug + "/sections/" + sectionId + "/lessons"), body))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(lesson, "$.data.id");
    }

    private void caption(int lessonId, String language, String cues) {
        String key = "private/captions/" + UUID.randomUUID() + ".vtt";
        when(objectStore.read(eq(key), anyInt())).thenReturn(vtt(cues));
        jdbcTemplate.update("insert into lesson_captions (lesson_id, language, label, file_ref) values (?, ?, ?, ?)",
                lessonId, language, language, "storage://" + key);
    }

    private static byte[] vtt(String cues) {
        return ("WEBVTT\n\n" + cues + "\n").getBytes(StandardCharsets.UTF_8);
    }
}
