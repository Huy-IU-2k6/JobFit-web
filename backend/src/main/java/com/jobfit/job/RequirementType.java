package com.jobfit.job;

/**
 * Importance of a skill for a job. {@code REQUIRED} skills carry twice the matching weight of
 * {@code PREFERRED} skills in the weighted match score.
 */
public enum RequirementType {
    REQUIRED,
    PREFERRED
}
