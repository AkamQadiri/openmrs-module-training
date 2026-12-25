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

import java.util.Date;

/**
 * A graded attempt, without the entities it refers to, for analytics over many students.
 */
public class AttemptRecord {
	
	private final Integer enrollmentId;
	
	private final Integer exerciseId;
	
	private final int attemptNumber;
	
	private final boolean correct;
	
	private final Date dateStarted;
	
	private final Date dateCompleted;
	
	private final String response;
	
	private final String evaluation;
	
	public AttemptRecord(Integer enrollmentId, Integer exerciseId, Integer attemptNumber, Boolean correct, Date dateStarted,
	    Date dateCompleted, String response, String evaluation) {
		this.enrollmentId = enrollmentId;
		this.exerciseId = exerciseId;
		this.attemptNumber = attemptNumber;
		this.correct = Boolean.TRUE.equals(correct);
		this.dateStarted = dateStarted;
		this.dateCompleted = dateCompleted;
		this.response = response;
		this.evaluation = evaluation;
	}
	
	public Integer getEnrollmentId() {
		return enrollmentId;
	}
	
	public Integer getExerciseId() {
		return exerciseId;
	}
	
	public int getAttemptNumber() {
		return attemptNumber;
	}
	
	public boolean isCorrect() {
		return correct;
	}
	
	public Date getDateStarted() {
		return dateStarted;
	}
	
	public Date getDateCompleted() {
		return dateCompleted;
	}
	
	public String getResponse() {
		return response;
	}
	
	public String getEvaluation() {
		return evaluation;
	}
}
