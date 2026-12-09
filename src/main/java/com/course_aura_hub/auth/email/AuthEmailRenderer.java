package com.course_aura_hub.auth.email;

import com.course_aura_hub.common.email.AppMailProperties;
import com.course_aura_hub.common.email.EmailMessage;
import com.course_aura_hub.common.i18n.Language;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Renders {@link AuthEmail} variants into plain-text and HTML bodies, in English or Khmer. All user-supplied values
 * are HTML-escaped.
 */
@Component
@RequiredArgsConstructor
public class AuthEmailRenderer {

    private static final DateTimeFormatter SIGN_IN_TIME =
            DateTimeFormatter.ofPattern("d MMM yyyy 'at' HH:mm 'UTC'", Locale.ENGLISH).withZone(ZoneOffset.UTC);
    private static final DateTimeFormatter SIGN_IN_TIME_KM =
            DateTimeFormatter.ofPattern("dd/MM/yyyy 'ម៉ោង' HH:mm 'UTC'", Locale.ENGLISH).withZone(ZoneOffset.UTC);

    private final AppMailProperties mailProperties;

    public EmailMessage render(AuthEmail email) {
        return render(email, Language.EN);
    }

    public EmailMessage render(AuthEmail email, Language language) {
        return language == Language.KM ? khmer(email) : english(email);
    }

    private EmailMessage english(AuthEmail email) {
        String product = mailProperties.fromName();
        return switch (email) {
            case AuthEmail.VerificationCode e -> build(e, Language.EN,
                    "Your " + product + " verification code",
                    "Use this code to verify your email address:",
                    e.code(),
                    "The code expires in " + describe(e.validFor(), Language.EN) + ". If you didn't create an account, you can ignore this email.");
            case AuthEmail.ExistingAccountRegistration e -> build(e, Language.EN,
                    "Sign-up attempt for your " + product + " account",
                    "Someone tried to create a new account with this email address, but you already have one.",
                    null,
                    "If this was you, sign in instead or use \"Forgot password\". If it wasn't, no action is needed; your account is unchanged.");
            case AuthEmail.PasswordReset e -> build(e, Language.EN,
                    "Reset your " + product + " password",
                    "We received a request to reset your password. Open this link to choose a new one:",
                    e.resetLink(),
                    "The link expires in " + describe(e.validFor(), Language.EN) + " and can be used once. If you didn't request a reset, ignore this email; your password stays the same.");
            case AuthEmail.PasswordChanged e -> build(e, Language.EN,
                    "Your " + product + " password was changed",
                    "The password for your account was just changed and all other sessions were signed out.",
                    null,
                    "If you didn't do this, reset your password immediately and contact support.");
            case AuthEmail.MfaEnabled e -> build(e, Language.EN,
                    "Two-factor authentication enabled on " + product,
                    "Two-factor authentication is now required when you sign in.",
                    null,
                    "If you didn't make this change, reset your password and contact support.");
            case AuthEmail.MfaDisabled e -> build(e, Language.EN,
                    "Two-factor authentication disabled on " + product,
                    "Two-factor authentication was turned off for your account.",
                    null,
                    "If you didn't make this change, reset your password immediately and contact support.");
            case AuthEmail.NewDeviceSignIn e -> build(e, Language.EN,
                    "New sign-in to your " + product + " account",
                    "Your account was just signed in on a device it hasn't used before: " + describeSignIn(e, Language.EN) + ".",
                    e.securityUrl(),
                    "If this was you, there's nothing to do. If it wasn't, sign that device out on the page above and change your password right away.");
        };
    }

