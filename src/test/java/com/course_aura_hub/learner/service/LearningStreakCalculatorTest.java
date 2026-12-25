package com.course_aura_hub.learner.service;

import com.course_aura_hub.learner.dto.LearningStreakResponse;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class LearningStreakCalculatorTest {

    /** A Friday; its week runs from Monday 26 October to Sunday 1 November. */
    private static final LocalDate TODAY = LocalDate.of(2026, 10, 30);

    private static LocalDate daysAgo(int days) {
        return TODAY.minusDays(days);
    }

    @Test
    void noActivity_hasNoStreak() {
        assertThat(LearningStreakCalculator.calculate(List.of(), TODAY)).isEqualTo(LearningStreakResponse.NONE);
    }

    @Test
    void consecutiveDaysEndingToday_countAsCurrentStreak() {
        LearningStreakResponse streak = LearningStreakCalculator.calculate(List.of(TODAY, daysAgo(1), daysAgo(2)), TODAY);

        assertThat(streak).isEqualTo(new LearningStreakResponse(3, 3, true, true, List.of()));
    }

    @Test
    void streakEndingYesterday_isStillCurrent() {
        LearningStreakResponse streak = LearningStreakCalculator.calculate(List.of(daysAgo(1), daysAgo(2)), TODAY);

        assertThat(streak).isEqualTo(new LearningStreakResponse(2, 2, false, true, List.of()));
    }

    @Test
    void missedYesterday_isCoveredByThisWeeksFreeze_untilTodayEnds() {
        LearningStreakResponse streak = LearningStreakCalculator.calculate(
                List.of(daysAgo(2), daysAgo(5), daysAgo(6), daysAgo(7), daysAgo(8)), TODAY);

        // Monday and Tuesday were both missed, so that run ended; Thursday is frozen and Wednesday carries on
        assertThat(streak).isEqualTo(new LearningStreakResponse(1, 4, false, false, List.of(daysAgo(1))));
    }

    @Test
    void twoMissedDaysInARow_endTheStreak() {
        LearningStreakResponse streak = LearningStreakCalculator.calculate(List.of(daysAgo(3), daysAgo(4)), TODAY);

        assertThat(streak).isEqualTo(new LearningStreakResponse(0, 2, false, true, List.of()));
    }

    @Test
    void oneMissedDay_holdsTheStreakTogether_butIsNotCounted() {
        LearningStreakResponse streak = LearningStreakCalculator.calculate(
                List.of(TODAY, daysAgo(1), daysAgo(3), daysAgo(4)), TODAY);

        assertThat(streak).isEqualTo(new LearningStreakResponse(4, 4, true, false, List.of(daysAgo(2))));
    }

    @Test
    void onlyOneFreezeAWeek_theEarliestGapTakesIt() {
        // Tuesday and Thursday both missed, in the same week
        LearningStreakResponse streak = LearningStreakCalculator.calculate(
                List.of(TODAY, daysAgo(2), daysAgo(4), daysAgo(5)), TODAY);

        assertThat(streak).isEqualTo(new LearningStreakResponse(1, 3, true, false, List.of()));
    }

    @Test
    void eachWeekHasItsOwnFreeze() {
        // Sunday 25 October (last week) and Thursday 29 October (this week) both missed
        LearningStreakResponse streak = LearningStreakCalculator.calculate(
                List.of(TODAY, daysAgo(2), daysAgo(3), daysAgo(4), daysAgo(6), daysAgo(7)), TODAY);

        assertThat(streak).isEqualTo(new LearningStreakResponse(6, 6, true, false, List.of(daysAgo(5), daysAgo(1))));
    }

    @Test
    void aFreezeUsedLastWeek_leavesThisWeeksAvailable() {
        LearningStreakResponse streak = LearningStreakCalculator.calculate(
                List.of(TODAY, daysAgo(1), daysAgo(2), daysAgo(3), daysAgo(4), daysAgo(6)), TODAY);

        assertThat(streak).isEqualTo(new LearningStreakResponse(6, 6, true, true, List.of(daysAgo(5))));
    }

    @Test
    void duplicateDays_countOnce() {
        LearningStreakResponse streak = LearningStreakCalculator.calculate(List.of(TODAY, TODAY, daysAgo(1)), TODAY);

        assertThat(streak).isEqualTo(new LearningStreakResponse(2, 2, true, true, List.of()));
    }
}
