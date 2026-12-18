/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.training.api.util;

/**
 * Names and uuids of the roles the module activator creates.
 */
public final class TrainingRoleConstants {
	
	public static final String STUDENT = "Training: Student";
	
	/** Fixed so that clients can assign the role through the REST API, which looks roles up by uuid. */
	public static final String STUDENT_UUID = "4d8a8a2e-7b8e-4c42-9c4b-1f6e3f0b8a01";
	
	public static final String INSTRUCTOR = "Training: Instructor";
	
	public static final String INSTRUCTOR_UUID = "4d8a8a2e-7b8e-4c42-9c4b-1f6e3f0b8a02";
	
	public static final String ANALYST = "Training: Analyst";
	
	public static final String ANALYST_UUID = "4d8a8a2e-7b8e-4c42-9c4b-1f6e3f0b8a03";
	
	private TrainingRoleConstants() {
	}
}
