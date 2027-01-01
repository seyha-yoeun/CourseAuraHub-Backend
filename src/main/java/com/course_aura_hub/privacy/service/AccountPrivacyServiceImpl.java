package com.course_aura_hub.privacy.service;

import com.course_aura_hub.auth.model.AuditEventType;
import com.course_aura_hub.auth.model.Role;
import com.course_aura_hub.auth.model.SessionRevocationReason;
import com.course_aura_hub.auth.model.User;
import com.course_aura_hub.auth.repository.UserRepository;
import com.course_aura_hub.auth.service.AuthAuditEntry;
import com.course_aura_hub.auth.service.AuthAuditService;
import com.course_aura_hub.auth.service.RefreshSessionService;
import com.course_aura_hub.chat.service.ChatService;
import com.course_aura_hub.common.exception.BusinessRuleException;
import com.course_aura_hub.common.exception.ForbiddenActionException;
import com.course_aura_hub.common.exception.ResourceNotFoundException;
import com.course_aura_hub.privacy.dto.DataExportResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class AccountPrivacyServiceImpl implements AccountPrivacyService {

    static final String DELETED_NAME = "Deleted learner";

    /** Learner data, keyed by the name it gets in the export. Each query takes :studentId or :userId. */
    private static final Map<String, String> EXPORT_QUERIES = exportQueries();

    private final UserRepository userRepository;
    private final RefreshSessionService refreshSessionService;
    private final AuthAuditService auditService;
    private final PasswordEncoder passwordEncoder;
    private final NamedParameterJdbcTemplate jdbc;
    private final ChatService chatService;

    @Override
    @Transactional(readOnly = true)
    public DataExportResponse export(UUID userId) {
        User user = userRepository.findById(userId).orElseThrow(() -> ResourceNotFoundException.of("User", userId));
        Map<String, Object> account = new LinkedHashMap<>();
        account.put("id", user.getId());
        account.put("email", user.getEmail());
        account.put("firstName", user.getFirstName());
        account.put("lastName", user.getLastName());
        account.put("role", user.getRole().name());
        account.put("provider", user.getProvider().name());
        account.put("imageUrl", user.getImageUrl());
        account.put("bio", user.getBio());
        account.put("website", user.getWebsite());
        account.put("twitter", user.getTwitter());
        account.put("emailVerified", user.isEmailVerified());
        account.put("mfaEnabled", user.isMfaEnabled());
        account.put("createdAt", user.getCreatedAt());

        Integer studentId = findStudentId(userId);
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("userId", userId)
                .addValue("studentId", studentId == null ? -1 : studentId);
        Map<String, Object> learner = studentId == null ? Map.of() : jdbc.queryForMap("""
                select name, email, avatar, total_spent as "totalSpent", joined_at as "joinedAt",
                       last_active as "lastActive", status, country, reminders_enabled as "remindersEnabled",
                       price_alerts_enabled as "priceAlertsEnabled"
                from students where id = :studentId
                """, params);

        Map<String, List<Map<String, Object>>> records = new LinkedHashMap<>();
        EXPORT_QUERIES.forEach((name, sql) -> records.put(name, jdbc.queryForList(sql, params)));
        log.info("Exported personal data for user {}", userId);
        return new DataExportResponse(Instant.now(), account, learner, records);
    }

    @Override
    @Transactional
    public void deleteAccount(UUID userId, String password, String confirmation) {
        User user = userRepository.findByIdForUpdate(userId)
                .orElseThrow(() -> ResourceNotFoundException.of("User", userId));
        if (!user.getEmail().equalsIgnoreCase(confirmation == null ? "" : confirmation.trim())) {
            throw new BusinessRuleException("Type your account email to confirm");
        }
        if (StringUtils.hasText(user.getPassword())
                && (password == null || !passwordEncoder.matches(password, user.getPassword()))) {
            auditService.record(AuthAuditEntry.failure(AuditEventType.ACCOUNT_DELETED, user, "WRONG_PASSWORD").build());
            throw new BusinessRuleException("Password is incorrect");
        }
        if (user.getRole() == Role.ROLE_ADMIN) {
            throw new ForbiddenActionException("Admins can't delete their own account. Ask another admin to change your role first.");
        }

        Integer studentId = findStudentId(userId);
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("userId", userId)
                .addValue("studentId", studentId == null ? -1 : studentId);
        BigDecimal balance = jdbc.queryForObject(
                "select coalesce(sum(balance), 0) from member_cards where student_id = :studentId",
                params, BigDecimal.class);
        if (balance != null && balance.signum() > 0) {
            throw new BusinessRuleException("Your member card still holds $" + balance
                    + ". Spend it or ask support to close the card before deleting your account.");
        }

        Integer openPayouts = jdbc.queryForObject("""
                select count(*) from payout_requests
                where instructor_id = :userId and status in ('REQUESTED', 'APPROVED')""", params, Integer.class);
        if (openPayouts != null && openPayouts > 0) {
            throw new BusinessRuleException("You have a payout in progress. Wait until it is paid or declined.");
        }

        // Sign-in methods and secrets
        for (String table : List.of("user_oauth_identities", "user_totp_credentials", "mfa_recovery_codes",
                "auth_one_time_tokens", "telegram_links", "notifications", "push_subscriptions",
                "push_muted_types", "idempotency_keys", "instructor_follows", "organization_team_members")) {
            jdbc.update("delete from " + table + " where user_id = :userId", params);
        }
        // Emails waiting to go to them, and the record of those sent (matched by address, before it is anonymized)
        jdbc.update("delete from email_outbox where lower(recipient) = lower(:email)",
                new MapSqlParameterSource("email", user.getEmail()));
        // Learner extras that are not records of money or achievement
        for (String table : List.of("wishlist_items", "cart_items", "lesson_notes", "lesson_ratings", "learner_reminders",
                "learner_goals", "course_announcement_recipients")) {
            jdbc.update("delete from " + table + " where student_id = :studentId", params);
        }
        jdbc.update("update orders set status = 'CANCELLED', checkout_url = null "
                + "where student_id = :studentId and status = 'PENDING'", params);
        // The code stops working; referrals stay as records of rewards already paid
        jdbc.update("delete from referral_codes where user_id = :userId", params);
        jdbc.update("update lesson_questions set author_id = null, author_name = :name where author_id = :userId",
                params.addValue("name", DELETED_NAME));
        jdbc.update("update lesson_answers set author_id = null, author_name = :name where author_id = :userId", params);
        // Survey answers were given in confidence, so they go rather than stay anonymized
        jdbc.update("delete from survey_responses where student_id = :studentId", params);
        jdbc.update("delete from survey_prompts where student_id = :studentId", params);
        jdbc.update("update course_certificates set learner_name = :name where student_id = :studentId", params);
        jdbc.update("update member_cards set holder_name = :name where student_id = :studentId", params);
        // Payouts stay as money records, without where the money went
        jdbc.update("update payout_requests set account_details = '', note = null where instructor_id = :userId", params);
        if (studentId != null) {
            jdbc.update("""
                    update students set name = :name, email = :studentEmail, avatar = '', country = '',
                           status = 'INACTIVE', reminders_enabled = false, price_alerts_enabled = false
                    where id = :studentId
                    """, params.addValue("studentEmail", "deleted-student-" + studentId + "@deleted.invalid"));
            // Nothing renews for a deleted account; payments stay as money records
            jdbc.update("""
                    update subscriptions set status = 'CANCELLED', cancelled_at = now()
                    where student_id = :studentId and status in ('PENDING', 'ACTIVE', 'PAST_DUE')
                    """, params);
        }

        jdbc.update("delete from calendar_tokens where user_id = :userId", params);
        refreshSessionService.revokeAllSessions(userId, SessionRevocationReason.ACCOUNT_DELETED);
        // Chat: leave groups (handing ownership on), drop message bodies and files, blocks and settings
        chatService.eraseAccount(userId);
        // Submitted code is the learner's own work; completed lessons stay completed
        jdbc.update("delete from code_submissions where student_id = :studentId", params);
        user.setEmail(("deleted-" + userId + "@deleted.invalid").toLowerCase(Locale.ROOT));
        user.setFirstName("Deleted");
        user.setLastName("user");
        user.setPassword(null);
        user.setProviderId(null);
        user.setImageUrl(null);
        user.setBio(null);
        user.setWebsite(null);
        user.setTwitter(null);
        user.setAccessToken(null);
        user.setRefreshToken(null);
        user.setRefreshTokenExpiresAt(null);
        user.setMfaEnabled(false);
        user.setEnabled(false);
        user.setTokenVersion(user.getTokenVersion() + 1);
        userRepository.save(user);
        // Questions to the study assistant are the learner's own words
        jdbc.update("delete from assistant_conversations where student_id = :studentId", params);
        jdbc.update("delete from assistant_usage where student_id = :studentId", params);

        // The audit row keeps the user id only, so the old address is not kept here either
        auditService.record(AuthAuditEntry.builder()
                .type(AuditEventType.ACCOUNT_DELETED)
                .outcome(com.course_aura_hub.auth.model.AuditOutcome.SUCCESS)
                .userId(userId)
                .build());
        log.info("Deleted account {}", userId);
    }

    private Integer findStudentId(UUID userId) {
        List<Integer> ids = jdbc.queryForList("select id from students where user_id = :userId",
                Map.of("userId", userId), Integer.class);
        return ids.isEmpty() ? null : ids.getFirst();
    }

    private static Map<String, String> exportQueries() {
        Map<String, String> queries = new LinkedHashMap<>();
        queries.put("courses", """
                select c.slug, c.title, sc.completed from student_courses sc
                join courses c on c.id = sc.course_id where sc.student_id = :studentId order by c.title""");
        queries.put("subscriptionPayments", """
                select p.payment_number as "paymentNumber", sp.name as plan, p.amount, p.currency, p.status,
                       p.period_start as "periodStart", p.period_end as "periodEnd", p.paid_at as "paidAt"
                from subscription_payments p join subscriptions s on s.id = p.subscription_id
                join subscription_plans sp on sp.id = s.plan_id where s.student_id = :studentId order by p.created_at""");
        queries.put("enrollments", """
                select c.slug, e.enrolled_at as "enrolledAt", e.amount from enrollments e
                join courses c on c.id = e.course_id where e.student_id = :studentId order by e.enrolled_at""");
        queries.put("organizationTeams", """
                select o.name as organization, t.name as team, tm.added_at as "addedAt"
                from organization_team_members tm join organization_teams t on t.id = tm.team_id
                join organizations o on o.id = tm.organization_id where tm.user_id = :userId order by tm.added_at""");
        queries.put("assignedTraining", """
                select o.name as organization, c.slug, a.assigned_at as "assignedAt", a.due_at as "dueAt"
                from organization_seat_assignments a join organization_seats s on s.id = a.seat_id
                join organizations o on o.id = s.organization_id join courses c on c.id = s.course_id
                where a.user_id = :userId order by a.assigned_at""");
        queries.put("orders", """
                select o.order_number as "orderNumber", c.slug, o.list_amount as "listAmount",
                       o.discount_amount as "discountAmount", o.amount, o.currency, o.status, o.provider,
                       o.created_at as "createdAt", o.paid_at as "paidAt", o.refunded_at as "refundedAt"
                from orders o join courses c on c.id = o.course_id where o.student_id = :studentId order by o.created_at""");
        queries.put("referrals", """
                select r.status, r.reward_amount as "rewardAmount", r.created_at as "createdAt",
                       r.rewarded_at as "rewardedAt"
                from referrals r where r.referrer_user_id = :userId order by r.created_at""");
        queries.put("certificates", """
                select certificate_number as "certificateNumber", course_title as "courseTitle", issued_at as "issuedAt"
                from course_certificates where student_id = :studentId order by issued_at""");
        queries.put("liveAttendance", """
                select s.title, s.starts_at as "startsAt", a.joined_at as "joinedAt" from live_attendance a
                join live_sessions s on s.id = a.session_id where a.student_id = :studentId order by a.joined_at""");
        queries.put("lessonProgress", """
                select l.title as lesson, lp.completed_at as "completedAt" from lesson_progress lp
                join lessons l on l.id = lp.lesson_id where lp.student_id = :studentId order by lp.completed_at""");
        queries.put("quizAttempts", """
                select l.title as lesson, qa.score_percent as "scorePercent", qa.passed, qa.submitted_at as "submittedAt"
                from quiz_attempts qa join lessons l on l.id = qa.lesson_id where qa.student_id = :studentId""");
        queries.put("codeSubmissions", """
                select l.title as lesson, c.language, c.code, c.passed, c.passed_tests as "passedTests",
                       c.total_tests as "totalTests", c.created_at as "createdAt"
                from code_submissions c join lessons l on l.id = c.lesson_id
                where c.student_id = :studentId order by c.created_at""");
        queries.put("assignmentSubmissions", """
                select s.file_name as "fileName", s.comment, s.status, s.score, s.feedback,
                       s.rubric_scores::text as "rubricScores", s.submitted_at as "submittedAt"
                from assignment_submissions s where s.student_id = :studentId""");
        queries.put("groupAnnouncements", """
                select c.slug, a.title, a.sent_at as "sentAt" from course_announcement_recipients r
                join course_announcements a on a.id = r.announcement_id join courses c on c.id = a.course_id
                where r.student_id = :studentId order by a.sent_at""");
        queries.put("surveyResponses", """
                select c.slug, r.nps_score as "npsScore", r.answers::text as answers, r.created_at as "createdAt"
                from survey_responses r join course_surveys s on s.id = r.survey_id join courses c on c.id = s.course_id
                where r.student_id = :studentId order by r.created_at""");
        queries.put("reviews", """
                select c.slug, r.rating, r.comment, r.created_at as "createdAt" from course_reviews r
                join courses c on c.id = r.course_id where r.student_id = :studentId""");
        queries.put("assistantMessages", """
                select l.title as lesson, m.role, m.content, m.created_at as "createdAt"
                from assistant_messages m join assistant_conversations c on c.id = m.conversation_id
                join lessons l on l.id = c.lesson_id where c.student_id = :studentId order by m.id""");
        queries.put("notes", """
                select l.title as lesson, n.body, n.position_seconds as "positionSeconds", n.created_at as "createdAt"
                from lesson_notes n join lessons l on l.id = n.lesson_id where n.student_id = :studentId""");
        queries.put("lessonRatings", """
                select l.title as lesson, r.helpful, r.reason, r.comment, r.updated_at as "updatedAt"
                from lesson_ratings r join lessons l on l.id = r.lesson_id where r.student_id = :studentId""");
        queries.put("following", """
                select p.handle, f.created_at as "followedAt" from instructor_follows f
                join instructor_profiles p on p.user_id = f.instructor_id where f.user_id = :userId order by f.created_at""");
        queries.put("pushDevices", """
                select user_agent as "userAgent", created_at as "createdAt", last_success_at as "lastSuccessAt"
                from push_subscriptions where user_id = :userId order by created_at""");
        queries.put("questions", """
                select q.body, q.resolved, q.created_at as "createdAt" from lesson_questions q where q.author_id = :userId""");
        queries.put("answers", """
                select a.body, a.created_at as "createdAt" from lesson_answers a where a.author_id = :userId""");
        queries.put("learningGoal", """
                select weekly_lessons_target as "weeklyLessonsTarget", leaderboard_visible as "leaderboardVisible",
                       updated_at as "updatedAt"
                from learner_goals where student_id = :studentId""");
        queries.put("wishlist", """
                select c.slug, w.created_at as "createdAt" from wishlist_items w
                join courses c on c.id = w.course_id where w.student_id = :studentId""");
        queries.put("memberCardTransactions", """
                select t.type, t.amount, t.created_at as "createdAt" from member_card_transactions t
                join member_cards m on m.id = t.card_id where m.student_id = :studentId order by t.created_at""");
        queries.put("payouts", """
                select p.amount, p.currency, p.method, p.account_details as "accountDetails", p.status,
                       p.created_at as "createdAt", p.paid_at as "paidAt"
                from payout_requests p where p.instructor_id = :userId order by p.created_at""");
        queries.put("signInProviders", """
                select provider, email, created_at as "linkedAt", last_login_at as "lastLoginAt"
                from user_oauth_identities where user_id = :userId""");
        queries.put("chatMessages", """
                select m.conversation_id as "conversationId", lower(cv.type) as "conversationType", m.body,
                       m.created_at as "sentAt", m.deleted_at as "deletedAt"
                from chat_messages m join chat_conversations cv on cv.id = m.conversation_id
                where m.sender_id = :userId and m.kind = 'TEXT' order by m.id""");
        queries.put("chatMemberships", """
                select p.conversation_id as "conversationId", lower(cv.type) as "conversationType", cv.title,
                       lower(p.role) as role, p.joined_at as "joinedAt", p.left_at as "leftAt", p.muted,
                       p.pinned_at as "pinnedAt"
                from chat_participants p join chat_conversations cv on cv.id = p.conversation_id
                where p.user_id = :userId order by p.joined_at""");
        queries.put("chatInvites", """
                select conversation_id as "conversationId", lower(status) as status,
                       case when invitee_id = :userId then 'received' else 'sent' end as direction,
                       created_at as "createdAt", responded_at as "respondedAt"
                from chat_group_invites where invitee_id = :userId or inviter_id = :userId order by created_at""");
        queries.put("chatMessagesDeletedForMe", "select message_id as \"messageId\", created_at as \"deletedAt\" "
                + "from chat_message_hidden_for where user_id = :userId order by created_at");
        queries.put("chatMessageEdits", """
                select e.message_id as "messageId", e.body, e.edited_at as "editedAt"
                from chat_message_edits e join chat_messages m on m.id = e.message_id
                where m.sender_id = :userId order by e.id""");
        queries.put("chatPins", "select conversation_id as \"conversationId\", message_id as \"messageId\", "
                + "pinned_at as \"pinnedAt\" from chat_pins where pinned_by = :userId order by pinned_at");
        queries.put("chatMentionsOfMe", "select message_id as \"messageId\" from chat_message_mentions "
                + "where user_id = :userId order by message_id");
        queries.put("chatAnswersMarked", "select question_message_id as \"questionMessageId\", answer_message_id as "
                + "\"answerMessageId\", marked_at as \"markedAt\" from chat_answers where marked_by = :userId order by marked_at");
        queries.put("chatReactions", "select message_id as \"messageId\", emoji, created_at as \"reactedAt\" "
                + "from chat_message_reactions where user_id = :userId order by created_at");
        queries.put("chatBlocks", """
                select blocked_id as "blockedUserId", created_at as "blockedAt" from chat_blocks where blocker_id = :userId""");
        queries.put("chatSettings", """
                select lower(direct_messages) as "directMessages", show_presence as "showPresence"
                from chat_settings where user_id = :userId""");
        queries.put("chatPresence", """
                select max(seen_at) as "lastSeenAt" from chat_presence where user_id = :userId having count(*) > 0""");
        // Money requests replayable for 24 hours: what was sent where and when, not the stored responses
        queries.put("idempotencyKeys", """
                select method, path, lower(status) as status, created_at as "createdAt"
                from idempotency_keys where user_id = :userId order by created_at""");
        // Subjects and dates only: bodies can hold codes and links, and sent ones are already cleared
        queries.put("emails", """
                select subject, lower(status) as status, created_at as "createdAt", sent_at as "sentAt"
                from email_outbox where lower(recipient) = (select lower(email) from users where id = :userId)
                order by created_at""");
        return queries;
    }
}
