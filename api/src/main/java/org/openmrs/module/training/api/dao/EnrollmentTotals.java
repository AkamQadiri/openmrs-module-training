/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.training.api.dao;

/**
 * Counts of a course's enrollments for its analytics, test enrollments left out.
 */
public class EnrollmentTotals {
	
	private final long total;
	
	private final long completed;
	
	private final long notPassed;
	
	private final long notStarted;
	
	private final long assigned;
	
	private final long overdue;
	
	private final long passed;
	
	private final Double averageScore;
	
	/**
	 * Takes the aggregates of a query, whose sums are null when the course has no enrollments.
	 */
	public EnrollmentTotals(Long total, Long completed, Long notPassed, Long notStarted, Long assigned, Long overdue,
	    Long passed, Double averageScore) {
		this.total = total;
		this.completed = valueOf(completed);
		this.notPassed = valueOf(notPassed);
		this.notStarted = valueOf(notStarted);
		this.assigned = valueOf(assigned);
		this.overdue = valueOf(overdue);
		this.passed = valueOf(passed);
		this.averageScore = averageScore;
	}
	
	private static long valueOf(Long sum) {
		return sum == null ? 0 : sum;
	}
	
	public long getTotal() {
		return total;
	}
	
	/**
	 * @return the completed enrollments but those below the pass mark they were completed with, which
	 *         are {@link #getNotPassed() not passed}
	 */
	public long getCompleted() {
		return completed;
	}
	
	public long getNotPassed() {
		return notPassed;
	}
	
	public long getNotStarted() {
		return notStarted;
	}
	
	public long getAssigned() {
		return assigned;
	}
	
	public long getOverdue() {
		return overdue;
	}
	
	/**
	 * @return the completed enrollments whose score reached the pass mark they were completed with
	 */
	public long getPassed() {
		return passed;
	}
	
	/**
	 * @return the average score of the enrollments completed, passed or not, that have one, or null if
	 *         none has
	 */
	public Double getAverageScore() {
		return averageScore;
	}
}
