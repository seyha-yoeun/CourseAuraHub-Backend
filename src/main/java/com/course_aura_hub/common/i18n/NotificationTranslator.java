package com.course_aura_hub.common.i18n;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Khmer for the notifications the backend writes in English. Call sites keep composing English text; this matches it
 * against templates in which {@code {name}} stands for any value (a course title, an amount) and writes the Khmer
 * template with the same values. Text that matches nothing, such as a person's own words, stays as it is, so a
 * notification is never lost for want of a translation.
 *
 * <p>When you change a notification's English, change its template here too, or Khmer readers get the English.</p>
 */
@Component
public class NotificationTranslator {

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{(\\w+)}");

    /** Titles: mostly fixed text. */
    static final Map<String, String> TITLES = Map.ofEntries(
            Map.entry("Payment failed", "ការទូទាត់មិនបានសម្រេច"),
            Map.entry("Checkout expired", "ការទូទាត់បានផុតកំណត់"),
            Map.entry("Wishlist course on sale", "វគ្គសិក្សាក្នុងបញ្ជីចង់បានកំពុងបញ្ចុះតម្លៃ"),
            Map.entry("Still in your cart", "នៅក្នុងរទេះរបស់អ្នកនៅឡើយ"),
            Map.entry("Order refunded", "ការបញ្ជាទិញត្រូវបានសងប្រាក់វិញ"),
            Map.entry("New submission", "ការដាក់ស្នើកិច្ចការថ្មី"),
            Map.entry("Assignment passed", "កិច្ចការបានជាប់"),
            Map.entry("Assignment graded", "កិច្ចការត្រូវបានដាក់ពិន្ទុ"),
            Map.entry("Certificate earned", "ទទួលបានវិញ្ញាបនបត្រ"),
            Map.entry("Course completed", "បានបញ្ចប់វគ្គសិក្សា"),
            Map.entry("Group invite", "ការអញ្ជើងចូលក្រុម"),
            Map.entry("Support replied", "ផ្នែកជំនួយបានឆ្លើយតប"),
            Map.entry("New lesson", "មេរៀនថ្មី"),
            Map.entry("Weekly report", "របាយការណ៍ប្រចាំសប្ដាហ៍"),
            Map.entry("New lesson question", "សំណួរមេរៀនថ្មី"),
            Map.entry("Your question has a reply", "សំណួររបស់អ្នកមានការឆ្លើយតប"),
            Map.entry("You're enrolled", "អ្នកបានចុះឈ្មោះចូលរៀនហើយ"),
            Map.entry("New enrollment", "ការចុះឈ្មោះចូលរៀនថ្មី"),
            Map.entry("Gift sent", "បានផ្ញើអំណោយ"),
            Map.entry("Course waiting for review", "វគ្គសិក្សាកំពុងរង់ចាំការពិនិត្យ"),
            Map.entry("Course approved", "វគ្គសិក្សាត្រូវបានអនុម័ត"),
            Map.entry("Course needs changes", "វគ្គសិក្សាត្រូវការកែប្រែ"),
            Map.entry("Learning path completed", "បានបញ្ចប់ផ្លូវសិក្សា"),
            Map.entry("Live session scheduled", "វគ្គផ្សាយផ្ទាល់ត្រូវបានកំណត់ពេល"),
            Map.entry("Live session moved", "វគ្គផ្សាយផ្ទាល់ត្រូវបានប្ដូរពេល"),
            Map.entry("Live session cancelled", "វគ្គផ្សាយផ្ទាល់ត្រូវបានលុបចោល"),
            Map.entry("Live session starting soon", "វគ្គផ្សាយផ្ទាល់ជិតចាប់ផ្ដើមហើយ"),
            Map.entry("Live session in an hour", "វគ្គផ្សាយផ្ទាល់នឹងចាប់ផ្ដើមក្នុងរយៈពេលមួយម៉ោងទៀត"),
            Map.entry("New top-up request", "សំណើបញ្ចូលទឹកប្រាក់ថ្មី"),
            Map.entry("Top-up request declined", "សំណើបញ្ចូលទឹកប្រាក់ត្រូវបានបដិសេធ"),
            Map.entry("New member card application", "ពាក្យស្នើសុំកាតសមាជិកថ្មី"),
            Map.entry("Member card application declined", "ពាក្យស្នើសុំកាតសមាជិកត្រូវបានបដិសេធ"),
            Map.entry("Member card removed", "កាតសមាជិកត្រូវបានដកចេញ"),
            Map.entry("Member card topped up", "កាតសមាជិកត្រូវបានបញ្ចូលទឹកប្រាក់"),
            Map.entry("Member card balance reduced", "សមតុល្យកាតសមាជិកត្រូវបានកាត់បន្ថយ"),
            Map.entry("Member card approved", "កាតសមាជិកត្រូវបានអនុម័ត"),
            Map.entry("Content reported", "មាតិកាត្រូវបានរាយការណ៍"),
            Map.entry("Payout requested", "មានសំណើទូទាត់ប្រាក់"),
            Map.entry("Payout approved", "ការទូទាត់ប្រាក់ត្រូវបានអនុម័ត"),
            Map.entry("Payout declined", "ការទូទាត់ប្រាក់ត្រូវបានបដិសេធ"),
            Map.entry("Payout sent", "បានផ្ញើការទូទាត់ប្រាក់"),
            Map.entry("Refund requested", "មានសំណើសងប្រាក់វិញ"),
            Map.entry("Refund needs a decision", "ការសងប្រាក់វិញត្រូវការការសម្រេចចិត្ត"),
            Map.entry("Refund request declined", "សំណើសងប្រាក់វិញត្រូវបានបដិសេធ"),
            Map.entry("Training deadline", "កាលកំណត់នៃការបណ្ដុះបណ្ដាល"),
            Map.entry("Training due soon", "ការបណ្ដុះបណ្ដាលជិតដល់កាលកំណត់"),
            Map.entry("Training overdue", "ការបណ្ដុះបណ្ដាលហួសកាលកំណត់"),
            Map.entry("Keep going", "បន្តការសិក្សា"),
            Map.entry("Reply to your review", "ការឆ្លើយតបលើការវាយតម្លៃរបស់អ្នក"),
            Map.entry("Course changes waiting for review", "ការកែប្រែវគ្គសិក្សាកំពុងរង់ចាំការពិនិត្យ"),
            Map.entry("Course updated", "វគ្គសិក្សាត្រូវបានធ្វើបច្ចុប្បន្នភាព"),
            Map.entry("Changes approved", "ការកែប្រែត្រូវបានអនុម័ត"),
            Map.entry("Changes not approved", "ការកែប្រែមិនត្រូវបានអនុម័តទេ"),
            Map.entry("Subscription payment failed", "ការទូទាត់ការជាវមិនបានសម្រេច"),
            Map.entry("Subscription renewal due", "ដល់ពេលបន្តការជាវ"),
            Map.entry("Subscription active", "ការជាវបានចាប់ផ្ដើម"),
            Map.entry("Subscription renewed", "ការជាវត្រូវបានបន្ត"),
            Map.entry("Subscription ended", "ការជាវបានបញ្ចប់"),
            Map.entry("How is the course going?", "តើការសិក្សាវគ្គនេះយ៉ាងដូចម្ដេចហើយ?"),
            // Titles that carry a name or a conversation
            Map.entry("{name} sent you a message", "{name} បានផ្ញើសារមកអ្នក"),
            Map.entry("New message in {conversation}", "សារថ្មីក្នុង {conversation}"),
            Map.entry("New support message from {name}", "សារជំនួយថ្មីពី {name}"),
            Map.entry("{name} mentioned you in {conversation}", "{name} បានលើកឈ្មោះអ្នកក្នុង {conversation}"),
            Map.entry("New course from {name}", "វគ្គសិក្សាថ្មីពី {name}"),
            Map.entry("Live class from {name}", "ថ្នាក់ផ្សាយផ្ទាល់ពី {name}")
    );

