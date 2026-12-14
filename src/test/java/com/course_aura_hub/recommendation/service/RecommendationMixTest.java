package com.course_aura_hub.recommendation.service;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class RecommendationMixTest {

    @Test
    void trendingFirst_putsTrendingAheadWithoutRepeats() {
        assertThat(RecommendationMix.trendingFirst(List.of(7, 8), List.of(1, 7, 2, 3), 4))
                .containsExactly(7, 8, 1, 2);
    }

    @Test
    void trendingFirst_fillsFromTheOthersWhenNothingTrends() {
        assertThat(RecommendationMix.trendingFirst(List.of(), List.of(1, 2, 3), 2)).containsExactly(1, 2);
    }

    @Test
    void interleave_givesEveryThirdPlaceToTrending() {
        assertThat(RecommendationMix.interleave(List.of(1, 2, 3, 4, 5), List.of(8, 9), 3, 6))
                .containsExactly(1, 2, 8, 3, 4, 9);
    }

    @Test
    void interleave_skipsTrendingCoursesTheLearnerAlreadyHas() {
        assertThat(RecommendationMix.interleave(List.of(1, 2, 3, 4), List.of(1, 2, 9), 3, 5))
                .containsExactly(1, 2, 9, 3, 4);
    }

    @Test
    void interleave_letsEitherListFillTheRest() {
        assertThat(RecommendationMix.interleave(List.of(1), List.of(8, 9), 3, 4)).containsExactly(1, 8, 9);
        assertThat(RecommendationMix.interleave(List.of(1, 2, 3, 4), List.of(), 3, 3)).containsExactly(1, 2, 3);
    }
}