    private EmailMessage khmer(AuthEmail email) {
        String product = mailProperties.fromName();
        return switch (email) {
            case AuthEmail.VerificationCode e -> build(e, Language.KM,
                    "លេខកូដផ្ទៀងផ្ទាត់ " + product + " របស់អ្នក",
                    "សូមប្រើលេខកូដនេះដើម្បីផ្ទៀងផ្ទាត់អាសយដ្ឋានអ៊ីមែលរបស់អ្នក៖",
                    e.code(),
                    "លេខកូដនេះនឹងផុតកំណត់ក្នុងរយៈពេល " + describe(e.validFor(), Language.KM) + "។ ប្រសិនបើអ្នកមិនបានបង្កើតគណនីទេ អ្នកអាចមិនអើពើអ៊ីមែលនេះបាន។");
            case AuthEmail.ExistingAccountRegistration e -> build(e, Language.KM,
                    "មានការព្យាយាមចុះឈ្មោះដោយប្រើគណនី " + product + " របស់អ្នក",
                    "មាននរណាម្នាក់បានព្យាយាមបង្កើតគណនីថ្មីដោយប្រើអាសយដ្ឋានអ៊ីមែលនេះ ប៉ុន្តែអ្នកមានគណនីរួចហើយ។",
                    null,
                    "ប្រសិនបើនេះជាអ្នក សូមចូលគណនីជំនួសវិញ ឬប្រើ \"ភ្លេចពាក្យសម្ងាត់\"។ ប្រសិនបើមិនមែនទេ អ្នកមិនចាំបាច់ធ្វើអ្វីទេ គណនីរបស់អ្នកនៅដដែល។");
            case AuthEmail.PasswordReset e -> build(e, Language.KM,
                    "កំណត់ពាក្យសម្ងាត់ " + product + " របស់អ្នកឡើងវិញ",
                    "យើងបានទទួលសំណើកំណត់ពាក្យសម្ងាត់របស់អ្នកឡើងវិញ។ សូមបើកតំណនេះដើម្បីជ្រើសរើសពាក្យសម្ងាត់ថ្មី៖",
                    e.resetLink(),
                    "តំណនេះនឹងផុតកំណត់ក្នុងរយៈពេល " + describe(e.validFor(), Language.KM) + " ហើយប្រើបានតែម្ដងប៉ុណ្ណោះ។ ប្រសិនបើអ្នកមិនបានស្នើសុំទេ សូមមិនអើពើអ៊ីមែលនេះ ពាក្យសម្ងាត់របស់អ្នកនៅដដែល។");
            case AuthEmail.PasswordChanged e -> build(e, Language.KM,
                    "ពាក្យសម្ងាត់ " + product + " របស់អ្នកត្រូវបានផ្លាស់ប្ដូរ",
                    "ពាក្យសម្ងាត់គណនីរបស់អ្នកទើបតែត្រូវបានផ្លាស់ប្ដូរ ហើយឧបករណ៍ផ្សេងទៀតទាំងអស់ត្រូវបានចាកចេញ។",
                    null,
                    "ប្រសិនបើអ្នកមិនបានធ្វើវាទេ សូមកំណត់ពាក្យសម្ងាត់របស់អ្នកឡើងវិញភ្លាមៗ ហើយទាក់ទងផ្នែកជំនួយ។");
            case AuthEmail.MfaEnabled e -> build(e, Language.KM,
                    "ការផ្ទៀងផ្ទាត់ពីរជំហានត្រូវបានបើកនៅលើ " + product,
                    "ចាប់ពីពេលនេះ ការផ្ទៀងផ្ទាត់ពីរជំហានត្រូវបានទាមទារនៅពេលអ្នកចូលគណនី។",
                    null,
                    "ប្រសិនបើអ្នកមិនបានធ្វើការផ្លាស់ប្ដូរនេះទេ សូមកំណត់ពាក្យសម្ងាត់របស់អ្នកឡើងវិញ ហើយទាក់ទងផ្នែកជំនួយ។");
            case AuthEmail.MfaDisabled e -> build(e, Language.KM,
                    "ការផ្ទៀងផ្ទាត់ពីរជំហានត្រូវបានបិទនៅលើ " + product,
                    "ការផ្ទៀងផ្ទាត់ពីរជំហានត្រូវបានបិទសម្រាប់គណនីរបស់អ្នក។",
                    null,
                    "ប្រសិនបើអ្នកមិនបានធ្វើការផ្លាស់ប្ដូរនេះទេ សូមកំណត់ពាក្យសម្ងាត់របស់អ្នកឡើងវិញភ្លាមៗ ហើយទាក់ទងផ្នែកជំនួយ។");
            case AuthEmail.NewDeviceSignIn e -> build(e, Language.KM,
                    "មានការចូលគណនី " + product + " របស់អ្នកពីឧបករណ៍ថ្មី",
                    "គណនីរបស់អ្នកទើបតែត្រូវបានចូលពីឧបករណ៍ដែលមិនធ្លាប់ប្រើពីមុន៖ " + describeSignIn(e, Language.KM) + "។",
                    e.securityUrl(),
                    "ប្រសិនបើនេះជាអ្នក អ្នកមិនចាំបាច់ធ្វើអ្វីទេ។ ប្រសិនបើមិនមែនទេ សូមចាកចេញពីឧបករណ៍នោះនៅលើទំព័រខាងលើ ហើយប្ដូរពាក្យសម្ងាត់របស់អ្នកភ្លាមៗ។");
        };
    }

