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

import java.util.List;

import org.openmrs.User;
import org.openmrs.module.training.model.Course;
import org.openmrs.module.training.model.CourseEnrollment;
import org.openmrs.module.training.model.CourseModule;
import org.openmrs.module.training.model.ModuleProgress;

/**
 * Database access for enrollments and module progress.
 */
public interface TrainingEnrollmentDao {
	
	CourseEnrollment getCourseEnrollmentByUuid(String uuid);
	
	/**
	 * @param user the enrolled user, or null for all users
	 * @param course the course, or null for all courses
	 * @return the enrollments that are not voided, newest first
	 */
	List<CourseEnrollment> getCourseEnrollments(User user, Course course);
	
	/**
	 * @param user the enrolled user, or null for all users
	 * @param course the course, or null for all courses
	 * @param query words that must each be in the user's username or in a given, middle or family name
	 *            of the user, ignoring case; blank for all users
	 * @param startIndex the index of the first enrollment to return, or null for the first
	 * @param limit the most enrollments to return, or null for all
	 * @return the matching enrollments that are not voided, newest first
	 */
	List<CourseEnrollment> getCourseEnrollments(User user, Course course, String query, Integer startIndex, Integer limit);
	
	/**
	 * @return the number of enrollments that
	 *         {@link #getCourseEnrollments(User, Course, String, Integer, Integer)} finds without a
	 *         start index and a limit
	 */
	long getCountOfCourseEnrollments(User user, Course course, String query);
	
	CourseEnrollment saveCourseEnrollment(CourseEnrollment enrollment);
	
	/**
	 * @return whether anyone enrolled in the course, counting voided enrollments too
	 */
	boolean hasCourseEnrollments(Course course);
	
	/**
	 * Locks the enrollment's row until the transaction ends and reloads the enrollment, so that
	 * requests that change the same enrollment run one after the other. Call it before any other
	 * database access in the transaction: on MySQL a transaction reads from the snapshot taken at its
	 * first read, which would not show what the request it waited for committed. Writes the session's
	 * pending changes first, since the reload would discard them.
	 */
	void lockCourseEnrollment(CourseEnrollment enrollment);
	
	/**
	 * Locks the user's row until the transaction ends, so that requests that enroll the same user run
	 * one after the other. Call it before any other database access in the transaction, for the reason
	 * given at {@link #lockCourseEnrollment(CourseEnrollment)}.
	 */
	void lockUser(User user);
	
	ModuleProgress getModuleProgressByUuid(String uuid);
	
	/**
	 * @return the progress that is not voided, or null if the module was not started
	 */
	ModuleProgress getModuleProgress(CourseEnrollment enrollment, CourseModule courseModule);
	
	List<ModuleProgress> getModuleProgressByEnrollment(CourseEnrollment enrollment);
	
	/**
	 * @return the progress that is not voided, of the enrollments in the course that are not voided
	 */
	List<ModuleProgress> getModuleProgressInCourse(Course course);
	
	ModuleProgress saveModuleProgress(ModuleProgress moduleProgress);
	
	/**
	 * @return whether any enrollment has progress in the module, voided progress included, or last
	 *         accessed it
	 */
	boolean isCourseModuleStarted(CourseModule courseModule);
}
