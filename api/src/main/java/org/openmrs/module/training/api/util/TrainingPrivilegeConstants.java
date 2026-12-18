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
 * Names of the privileges this module declares in config.xml.
 */
public final class TrainingPrivilegeConstants {
	
	/** Read courses, lessons, exercises and their structure. */
	public static final String GET_COURSES = "Get Training Courses";
	
	/** Create, edit, publish, retire and unretire courses, lessons and exercises, and upload media. */
	public static final String MANAGE_COURSES = "Manage Training Courses";
	
	/**
	 * Delete courses, lessons and exercises from the database. The module's roles do not have it;
	 * administrators have every privilege.
	 */
	public static final String PURGE_COURSES = "Purge Training Courses";
	
	/** Enroll in courses, work through them, submit exercise attempts and give feedback. */
	public static final String TAKE_COURSES = "Take Training Courses";
	
	/** View analytics for courses, exercises and other users' enrollments. */
	public static final String VIEW_ANALYTICS = "View Training Analytics";
	
	private TrainingPrivilegeConstants() {
	}
}
