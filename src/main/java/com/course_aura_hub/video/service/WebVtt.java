package com.course_aura_hub.video.service;

import org.springframework.web.util.HtmlUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** Reads the spoken text out of WebVTT caption files. */
final class WebVtt {

    /** A passage ends at the first sentence end after this many characters... */
    private static final int ENOUGH_TEXT = 80;
    /** ...or here at the latest, as automatic captions often have no punctuation. */
    private static final int MAX_TEXT = 200;
    private static final int MAX_SECONDS = 20;

    private static final Pattern CUE_TIMING =
            Pattern.compile("^\\s*(?:(\\d{2,}):)?(\\d{2}):(\\d{2})\\.\\d{3}\\s+-->.*$");
    private static final Pattern TAG = Pattern.compile("<[^>]+>");
    private static final Pattern SENTENCE_END = Pattern.compile("[.?!។៕]$");

    /** Some spoken text and the second it starts at. */
    record Passage(int startSeconds, String text) {
    }

    private WebVtt() {
    }

    /** Everything that is said, as one text. */
    static String text(String vtt) {
        return lines(vtt).stream().map(Passage::text).collect(Collectors.joining(" "));
    }

    /** The cues joined into passages of a sentence or two, so a phrase split over two cues is still found. */
    static List<Passage> passages(String vtt) {
        List<Passage> passages = new ArrayList<>();
        StringBuilder text = new StringBuilder();
        int start = 0;
        for (Passage line : lines(vtt)) {
            if (!text.isEmpty() && (line.startSeconds() - start >= MAX_SECONDS || text.length() >= MAX_TEXT
                    || (text.length() >= ENOUGH_TEXT && SENTENCE_END.matcher(text).find()))) {
                passages.add(new Passage(start, text.toString()));
                text.setLength(0);
            }
            if (text.isEmpty()) {
                start = line.startSeconds();
            } else {
                text.append(' ');
            }
            text.append(line.text());
        }
        if (!text.isEmpty()) {
            passages.add(new Passage(start, text.toString()));
        }
        return passages;
    }

    /** Only the lines after each cue's timing, without markup. */
    private static List<Passage> lines(String vtt) {
        List<Passage> spokenLines = new ArrayList<>();
        String previous = null;
        // Postgres can't store a NUL character
        for (String block : vtt.replace("\uFEFF", "").replace("\u0000", "").split("\\R\\s*\\R")) {
            int start = -1;
            for (String line : block.lines().toList()) {
                // Header, NOTE, STYLE and REGION blocks have no timing line
                if (start < 0) {
                    Matcher timing = CUE_TIMING.matcher(line);
                    start = timing.matches() ? seconds(timing) : -1;
                    continue;
                }
                String spoken = HtmlUtils.htmlUnescape(TAG.matcher(line).replaceAll("")).strip();
                // Rolling captions often repeat the last line; keep it once
                if (!spoken.isEmpty() && !spoken.equals(previous)) {
                    spokenLines.add(new Passage(start, spoken));
                    previous = spoken;
                }
            }
        }
        return spokenLines;
    }

    private static int seconds(Matcher timing) {
        int hours = timing.group(1) == null ? 0 : Integer.parseInt(timing.group(1));
        return hours * 3600 + Integer.parseInt(timing.group(2)) * 60 + Integer.parseInt(timing.group(3));
    }
}
