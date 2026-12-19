package com.course_aura_hub.cart.service;

/** Nudges learners who left courses in their cart. */
public interface CartReminderService {

    /** @return how many learners were reminded */
    int sendDue();
}
