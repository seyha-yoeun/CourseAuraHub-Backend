package com.course_aura_hub.learner.service;

import com.course_aura_hub.course.model.Course;
import com.course_aura_hub.course.model.CourseDiscount;
import com.course_aura_hub.course.model.CourseStatus;
import com.course_aura_hub.course.repository.CourseDiscountRepository;
import com.course_aura_hub.learner.repository.WishlistItemRepository;
import com.course_aura_hub.notification.model.NotificationType;
import com.course_aura_hub.notification.service.NotificationService;
import com.course_aura_hub.order.config.PaymentProperties;
import com.course_aura_hub.student.model.Student;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;

/** Goes out through NotificationService, so it reaches the app, email, push and any connected Telegram chat. */
@Slf4j
@Service
@RequiredArgsConstructor
public class PriceAlertServiceImpl implements PriceAlertService {

    static final String TITLE = "Wishlist course on sale";

    private final CourseDiscountRepository discountRepository;
    private final WishlistItemRepository wishlistItemRepository;
    private final NotificationService notificationService;
    private final LearnerAccountService learnerAccountService;
    private final PaymentProperties paymentProperties;

    @Override
    @Transactional
    public int announceStartedSales(int batchSize) {
        Instant now = Instant.now();
        List<CourseDiscount> started =
                discountRepository.findUnannouncedStartedBy(now, PageRequest.of(0, batchSize));
        if (started.isEmpty()) {
            return 0;
        }
        // Marked even when nobody is told, such as a sale that ended before this run, so it is never looked at again
        discountRepository.markWishlistNotified(started.stream().map(CourseDiscount::getId).toList(), now);
        for (CourseDiscount discount : started) {
            Course course = discount.getCourse();
            boolean onSaleNow = discount.isRunningAt(now)
                    && course.getStatus() == CourseStatus.PUBLISHED
                    && course.getPrice().signum() > 0;
            if (!onSaleNow) {
                continue;
            }
            List<Integer> recipients = wishlistItemRepository.findPriceAlertRecipients(course.getId());
            // Once: a second sale soon after doesn't pile up while the first alert is still unread
            notificationService.notifyStudentsOnce(recipients, NotificationType.PRICE_DROP, TITLE,
                    message(course, discount), "/courses/" + course.getSlug());
            log.info("Announced sale discountId={} courseId={} to {} wishlists", discount.getId(), course.getId(),
                    recipients.size());
        }
        return started.size();
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isEnabled(String email) {
        return learnerAccountService.findCurrentStudent(email).map(Student::isPriceAlertsEnabled).orElse(true);
    }

    @Override
    @Transactional
    public boolean setEnabled(String email, boolean enabled) {
        Student student = learnerAccountService.currentStudent(email);
        student.setPriceAlertsEnabled(enabled);
        log.info("Price alerts turned {} studentId={}", enabled ? "on" : "off", student.getId());
        return enabled;
    }

    private String message(Course course, CourseDiscount discount) {
        BigDecimal regular = course.getPrice();
        String sale = money(regular.subtract(discount.amountOff(regular)));
        if (discount.getEndsAt() == null) {
            return "%s is on sale for %s (was %s).".formatted(course.getTitle(), sale, money(regular));
        }
        return "%s is on sale for %s (was %s) until %s (UTC).".formatted(course.getTitle(), sale, money(regular),
                discount.getEndsAt().toString().substring(0, 10));
    }

    // Same style as receipts: $12.00 for dollars, 48000.00 KHR otherwise
    private String money(BigDecimal amount) {
        String value = amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
        String currency = paymentProperties.currency();
        return "USD".equals(currency) ? "$" + value : value + " " + currency;
    }
}
