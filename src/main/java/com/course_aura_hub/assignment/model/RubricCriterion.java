package com.course_aura_hub.assignment.model;

/**
 * One line of an assignment's rubric, stored as JSON on the assignment.
 *
 * @param id          changes whenever the criterion does, so a grade can't be given against an outdated rubric
 * @param description what earns the points, or null
 */
public record RubricCriterion(String id, String title, String description, int maxPoints) {
}
