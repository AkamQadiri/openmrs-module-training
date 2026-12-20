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

import static org.openmrs.module.training.api.util.TrainingPrivilegeConstants.TAKE_COURSES;
import static org.openmrs.module.training.api.util.TrainingPrivilegeConstants.VIEW_ANALYTICS;

import java.util.List;

import org.openmrs.User;
import org.openmrs.annotation.Authorized;
import org.openmrs.api.OpenmrsService;
import org.openmrs.module.training.model.Course;
import org.openmrs.module.training.model.CourseEnrollment;
import org.openmrs.module.training.model.CourseModule;
import org.openmrs.module.training.model.ModuleProgress;

/**
 * Manages enrollments and each student's progress through the modules of a course. Students can
 * change only their own enrollments, and read other users' enrollments only with the
 * {@value org.openmrs.module.training.api.util.TrainingPrivilegeConstants#VIEW_ANALYTICS}
 * privilege.
 */
public interface TrainingEnrollmentService extends OpenmrsService {
	
	/**
	 * @return the enrollment with the given uuid, or null if there is none
	 * @throws org.openmrs.api.APIAuthenticationException if the enrollment belongs to another user and
	 *             the caller cannot view analytics
	 */
	@Authorized({ TAKE_COURSES, VIEW_ANALYTICS })
	CourseEnrollment getCourseEnrollmentByUuid(String uuid);
	
	/**
	 * Finds enrollments a page at a time.
	 * 
	 * @param user the enrolled user, or null for all users
	 * @param course the course, or null for all courses
	 * @param query words that must each be in the student's username or in a given, middle or family
	 *            name of the student, ignoring case; blank for all students
	 * @param startIndex the index of the first enrollment to return, or null for the first
	 * @param limit the most enrollments to return, or null for all
	 * @return the matching enrollments that are not voided, newest first
	 * @throws org.openmrs.api.APIAuthenticationException if the user is not the caller, including null
	 *             for all users, and the caller cannot view analytics
	 */
	@Authorized({ TAKE_COURSES, VIEW_ANALYTICS })
	List<CourseEnrollment> getCourseEnrollments(User user, Course course, String query, Integer startIndex, Integer limit);
	
	/**
	 * @return the number of enrollments that
	 *         {@link #getCourseEnrollments(User, Course, String, Integer, Integer)} finds without a
	 *         start index and a limit
	 * @throws org.openmrs.api.APIAuthenticationException if the user is not the caller, including null
	 *             for all users, and the caller cannot view analytics
	 */
	@Authorized({ TAKE_COURSES, VIEW_ANALYTICS })
	long getCountOfCourseEnrollments(User user, Course course, String query);
	
	/**
	 * Enrolls the authenticated user in the course.
	 * 
	 * @return the new enrollment, or the existing one if the user is already enrolled
	 * @throws TrainingRuleException if the course is null, or the user is not enrolled yet and the
	 *             course is not published or is retired
	 */
	@Authorized(TAKE_COURSES)
	CourseEnrollment enrollInCourse(Course course);
	
	/**
	 * @return the first module of the course that the enrollment has not completed, or null when all
	 *         are completed
	 * @throws org.openmrs.api.APIAuthenticationException if the enrollment belongs to another user and
	 *             the caller cannot view analytics
	 */
	@Authorized({ TAKE_COURSES, VIEW_ANALYTICS })
	CourseModule getNextIncompleteModule(CourseEnrollment enrollment);
	
	/**
	 * @return the module progress with the given uuid, or null if there is none
	 * @throws org.openmrs.api.APIAuthenticationException if the enrollment belongs to another user and
	 *             the caller cannot view analytics
	 */
	@Authorized({ TAKE_COURSES, VIEW_ANALYTICS })
	ModuleProgress getModuleProgressByUuid(String uuid);
	
	/**
	 * @return the progress of each module the enrollment has started
	 * @throws org.openmrs.api.APIAuthenticationException if the enrollment belongs to another user and
	 *             the caller cannot view analytics
	 */
	@Authorized({ TAKE_COURSES, VIEW_ANALYTICS })
	List<ModuleProgress> getModuleProgress(CourseEnrollment enrollment);
	
	/**
	 * Records that the student opened the module and updates the enrollment's progress. Moving on from
	 * a lesson or an optional exercise completes it.
	 * 
	 * @return the module's progress
	 * @throws TrainingRuleException if the module is not in the course or a required module before it
	 *             is not completed
	 * @throws org.openmrs.api.APIAuthenticationException if the enrollment belongs to another user
	 */
	@Authorized(TAKE_COURSES)
	ModuleProgress startModule(CourseEnrollment enrollment, CourseModule courseModule);
	
	/**
	 * Marks the module as completed and updates the enrollment's progress. The progress counts the
	 * required modules, or all modules if the course has none, and the course is completed once they
	 * are.
	 * 
	 * @return the module's progress
	 * @throws TrainingRuleException if the module is not in the course, a required module before it is
	 *             not completed, or it is a required exercise without an attempt that was correct or
	 *             that used up the only try
	 * @throws org.openmrs.api.APIAuthenticationException if the enrollment belongs to another user
	 */
	@Authorized(TAKE_COURSES)
	ModuleProgress completeModule(CourseEnrollment enrollment, CourseModule courseModule);
}
