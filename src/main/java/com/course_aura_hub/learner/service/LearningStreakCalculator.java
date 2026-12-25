package com.course_aura_hub.learner.service;

import com.course_aura_hub.learner.dto.LearningStreakResponse;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.NavigableSet;
import java.util.Set;
import java.util.TreeSet;

/**
 * Derives daily learning streaks from the calendar days on which a learner completed lessons.
 *
 * <p>Each week (Monday to Sunday) has one streak freeze. It covers a single missed day between two days of study,
 * or yesterday when the learner hasn't studied yet today, so the streak survives; the frozen day itself doesn't
 * add to the count. Two missed days in a row still end a streak. Nothing is stored: the freezes follow from the
 * days alone, the earliest gap in a week taking that week's freeze.</p>
 */
public final class LearningStreakCalculator {

    private LearningStreakCalculator() {
    }

    public static LearningStreakResponse calculate(Collection<LocalDate> activeDays, LocalDate today) {
        NavigableSet<LocalDate> days = new TreeSet<>(activeDays);
        // Lessons completed "in the future" (clock skew) don't build a streak
        days.removeIf(day -> day.isAfter(today));
        if (days.isEmpty()) {
            return LearningStreakResponse.NONE;
        }

        Set<LocalDate> frozen = frozenDays(days, today);

        // Longest: runs of study days, with frozen days holding them together
        int longest = 0;
        int run = 0;
        for (LocalDate day = days.first(); !day.isAfter(today); day = day.plusDays(1)) {
            if (days.contains(day)) {
                run++;
                longest = Math.max(longest, run);
            } else if (!frozen.contains(day)) {
                run = 0;
            }
        }

        // A streak is not broken until a whole day passes without study, so count back from yesterday if needed
        boolean activeToday = days.contains(today);
        int current = 0;
        List<LocalDate> frozenInStreak = new ArrayList<>();
        for (LocalDate day = activeToday ? today : today.minusDays(1); ; day = day.minusDays(1)) {
            if (days.contains(day)) {
                current++;
            } else if (frozen.contains(day)) {
                frozenInStreak.addFirst(day);
            } else {
                break;
            }
        }
        if (current == 0) {
            frozenInStreak.clear();
        }

        LocalDate weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        boolean freezeAvailable = frozen.stream().noneMatch(day -> !day.isBefore(weekStart));
        return new LearningStreakResponse(current, longest, activeToday, freezeAvailable, List.copyOf(frozenInStreak));
    }

    /**
     * The missed days a freeze covers: a day without study that follows a study day and comes before another (or
     * before today, which isn't over yet), at most one per week, the earliest gap first.
     */
    private static Set<LocalDate> frozenDays(NavigableSet<LocalDate> days, LocalDate today) {
        Set<LocalDate> frozen = new HashSet<>();
        Set<LocalDate> weeksUsed = new HashSet<>();
        for (LocalDate day = days.first().plusDays(1); day.isBefore(today); day = day.plusDays(1)) {
            LocalDate next = day.plusDays(1);
            boolean singleGap = !days.contains(day)
                    && days.contains(day.minusDays(1))
                    && (days.contains(next) || next.equals(today));
            LocalDate week = day.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
            if (singleGap && weeksUsed.add(week)) {
                frozen.add(day);
            }
        }
        return frozen;
    }
}
