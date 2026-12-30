package com.course_aura_hub.organization.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * How an organization's current members are doing on the courses it assigned them. Totals only; the member rows are in
 * the CSV report.
 *
 * @param members          everyone in the organization
 * @param learners         members with at least one assigned course
 * @param activeLearners   learners who completed a lesson in those courses in the last 30 days
 * @param assignments      courses given out, one per member and course
 * @param completionRate   percentage of assignments completed
 * @param overdue          assignments past their deadline and not completed
 * @param minutesLearned   the length of the lessons completed: an estimate, since time on the page isn't tracked
 */
public record OrganizationAnalytics(
        long members,
        long learners,
        long activeLearners,
        long assignments,
        long completed,
        BigDecimal completionRate,
        long overdue,
        long minutesLearned,
        List<CourseTotals> courses
) {

    /**
     * @param seatsUsed       includes seats used by people who have left, unlike {@code assigned}
     * @param started         members with at least one completed lesson
     * @param averageProgress average percentage of lessons completed
     */
    public record CourseTotals(String courseSlug, String courseTitle, int seatsTotal, long seatsUsed, long assigned,
                               long started, long completed, BigDecimal averageProgress, long overdue, long minutesLearned) {
    }
}
