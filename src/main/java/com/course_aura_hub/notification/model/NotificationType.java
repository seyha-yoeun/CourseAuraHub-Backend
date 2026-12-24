package com.course_aura_hub.notification.model;

import java.util.Locale;

public enum NotificationType {
    ENROLLED,
    SUBSCRIPTION,
    PAYMENT_FAILED,
    ORDER_REFUNDED,
    REFUND_REQUEST,
    CERTIFICATE_ISSUED,
    NEW_LESSON,
    LIVE_SESSION,
    COURSE_UPDATED,
    NEW_ENROLLMENT,
    COURSE_COMPLETED,
    MEMBER_CARD,
    PAYOUT,
    LESSON_QUESTION,
    CHAT_MESSAGE,
    CHAT_MENTION,
    ASSIGNMENT,
    COURSE_REVIEW,
    COURSE_SURVEY,
    COURSE_REMINDER,
    PRICE_DROP,
    CART_REMINDER,
    INSTRUCTOR_UPDATE,
    ANNOUNCEMENT,
    WEEKLY_REPORT;

    public String apiValue() {
        return name().toLowerCase(Locale.ROOT);
    }
}