    private EmailMessage build(AuthEmail email, Language language, String subject, String intro, String highlight, String outro) {
        boolean noName = email.firstName() == null || email.firstName().isBlank();
        String greeting = language == Language.KM
                ? (noName ? "សួស្ដី," : "សួស្ដី " + email.firstName() + ",")
                : "Hi " + (noName ? "there" : email.firstName()) + ",";

        StringBuilder text = new StringBuilder()
                .append(greeting).append("\n\n")
                .append(intro).append("\n\n");
        if (highlight != null) {
            text.append(highlight).append("\n\n");
        }
        text.append(outro).append("\n\n— ").append(mailProperties.fromName()).append('\n');

        StringBuilder html = new StringBuilder()
                .append("<div style=\"font-family:Arial,'Noto Sans Khmer','Khmer OS',sans-serif;font-size:15px;color:#1f2933;max-width:520px\">")
                .append("<p>").append(HtmlUtils.htmlEscape(greeting)).append("</p>")
                .append("<p>").append(HtmlUtils.htmlEscape(intro)).append("</p>");
        if (highlight != null) {
            String escaped = HtmlUtils.htmlEscape(highlight);
            if (highlight.startsWith("https://") || highlight.startsWith("http://")) {
                html.append("<p><a href=\"").append(escaped).append("\">").append(escaped).append("</a></p>");
            } else {
                html.append("<p style=\"font-size:28px;font-weight:bold;letter-spacing:6px\">").append(escaped).append("</p>");
            }
        }
        html.append("<p>").append(HtmlUtils.htmlEscape(outro)).append("</p>")
                .append("<p>— ").append(HtmlUtils.htmlEscape(mailProperties.fromName())).append("</p></div>");

        return new EmailMessage(email.to(), subject, text.toString(), html.toString(), expiresAt(email));
    }

    private static String describeSignIn(AuthEmail.NewDeviceSignIn email, Language language) {
        boolean khmer = language == Language.KM;
        StringBuilder text = new StringBuilder(email.device());
        if (email.location() != null && !email.location().isBlank()) {
            text.append(khmer ? " នៅជិត " : ", near ").append(email.location());
        }
        if (email.ipAddress() != null && !email.ipAddress().isBlank()) {
            text.append(" (IP ").append(email.ipAddress()).append(')');
        }
        return text.append(khmer ? " នៅថ្ងៃ " : ", on ")
                .append((khmer ? SIGN_IN_TIME_KM : SIGN_IN_TIME).format(email.signedInAt()))
                .toString();
    }

    /** A code or reset link is useless once it expires, so the outbox drops the email rather than send it late. */
    private static Instant expiresAt(AuthEmail email) {
        return switch (email) {
            case AuthEmail.VerificationCode e -> Instant.now().plus(e.validFor());
            case AuthEmail.PasswordReset e -> Instant.now().plus(e.validFor());
            default -> null;
        };
    }

    private static String describe(Duration duration, Language language) {
        long minutes = duration.toMinutes();
        if (minutes >= 60 && minutes % 60 == 0) {
            long hours = minutes / 60;
            return language == Language.KM ? hours + " ម៉ោង" : hours + (hours == 1 ? " hour" : " hours");
        }
        return language == Language.KM ? minutes + " នាទី" : minutes + (minutes == 1 ? " minute" : " minutes");
    }
}