    /** Messages: templates around the values call sites fill in. */
    static final Map<String, String> MESSAGES = Map.ofEntries(
            // Orders and payments
            Map.entry("Your payment for {course} didn't go through. You haven't been enrolled.",
                    "ការទូទាត់របស់អ្នកសម្រាប់ {course} មិនបានសម្រេចទេ។ អ្នកមិនទាន់ត្រូវបានចុះឈ្មោះចូលរៀនទេ។"),
            Map.entry("Your checkout for {course} wasn't paid within {minutes} minutes, so it expired. Nothing was charged; start again whenever you're ready.",
                    "ការទូទាត់របស់អ្នកសម្រាប់ {course} មិនបានបង់ក្នុងរយៈពេល {minutes} នាទី ដូច្នេះវាបានផុតកំណត់។ គ្មានប្រាក់ត្រូវបានកាត់ទេ។ អ្នកអាចចាប់ផ្ដើមម្ដងទៀតនៅពេលណាក៏បាន។"),
            Map.entry("Your checkout for {count} courses wasn't paid within {minutes} minutes, so it expired. Nothing was charged; check out from your cart again whenever you're ready.",
                    "ការទូទាត់របស់អ្នកសម្រាប់វគ្គសិក្សា {count} មិនបានបង់ក្នុងរយៈពេល {minutes} នាទី ដូច្នេះវាបានផុតកំណត់។ គ្មានប្រាក់ត្រូវបានកាត់ទេ។ អ្នកអាចទូទាត់ពីរទេះរបស់អ្នកម្ដងទៀតនៅពេលណាក៏បាន។"),
            Map.entry("Your order for {course} was refunded.", "ការបញ្ជាទិញរបស់អ្នកសម្រាប់ {course} ត្រូវបានសងប្រាក់វិញ។"),
            Map.entry("{name} asked for a refund on {course}.", "{name} បានស្នើសុំសងប្រាក់វិញសម្រាប់ {course}។"),
            Map.entry("An automatic refund on {course} could not run.",
                    "ការសងប្រាក់វិញដោយស្វ័យប្រវត្តិសម្រាប់ {course} មិនអាចដំណើរការបានទេ។"),
            Map.entry("Your refund request for {course} was declined: {note}",
                    "សំណើសងប្រាក់វិញរបស់អ្នកសម្រាប់ {course} ត្រូវបានបដិសេធ៖ {note}"),
            Map.entry("Your gift of {course} is on its way to {recipient}.", "អំណោយ {course} របស់អ្នកកំពុងផ្ញើទៅកាន់ {recipient}។"),
            Map.entry("Your code unlocked {course}.", "លេខកូដរបស់អ្នកបានបើកវគ្គសិក្សា {course}។"),
            // Instructors you follow
            Map.entry("{name} published {course}.", "{name} បានចេញផ្សាយ {course}។"),
            Map.entry("{name} scheduled {session} on {when} (UTC).", "{name} បានកំណត់ពេល {session} នៅ {when} (UTC)។"),
            // Abandoned carts
            Map.entry("{course} is still in your cart.", "{course} នៅក្នុងរទេះរបស់អ្នកនៅឡើយ។"),
            Map.entry("{course} and 1 other course are still in your cart.",
                    "{course} និងវគ្គសិក្សា 1 ផ្សេងទៀត នៅក្នុងរទេះរបស់អ្នកនៅឡើយ។"),
            Map.entry("{course} and {count} other courses are still in your cart.",
                    "{course} និងវគ្គសិក្សា {count} ផ្សេងទៀត នៅក្នុងរទេះរបស់អ្នកនៅឡើយ។"),
            // Wishlist sales
            Map.entry("{course} is on sale for {price} (was {original}) until {date} (UTC).",
                    "{course} កំពុងបញ្ចុះតម្លៃមកត្រឹម {price} (ពីមុន {original}) រហូតដល់ {date} (UTC)។"),
            Map.entry("{course} is on sale for {price} (was {original}).",
                    "{course} កំពុងបញ្ចុះតម្លៃមកត្រឹម {price} (ពីមុន {original})។"),
            // Learning
            Map.entry("You now have access to {course}.", "ឥឡូវនេះអ្នកអាចចូលរៀន {course} បានហើយ។"),
            Map.entry("{name} enrolled in {course}.", "{name} បានចុះឈ្មោះចូលរៀន {course}។"),
            Map.entry("{name} gave you access to {course}.", "{name} បានផ្ដល់សិទ្ធិឱ្យអ្នកចូលរៀន {course}។"),
            // Training an organization assigned with a deadline
            Map.entry("{name} gave you access to {course}. Finish it by {when} (UTC).",
                    "{name} បានផ្ដល់សិទ្ធិឱ្យអ្នកចូលរៀន {course}។ សូមបញ្ចប់វាត្រឹម {when} (UTC)។"),
            Map.entry("{name} asked you to finish {course} by {when} (UTC).",
                    "{name} បានស្នើឱ្យអ្នកបញ្ចប់ {course} ត្រឹម {when} (UTC)។"),
            Map.entry("Finish {course} by {when} (UTC).", "សូមបញ្ចប់ {course} ត្រឹម {when} (UTC)។"),
            Map.entry("{course} was due on {when} (UTC). You can still finish it.",
                    "{course} ត្រូវបញ្ចប់ត្រឹម {when} (UTC)។ អ្នកនៅតែអាចបញ្ចប់វាបាន។"),
            Map.entry("You completed {course}. Your certificate is ready.",
                    "អ្នកបានបញ្ចប់ {course}។ វិញ្ញាបនបត្ររបស់អ្នករួចរាល់ហើយ។"),
            Map.entry("You completed every course in {path}. Your path certificate is ready.",
                    "អ្នកបានបញ្ចប់គ្រប់វគ្គសិក្សាក្នុង {path}។ វិញ្ញាបនបត្រផ្លូវសិក្សារបស់អ្នករួចរាល់ហើយ។"),
            Map.entry("{name} completed {course}.", "{name} បានបញ្ចប់ {course}។"),
            Map.entry("{lesson} was added to {course}.", "{lesson} ត្រូវបានបន្ថែមទៅក្នុង {course}។"),
            Map.entry("Pick up {course} where you left off.", "បន្តរៀន {course} ពីកន្លែងដែលអ្នកបានឈប់។"),
            Map.entry("Two minutes of feedback helps us improve it.", "មតិយោបល់ត្រឹមតែពីរនាទីជួយយើងកែលម្អវគ្គនេះ។"),
            Map.entry("{name} submitted work for {lesson}.", "{name} បានដាក់ស្នើកិច្ចការសម្រាប់ {lesson}។"),
            Map.entry("{lesson}: {score}/100.", "{lesson}៖ {score}/100។"),
            Map.entry("{name} asked about {lesson}.", "{name} បានសួរអំពី {lesson}។"),
            Map.entry("{name} replied about {lesson}.", "{name} បានឆ្លើយតបអំពី {lesson}។"),
            Map.entry("{name} replied to your review of {course}.", "{name} បានឆ្លើយតបលើការវាយតម្លៃរបស់អ្នកចំពោះ {course}។"),
            Map.entry("{name} invited you to join \"{group}\"", "{name} បានអញ្ជើងអ្នកឱ្យចូលរួម \"{group}\""),
            // Live sessions
            Map.entry("{course}: {session} on {when} (UTC).", "{course}៖ {session} នៅ {when} (UTC)។"),
            Map.entry("{session} now starts {when} (UTC).", "{session} ឥឡូវចាប់ផ្ដើមនៅ {when} (UTC)។"),
            Map.entry("{session} on {when} (UTC) is cancelled.", "{session} នៅ {when} (UTC) ត្រូវបានលុបចោល។"),
            Map.entry("{session} starts in a few minutes.", "{session} នឹងចាប់ផ្ដើមក្នុងរយៈពេលប៉ុន្មាននាទីទៀត។"),
            Map.entry("{session} starts at {when} (UTC).", "{session} ចាប់ផ្ដើមនៅម៉ោង {when} (UTC)។"),
            // Instructors and course review
            Map.entry("{name} sent {course} for review.", "{name} បានផ្ញើ {course} ដើម្បីពិនិត្យ។"),
            Map.entry("{course} is now live.", "{course} ត្រូវបានដាក់ឱ្យប្រើប្រាស់ហើយ។"),
            Map.entry("{name} proposed changes to {course}.", "{name} បានស្នើការកែប្រែលើ {course}។"),
            Map.entry("{course} was updated by its instructor.", "{course} ត្រូវបានធ្វើបច្ចុប្បន្នភាពដោយគ្រូបង្រៀន។"),
            Map.entry("Your changes to {course} are now live.", "ការកែប្រែរបស់អ្នកលើ {course} ត្រូវបានដាក់ឱ្យប្រើប្រាស់ហើយ។"),
            Map.entry("A {kind} was reported: {reason}", "{kind} មួយត្រូវបានរាយការណ៍៖ {reason}"),
            // Payouts
            Map.entry("An instructor asked to be paid {amount} {currency}.",
                    "គ្រូបង្រៀនម្នាក់បានស្នើសុំទទួលប្រាក់ {amount} {currency}។"),
            Map.entry("Your payout of {amount} {currency} was approved and will be sent soon.",
                    "ការទូទាត់ប្រាក់ {amount} {currency} របស់អ្នកត្រូវបានអនុម័ត ហើយនឹងត្រូវបានផ្ញើឆាប់ៗនេះ។"),
            Map.entry("Your payout request was declined: {note}", "សំណើទូទាត់ប្រាក់របស់អ្នកត្រូវបានបដិសេធ៖ {note}"),
            Map.entry("We sent your payout of {amount} {currency}.", "យើងបានផ្ញើការទូទាត់ប្រាក់ {amount} {currency} ជូនអ្នកហើយ។"),
            // Member cards
            Map.entry("{name} asked for {amount} {currency}.", "{name} បានស្នើសុំ {amount} {currency}។"),
            Map.entry("{name} applied for a member card.", "{name} បានដាក់ពាក្យស្នើសុំកាតសមាជិក។"),
            Map.entry("Your member card {number} was removed.", "កាតសមាជិក {number} របស់អ្នកត្រូវបានដកចេញ។"),
            Map.entry("Your member card {number} is ready.", "កាតសមាជិក {number} របស់អ្នករួចរាល់ហើយ។"),
            Map.entry("{amount} {currency}. Your balance is now {balance}.", "{amount} {currency}។ សមតុល្យរបស់អ្នកឥឡូវនេះគឺ {balance}។"),
            // Subscriptions
            Map.entry("Your payment for {plan} didn't go through.", "ការទូទាត់របស់អ្នកសម្រាប់ {plan} មិនបានសម្រេចទេ។"),
            Map.entry("Pay {amount} {currency} within {days} days to keep your access.",
                    "សូមបង់ {amount} {currency} ក្នុងរយៈពេល {days} ថ្ងៃ ដើម្បីរក្សាសិទ្ធិចូលរៀនរបស់អ្នក។"),
            Map.entry("{plan} is active until {date} (UTC).", "{plan} មានសុពលភាពរហូតដល់ {date} (UTC)។"),
            Map.entry("Your subscription has ended because the renewal wasn't paid.",
                    "ការជាវរបស់អ្នកបានបញ្ចប់ ដោយសារការបន្តមិនត្រូវបានបង់ប្រាក់។"),
            Map.entry("Your subscription has ended, as you asked.", "ការជាវរបស់អ្នកបានបញ្ចប់ តាមការស្នើសុំរបស់អ្នក។"),
            // Admin reports
            Map.entry("Last {days} days: {enrollments} new enrollments and {revenue} in revenue.",
                    "{days} ថ្ងៃចុងក្រោយ៖ ការចុះឈ្មោះចូលរៀនថ្មី {enrollments} និងចំណូល {revenue}។")
    );

