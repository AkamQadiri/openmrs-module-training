/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.training.api;

import static org.openmrs.module.training.api.util.TrainingPrivilegeConstants.GET_COURSES;
import static org.openmrs.module.training.api.util.TrainingPrivilegeConstants.MANAGE_COURSES;
import static org.openmrs.module.training.api.util.TrainingPrivilegeConstants.PURGE_COURSES;

import java.util.List;

import org.openmrs.annotation.Authorized;
import org.openmrs.api.OpenmrsService;
import org.openmrs.module.training.model.Lesson;

/**
 * Manages lessons.
 */
public interface TrainingLessonService extends OpenmrsService {
	
	/**
	 * @return the lesson with the given uuid, or null if there is none
	 */
	@Authorized(GET_COURSES)
	Lesson getLessonByUuid(String uuid);
	
	/**
	 * @param query text in a name, in any language, ignoring case; blank for all lessons
	 * @return the matching lessons, oldest first
	 */
	@Authorized(MANAGE_COURSES)
	List<Lesson> searchLessons(String query, boolean includeRetired);
	
	/**
	 * Saves the lesson.
	 * 
	 * @throws org.openmrs.api.ValidationException if the lesson is invalid, such as content that does
	 *             not match the lesson content schema
	 */
	@Authorized(MANAGE_COURSES)
	Lesson saveLesson(Lesson lesson);
	
	/**
	 * Retires the lesson with the reason.
	 * 
	 * @throws org.openmrs.api.ValidationException if the reason is longer than its column
	 */
	@Authorized(MANAGE_COURSES)
	Lesson retireLesson(Lesson lesson, String reason);
	
	/**
	 * Unretires the lesson.
	 */
	@Authorized(MANAGE_COURSES)
	Lesson unretireLesson(Lesson lesson);
	
	/**
	 * Deletes the lesson from the database, with its names, descriptions and the voided course modules
	 * that showed it. A lesson that a course module shows, or that a student opened in any course
	 * module, cannot be purged; retire it instead.
	 * 
	 * @throws TrainingRuleException if a course module that is not voided shows the lesson, or a
	 *             student opened a module that shows it
	 */
	@Authorized(PURGE_COURSES)
	void purgeLesson(Lesson lesson);
}
