/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.training.model;

/**
 * The kinds of exercise. Each has its own JSON schemas for the exercise content and for the
 * response. Quiz questions are graded against the exercise's validation; the practical tasks,
 * concept and form creation, by inspecting what the student created in OpenMRS.
 */
public enum ExerciseType {
	
	MULTIPLE_CHOICE(true),
	TRUE_FALSE(true),
	FILL_IN_BLANK(true),
	MATCHING(true),
	ORDERING(true),
	/** Several questions, each of one of the types above. */
	QUESTION_SET(true),
	
	CONCEPT_CREATION(false),
	FORM_CREATION(false),
	/** Work in the clinic apps: a patient to register, and what to record for them. */
	CLINIC_TASK(false);
	
	private final boolean gradedByValidation;
	
	ExerciseType(boolean gradedByValidation) {
		this.gradedByValidation = gradedByValidation;
	}
	
	/**
	 * @return whether answers are compared with the exercise's validation, which the type then requires
	 */
	public boolean isGradedByValidation() {
		return gradedByValidation;
	}
}
