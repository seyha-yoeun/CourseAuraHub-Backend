package com.course_aura_hub.recommendation.service;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Mixes trending courses into a learner's suggestions without repeating a course. */
final class RecommendationMix {

    private RecommendationMix() {
    }

    /** Trending courses first, then the others: for a learner with nothing to go on yet. */
    static List<Integer> trendingFirst(List<Integer> trending, List<Integer> others, int limit) {
        Set<Integer> mixed = new LinkedHashSet<>();
        for (List<Integer> source : List.of(trending, others)) {
            for (Integer id : source) {
                if (mixed.size() == limit) {
                    return new ArrayList<>(mixed);
                }
                mixed.add(id);
            }
        }
        return new ArrayList<>(mixed);
    }

    /**
     * The learner's own suggestions in order, with every {@code every}-th place given to the next trending course
     * they don't already have. When either list runs out, the other fills the remaining places.
     */
    static List<Integer> interleave(List<Integer> own, List<Integer> trending, int every, int limit) {
        Set<Integer> mixed = new LinkedHashSet<>();
        Iterator<Integer> ownIds = own.iterator();
        Iterator<Integer> trendingIds = trending.iterator();
        while (mixed.size() < limit && (ownIds.hasNext() || trendingIds.hasNext())) {
            boolean trendingTurn = (mixed.size() + 1) % every == 0;
            Iterator<Integer> first = trendingTurn ? trendingIds : ownIds;
            Iterator<Integer> second = trendingTurn ? ownIds : trendingIds;
            if (!addNext(mixed, first)) {
                addNext(mixed, second);
            }
        }
        return new ArrayList<>(mixed);
    }

    /** Adds the next id from {@code ids} that isn't in {@code mixed} yet; false when {@code ids} has none left. */
    private static boolean addNext(Set<Integer> mixed, Iterator<Integer> ids) {
        while (ids.hasNext()) {
            if (mixed.add(ids.next())) {
                return true;
            }
        }
        return false;
    }
}
