package com.course_aura_hub.chat;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ChatAnswerIntegrationTest extends ChatTestSupport {

    private int reply(TestUser from, int conversation, int to, String body) throws Exception {
        String response = mockMvc.perform(asJson(from, post(CHAT + "/conversations/" + conversation + "/messages"),
                        Map.of("clientMessageId", UUID.randomUUID(), "body", body, "replyToMessageId", to)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(response, "$.data.id");
    }

    /** One field of one message as the viewer sees it; null when it's null or left out. */
    private Object field(TestUser viewer, int conversation, int messageId, String name) throws Exception {
        String body = mockMvc.perform(as(viewer, get(CHAT + "/conversations/" + conversation + "/messages")))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        List<Map<String, Object>> found = JsonPath.read(body, "$.data.items[?(@.id == " + messageId + ")]");
        return found.getFirst().get(name);
    }

    private int channel(TestUser user, String slug) throws Exception {
        String body = mockMvc.perform(as(user, get(CHAT + "/courses/" + slug + "/channel")))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.data.id");
    }

    @Test
    void theAskerOrStaff_markOneAnswer_andAnotherReplacesIt() throws Exception {
        TestUser instructor = registerInstructor();
        String slug = courseOwnedBy(instructor);
        TestUser jane = registerUser();
        TestUser bo = registerUser();
        TestUser cy = registerUser();
        for (TestUser user : List.of(jane, bo, cy)) {
            enroll(user, slug);
        }
        int channel = channel(jane, slug);
        int question = send(jane, channel, "How do I undo a commit?");
        int first = reply(bo, channel, question, "git revert");
        int second = reply(cy, channel, question, "git reset --soft HEAD~1 if it isn't pushed");

        // Someone else can't mark it, and a message that isn't a reply can't be an answer
        mockMvc.perform(as(cy, put(CHAT + "/messages/" + first + "/answer"))).andExpect(status().isForbidden());
        mockMvc.perform(as(jane, put(CHAT + "/messages/" + question + "/answer"))).andExpect(status().isBadRequest());

        mockMvc.perform(as(jane, put(CHAT + "/messages/" + first + "/answer")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.answer").value(true));
        assertThat(field(bo, channel, question, "answerId")).isEqualTo(first);
        assertThat(field(bo, channel, first, "answer")).isEqualTo(true);

        // The course's staff can change it; one answer per question
        mockMvc.perform(as(instructor, put(CHAT + "/messages/" + second + "/answer"))).andExpect(status().isOk());
        assertThat(field(jane, channel, question, "answerId")).isEqualTo(second);
        assertThat(field(jane, channel, first, "answer")).isEqualTo(false);
        assertThat(field(jane, channel, second, "answer")).isEqualTo(true);

        mockMvc.perform(as(jane, delete(CHAT + "/messages/" + second + "/answer")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.answer").value(false));
        assertThat(field(jane, channel, question, "answerId")).isNull();
    }

    @Test
    void anUnsentAnswer_stopsCounting_andDirectChatsHaveNoAnswers() throws Exception {
        String slug = courseOwnedBy(registerInstructor());
        TestUser jane = registerUser();
        TestUser bo = registerUser();
        enroll(jane, slug);
        enroll(bo, slug);
        int channel = channel(jane, slug);
        int question = send(jane, channel, "Is the quiz open-book?");
        int answer = reply(bo, channel, question, "Yes");
        mockMvc.perform(as(jane, put(CHAT + "/messages/" + answer + "/answer"))).andExpect(status().isOk());
        mockMvc.perform(as(bo, delete(CHAT + "/messages/" + answer))).andExpect(status().isOk());
        assertThat(field(jane, channel, question, "answerId")).isNull();

        int direct = openDirect(jane, bo);
        int asked = send(jane, direct, "Coming tomorrow?");
        int yes = reply(bo, direct, asked, "Yes");
        mockMvc.perform(as(jane, put(CHAT + "/messages/" + yes + "/answer"))).andExpect(status().isForbidden());
    }
}
