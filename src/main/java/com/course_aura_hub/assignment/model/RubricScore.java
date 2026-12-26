package com.course_aura_hub.assignment.model;

/** The points given for one criterion, stored as JSON on the submission with a copy of the criterion as graded. */
public record RubricScore(String criterionId, String title, String description, int maxPoints, int points, String comment) {
}