    private record Template(Pattern pattern, List<String> names, String khmer, int literalLength) {
    }

    private final Map<String, String> fixedTitles = new HashMap<>();
    private final List<Template> titleTemplates = new ArrayList<>();
    private final Map<String, String> fixedMessages = new HashMap<>();
    private final List<Template> messageTemplates = new ArrayList<>();

    public NotificationTranslator() {
        load(TITLES, fixedTitles, titleTemplates);
        load(MESSAGES, fixedMessages, messageTemplates);
    }

    public String title(String english, Language language) {
        return translate(english, language, fixedTitles, titleTemplates);
    }

    public String message(String english, Language language) {
        return translate(english, language, fixedMessages, messageTemplates);
    }

    private static String translate(String english, Language language, Map<String, String> fixed, List<Template> templates) {
        if (english == null || language != Language.KM) {
            return english;
        }
        String exact = fixed.get(english);
        if (exact != null) {
            return exact;
        }
        for (Template template : templates) {
            Matcher matcher = template.pattern().matcher(english);
            if (matcher.matches()) {
                String khmer = template.khmer();
                for (int i = 0; i < template.names().size(); i++) {
                    khmer = khmer.replace("{" + template.names().get(i) + "}", matcher.group(i + 1));
                }
                return khmer;
            }
        }
        return english;
    }

    private static void load(Map<String, String> entries, Map<String, String> fixed, List<Template> templates) {
        entries.forEach((english, khmer) -> {
            Matcher placeholders = PLACEHOLDER.matcher(english);
            if (!placeholders.find()) {
                fixed.put(english, khmer);
                return;
            }
            placeholders.reset();
            StringBuilder regex = new StringBuilder("^");
            List<String> names = new ArrayList<>();
            int last = 0;
            int literal = 0;
            while (placeholders.find()) {
                String text = english.substring(last, placeholders.start());
                regex.append(Pattern.quote(text)).append("(.+?)");
                literal += text.length();
                names.add(placeholders.group(1));
                last = placeholders.end();
            }
            String tail = english.substring(last);
            regex.append(Pattern.quote(tail)).append('$');
            literal += tail.length();
            templates.add(new Template(Pattern.compile(regex.toString(), Pattern.DOTALL), names, khmer, literal));
        });
        // The most specific template wins: "You completed {course}. Your certificate is ready." before "{name} completed {course}."
        templates.sort(Comparator.comparingInt(Template::literalLength).reversed());
    }
}
