package com.course_aura_hub.cart.service;

import com.course_aura_hub.cart.config.CartReminderProperties;
import com.course_aura_hub.cart.repository.CartItemRepository;
import com.course_aura_hub.notification.model.NotificationType;
import com.course_aura_hub.notification.service.NotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

/** Goes out through NotificationService, so it reaches the app, email, push and any connected Telegram chat. */
@Slf4j
@Service
@RequiredArgsConstructor
public class CartReminderServiceImpl implements CartReminderService {

    static final String TITLE = "Still in your cart";
    static final String LINK = "/cart";

    private final CartItemRepository cartItemRepository;
    private final NotificationService notificationService;
    private final CartReminderProperties properties;

    @Override
    @Transactional
    public int sendDue() {
        Instant now = Instant.now();
        List<CartItemRepository.AbandonedCart> due = cartItemRepository.findAbandoned(
                now.minus(properties.idleAfter()), now.minus(properties.repeat()), properties.batchSize());
        if (due.isEmpty()) {
            return 0;
        }
        for (CartItemRepository.AbandonedCart cart : due) {
            notificationService.notifyStudent(cart.getStudentId(), NotificationType.CART_REMINDER, TITLE,
                    message(cart), LINK);
        }
        List<Integer> reminded = due.stream().map(CartItemRepository.AbandonedCart::getStudentId).toList();
        cartItemRepository.markCartReminded(reminded, now);
        return due.size();
    }

    private static String message(CartItemRepository.AbandonedCart cart) {
        long others = cart.getItems() - 1;
        if (others <= 0) {
            return "%s is still in your cart.".formatted(cart.getLatestTitle());
        }
        return others == 1
                ? "%s and 1 other course are still in your cart.".formatted(cart.getLatestTitle())
                : "%s and %d other courses are still in your cart.".formatted(cart.getLatestTitle(), others);
    }
}
