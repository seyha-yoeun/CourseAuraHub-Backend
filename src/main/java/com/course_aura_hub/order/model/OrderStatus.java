package com.course_aura_hub.order.model;

public enum OrderStatus {
    PENDING,
    PAID,
    FAILED,
    CANCELLED,
    REFUNDED,
    /** Left unpaid past its checkout window; a payment that still arrives is honoured. */
    EXPIRED
}
