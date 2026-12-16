package com.course_aura_hub.learner.service;

/** Tells learners when a course on their wishlist goes on sale. */
public interface PriceAlertService {

    /**
     * Announces sales that have started since the last run to the learners who saved the course, each sale once.
     *
     * @return how many sales were handled; fewer than {@code batchSize} means none are left
     */
    int announceStartedSales(int batchSize);

    boolean isEnabled(String email);

    boolean setEnabled(String email, boolean enabled);
}
