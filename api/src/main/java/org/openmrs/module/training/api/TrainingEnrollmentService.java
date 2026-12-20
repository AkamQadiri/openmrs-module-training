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

import static org.openmrs.module.training.api.util.TrainingPrivilegeConstants.MANAGE_COURSES;
import static org.openmrs.module.training.api.util.TrainingPrivilegeConstants.TAKE_COURSES;
import static org.openmrs.module.training.api.util.TrainingPrivilegeConstants.VIEW_ANALYTICS;

import java.util.Collection;
import java.util.Date;
import java.util.List;

import org.openmrs.Role;
import org.openmrs.User;
import org.openmrs.annotation.Authorized;
import org.openmrs.api.OpenmrsService;
import org.openmrs.module.training.model.Course;
import org.openmrs.module.training.model.CourseEnrollment;
import org.openmrs.module.training.model.CourseModule;
import org.openmrs.module.training.model.EnrollmentStatus;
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
	 * Finds the enrollments that someone assigned, for reporting who completed what they were assigned.
	 * Test enrollments and those in retired courses are left out.
	 * 
	 * @param course the course, or null for all courses
	 * @param role a role the student has, or null for all students
	 * @param status where the student stands, or null for all
	 * @param query words that must each be in the student's username or in a given, middle or family
	 *            name of the student, ignoring case; blank for all students
	 * @param startIndex the index of the first enrollment to return, or null for the first
	 * @param limit the most enrollments to return, or null for all
	 * @return the matching enrollments, those due first and those without a due date last
	 */
	@Authorized(VIEW_ANALYTICS)
	List<CourseEnrollment> getAssignedEnrollments(Course course, Role role, EnrollmentStatus status, String query,
	        Integer startIndex, Integer limit);
	
	/**
	 * @return the number of enrollments that
	 *         {@link #getAssignedEnrollments(Course, Role, EnrollmentStatus, String, Integer, Integer)}
	 *         finds without a start index and a limit
	 */
	@Authorized(VIEW_ANALYTICS)
	long getCountOfAssignedEnrollments(Course course, Role role, EnrollmentStatus status, String query);
	
	/**
	 * Enrolls the authenticated user in the course. A user who can manage courses can enroll in an
	 * unpublished course to try it out, which makes a test enrollment.
	 * 
	 * @return the new enrollment, or the existing one if the user is already enrolled
	 * @throws TrainingRuleException if the course is null, or the user is not enrolled yet and the
	 *             course is retired, or is not published and the user cannot manage courses
	 */
	@Authorized(TAKE_COURSES)
	CourseEnrollment enrollInCourse(Course course);
	
	/**
	 * Assigns the course to the users, enrolling those who are not enrolled yet. Assigning it again
	 * changes the due date.
	 * 
	 * @param dateDue when the course is due, or null for no due date
	 * @return the users' enrollments
	 * @throws TrainingRuleException if the course is not published or is retired, or a user is retired
	 *             or cannot take courses
	 */
	@Authorized(MANAGE_COURSES)
	List<CourseEnrollment> assignCourse(Course course, Collection<User> users, Date dateDue);
	
	/**
	 * Assigns the course to the users who have the role now and can take courses, as
	 * {@link #assignCourse(Course, Collection, Date)} does. Users who get the role later are not
	 * assigned. Finding the users needs the Get Users privilege.
	 * 
	 * @return the users' enrollments
	 * @throws TrainingRuleException if the course is not published or is retired
	 */
	@Authorized(MANAGE_COURSES)
	List<CourseEnrollment> assignCourseToRole(Course course, Role role, Date dateDue);
	
	/**
	 * Takes the assignment and its due date off the enrollment, which stays.
	 * 
	 * @return the enrollment
	 */
	@Authorized(MANAGE_COURSES)
	CourseEnrollment unassignCourse(CourseEnrollment enrollment);
	
	/**
	 * Lets the student do the module again: deletes its progress, voids the attempts at its exercise,
	 * and reopens a completed course if the module is one it needs.
	 */
	@Authorized(MANAGE_COURSES)
	void resetModule(CourseEnrollment enrollment, CourseModule courseModule);
	
	/**
	 * Lets the student start the course over: deletes the progress of every module and voids every
	 * attempt. The enrollment, its assignment and its feedback stay.
	 * 
	 * @return the enrollment
	 */
	@Authorized(MANAGE_COURSES)
	CourseEnrollment resetEnrollment(CourseEnrollment enrollment);
	
	/**
	 * The share of the exercises the course needs, the required ones or all of them in a course without
	 * required modules, that the student answered correctly at the first graded attempt; retries don't
	 * raise it.
	 * 
	 * @return the score in percent, or null if the course needs no exercises
	 * @throws org.openmrs.api.APIAuthenticationException if the enrollment belongs to another user and
	 *             the caller cannot view analytics
	 */
	@Authorized({ TAKE_COURSES, VIEW_ANALYTICS })
	Integer getScore(CourseEnrollment enrollment);
	
	/**
	 * @return whether the student completed the course with a score that reaches its pass mark, or null
	 *         until the course is completed and when it has no pass mark
	 * @throws org.openmrs.api.APIAuthenticationException if the enrollment belongs to another user and
	 *             the caller cannot view analytics
	 */
	@Authorized({ TAKE_COURSES, VIEW_ANALYTICS })
	Boolean isPassed(CourseEnrollment enrollment);
	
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
