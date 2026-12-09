package com.course_aura_hub.notification.email;

import com.course_aura_hub.common.email.AppMailProperties;
import com.course_aura_hub.common.email.EmailMessage;
import com.course_aura_hub.common.i18n.Language;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

import java.util.List;

/** Plain-text and HTML bodies for notification emails. Every dynamic value is HTML-escaped. */
@Component
@RequiredArgsConstructor
public class NotificationEmailRenderer {

    /** One notification as the email shows it; {@code link} is a frontend path or null. */
    public record Item(String title, String message, String link) {
    }

    private final AppMailProperties mailProperties;
    private final NotificationEmailProperties properties;

    public EmailMessage single(String to, String firstName, Item item, String unsubscribeUrl) {
        return single(to, firstName, item, unsubscribeUrl, Language.EN);
    }

    /** The item's title and message are already in the reader's language (see {@code NotificationServiceImpl}). */
    public EmailMessage single(String to, String firstName, Item item, String unsubscribeUrl, Language language) {
        return build(to, firstName, item.title(), List.of(item), null, unsubscribeUrl, language);
    }

    public EmailMessage digest(String to, String firstName, List<Item> items, int remaining, String unsubscribeUrl) {
        return digest(to, firstName, items, remaining, unsubscribeUrl, Language.EN);
    }

    public EmailMessage digest(String to, String firstName, List<Item> items, int remaining, String unsubscribeUrl,
                               Language language) {
        boolean khmer = language == Language.KM;
        String product = mailProperties.fromName();
        int total = items.size() + remaining;
        String subject = khmer
                ? "ព័ត៌មានថ្មី " + total + " ពី " + product
                : total == 1 ? "1 update from " + product : total + " updates from " + product;
        String more = remaining <= 0 ? null
                : khmer ? "និង " + remaining + " ទៀតនៅក្នុងកម្មវិធី។" : "and " + remaining + " more in the app.";
        return build(to, firstName, subject, items, more, unsubscribeUrl, language);
    }

    private EmailMessage build(String to, String firstName, String subject, List<Item> items, String footer, String unsubscribeUrl,
                               Language language) {
        boolean khmer = language == Language.KM;
        boolean noName = firstName == null || firstName.isBlank();
        String greeting = khmer
                ? (noName ? "សួស្ដី," : "សួស្ដី " + firstName + ",")
                : "Hi " + (noName ? "there" : firstName) + ",";
        StringBuilder text = new StringBuilder(greeting).append("\n\n");
        StringBuilder html = new StringBuilder("<p>").append(HtmlUtils.htmlEscape(greeting)).append("</p>");
        for (Item item : items) {
            String url = absolute(item.link());
            text.append("* ").append(item.title()).append('\n').append(item.message()).append('\n');
            html.append("<h3 style=\"margin:16px 0 4px\">").append(HtmlUtils.htmlEscape(item.title())).append("</h3>")
                    .append("<p style=\"margin:0 0 4px\">").append(HtmlUtils.htmlEscape(item.message())).append("</p>");
            if (url != null) {
                text.append(url).append('\n');
                html.append("<p style=\"margin:0\"><a href=\"").append(HtmlUtils.htmlEscape(url)).append("\">")
                        .append(khmer ? "បើកក្នុង " : "Open in ")
                        .append(HtmlUtils.htmlEscape(mailProperties.fromName())).append("</a></p>");
            }
            text.append('\n');
        }
        if (footer != null) {
            text.append(footer).append("\n\n");
            html.append("<p>").append(HtmlUtils.htmlEscape(footer)).append("</p>");
        }
        text.append(khmer ? "គ្រប់គ្រងអ៊ីមែលដែលអ្នកទទួល៖ " : "Manage which emails you get: ")
                .append(properties.appUrl().replaceAll("/+$", ""))
                .append("/account/notifications\n")
                .append(khmer ? "ឈប់ទទួលអ៊ីមែលទាំងនេះ៖ " : "Unsubscribe from these emails: ")
                .append(unsubscribeUrl).append('\n');
        html.append("<hr><p style=\"font-size:12px;color:#666\"><a href=\"")
                .append(HtmlUtils.htmlEscape(properties.appUrl().replaceAll("/+$", "") + "/account/notifications"))
                .append("\">").append(khmer ? "ការកំណត់អ៊ីមែល" : "Email settings").append("</a> · <a href=\"")
                .append(HtmlUtils.htmlEscape(unsubscribeUrl))
                .append("\">").append(khmer ? "ឈប់ទទួល" : "Unsubscribe").append("</a></p>");
        return new EmailMessage(to, subject, text.toString(), html.toString());
    }

    /** Only app-relative paths become links, so a stored value can never point mail readers elsewhere. */
    private String absolute(String link) {
        if (link == null || !link.startsWith("/") || link.startsWith("//")) {
            return null;
        }
        return properties.appUrl().replaceAll("/+$", "") + link;
    }
}
