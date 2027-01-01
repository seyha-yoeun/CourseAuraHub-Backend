package com.course_aura_hub.video.service;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class VideoTranscriptTest {

    @Test
    void keepsOnlyTheSpokenText() {
        String vtt = """
                ﻿WEBVTT

                NOTE written by the instructor
                for this lesson

                intro
                00:00:01.000 --> 00:00:04.000
                Welcome to <b>Git</b> basics.

                2
                00:04.000 --> 00:08.000 align:start
                Welcome to <b>Git</b> basics.
                Today we commit.
                """;

        assertThat(WebVtt.text(vtt)).isEqualTo("Welcome to Git basics. Today we commit.");
    }

    @Test
    void joinsCuesIntoPassages_withTheSecondTheyStartAt() {
        String vtt = """
                WEBVTT

                00:01.000 --> 00:04.000
                When two people change the same line, Git reports a merge

                00:04.000 --> 00:08.000
                conflict, and you choose what to keep.

                00:08.500 --> 00:12.000
                Tom &amp; Dara will show you.

                01:02:03.000 --> 01:02:05.000
                Goodbye
                """;

        assertThat(WebVtt.passages(vtt)).isEqualTo(List.of(
                new WebVtt.Passage(1, "When two people change the same line, Git reports a merge conflict, and you choose what to keep."),
                new WebVtt.Passage(8, "Tom & Dara will show you."),
                new WebVtt.Passage(3723, "Goodbye")));
    }

    @Test
    void endsAPassageAfterAWhile_withoutPunctuation() {
        StringBuilder vtt = new StringBuilder("WEBVTT\n");
        for (int second = 10; second < 50; second += 5) {
            vtt.append("\n00:%d.000 --> 00:%d.000\nword %d\n".formatted(second, second + 5, second));
        }

        assertThat(WebVtt.passages(vtt.toString())).extracting(WebVtt.Passage::startSeconds).containsExactly(10, 30);
    }
}
