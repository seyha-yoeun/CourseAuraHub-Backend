package com.course_aura_hub.common.i18n;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

class NotificationTranslatorTest {

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{(\\w+)}");

    private final NotificationTranslator translator = new NotificationTranslator();

    @Test
    void english_passesThroughUnchanged() {
        assertThat(translator.title("Payment failed", Language.EN)).isEqualTo("Payment failed");
        assertThat(translator.message("Your order for Nuxt 3 Mastery was refunded.", Language.EN))
                .isEqualTo("Your order for Nuxt 3 Mastery was refunded.");
    }

    @Test
    void khmer_translatesFixedTitles() {
        assertThat(translator.title("Payment failed", Language.KM)).isEqualTo("ការទូទាត់មិនបានសម្រេច");
        assertThat(translator.title("Jane L. sent you a message", Language.KM)).isEqualTo("Jane L. បានផ្ញើសារមកអ្នក");
    }

    @Test
    void khmer_keepsTheValuesATemplateCarries() {
        assertThat(translator.message(
                "Your payment for Docker: From Zero (2026) didn't go through. You haven't been enrolled.", Language.KM))
                .isEqualTo("ការទូទាត់របស់អ្នកសម្រាប់ Docker: From Zero (2026) មិនបានសម្រេចទេ។ អ្នកមិនទាន់ត្រូវបានចុះឈ្មោះចូលរៀនទេ។");
        assertThat(translator.message("Pay 9.99 USD within 3 days to keep your access.", Language.KM))
                .isEqualTo("សូមបង់ 9.99 USD ក្នុងរយៈពេល 3 ថ្ងៃ ដើម្បីរក្សាសិទ្ធិចូលរៀនរបស់អ្នក។");
    }

    @Test
    void theMostSpecificTemplateWins() {
        assertThat(translator.message("You completed Nuxt 3 Mastery. Your certificate is ready.", Language.KM))
                .isEqualTo("អ្នកបានបញ្ចប់ Nuxt 3 Mastery។ វិញ្ញាបនបត្ររបស់អ្នករួចរាល់ហើយ។");
        assertThat(translator.message("Dara S. completed Nuxt 3 Mastery.", Language.KM))
                .isEqualTo("Dara S. បានបញ្ចប់ Nuxt 3 Mastery។");
        // A sale with an end date isn't mistaken for one without
        assertThat(translator.message(
                "Nuxt 3 Mastery is on sale for $36.00 (was $48.00) until 2026-12-20 (UTC).", Language.KM))
                .isEqualTo("Nuxt 3 Mastery កំពុងបញ្ចុះតម្លៃមកត្រឹម $36.00 (ពីមុន $48.00) រហូតដល់ 2026-12-20 (UTC)។");
        assertThat(translator.message("Nuxt 3 Mastery is on sale for $36.00 (was $48.00).", Language.KM))
                .isEqualTo("Nuxt 3 Mastery កំពុងបញ្ចុះតម្លៃមកត្រឹម $36.00 (ពីមុន $48.00)។");
        // Instructors you follow: a live class isn't mistaken for an enrolled learner's notice
        assertThat(translator.title("New course from Sokha Chan", Language.KM)).isEqualTo("វគ្គសិក្សាថ្មីពី Sokha Chan");
        assertThat(translator.message("Sokha Chan scheduled Office hours on Fri 1 Jan 2027, 09:00 (UTC).", Language.KM))
                .isEqualTo("Sokha Chan បានកំណត់ពេល Office hours នៅ Fri 1 Jan 2027, 09:00 (UTC)។");
        // Assigned training: a deadline isn't mistaken for part of the course title
        assertThat(translator.message("Acme gave you access to Nuxt 3 Mastery. Finish it by Fri 1 Jan 2027, 09:00 (UTC).", Language.KM))
                .isEqualTo("Acme បានផ្ដល់សិទ្ធិឱ្យអ្នកចូលរៀន Nuxt 3 Mastery។ សូមបញ្ចប់វាត្រឹម Fri 1 Jan 2027, 09:00 (UTC)។");
        // Abandoned carts: one course, one more, several more
        assertThat(translator.message("Nuxt 3 Mastery is still in your cart.", Language.KM))
                .isEqualTo("Nuxt 3 Mastery នៅក្នុងរទេះរបស់អ្នកនៅឡើយ។");
        assertThat(translator.message("Nuxt 3 Mastery and 1 other course are still in your cart.", Language.KM))
                .isEqualTo("Nuxt 3 Mastery និងវគ្គសិក្សា 1 ផ្សេងទៀត នៅក្នុងរទេះរបស់អ្នកនៅឡើយ។");
        assertThat(translator.message("Nuxt 3 Mastery and 3 other courses are still in your cart.", Language.KM))
                .isEqualTo("Nuxt 3 Mastery និងវគ្គសិក្សា 3 ផ្សេងទៀត នៅក្នុងរទេះរបស់អ្នកនៅឡើយ។");
    }

    @Test
    void unknownText_staysAsWritten() {
        assertThat(translator.message("Please bring your laptop to the next class", Language.KM))
                .isEqualTo("Please bring your laptop to the next class");
        assertThat(translator.title(null, Language.KM)).isNull();
    }

    @Test
    void everyTranslation_keepsTheSamePlaceholders() {
        Stream.of(NotificationTranslator.TITLES, NotificationTranslator.MESSAGES)
                .flatMap(entries -> entries.entrySet().stream())
                .forEach(entry -> assertThat(names(entry.getValue()))
                        .as(entry.getKey())
                        .isEqualTo(names(entry.getKey())));
    }

    private static Map<String, Long> names(String template) {
        Matcher matcher = PLACEHOLDER.matcher(template);
        Map<String, Long> counts = new TreeMap<>();
        while (matcher.find()) {
            counts.merge(matcher.group(1), 1L, Long::sum);
        }
        return counts;
    }
}
