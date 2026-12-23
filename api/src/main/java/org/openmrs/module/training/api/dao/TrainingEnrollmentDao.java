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

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import org.openmrs.Role;
import org.openmrs.User;
import org.openmrs.module.training.api.AssignedEnrollmentCriteria;
import org.openmrs.module.training.model.Course;
import org.openmrs.module.training.model.CourseCompletion;
import org.openmrs.module.training.model.CourseEnrollment;
import org.openmrs.module.training.model.CourseModule;
import org.openmrs.module.training.model.EnrollmentStatus;
import org.openmrs.module.training.model.ModuleProgress;

/**
 * Database access for enrollments and module progress.
 */
public interface TrainingEnrollmentDao {
	
	CourseEnrollment getCourseEnrollmentByUuid(String uuid);
	
	/**
	 * @param user the enrolled user, or null for all users but test enrollments
	 * @param course the course, or null for all courses
	 * @return the enrollments that are not voided, newest first
	 */
	List<CourseEnrollment> getCourseEnrollments(User user, Course course);
	
	/**
	 * @param user the enrolled user, or null for all users but test enrollments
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
	
	/**
	 * @see org.openmrs.module.training.api.TrainingEnrollmentService#getAssignedEnrollments(AssignedEnrollmentCriteria,
	 *      EnrollmentStatus, Integer, Integer)
	 */
	List<CourseEnrollment> getAssignedEnrollments(AssignedEnrollmentCriteria criteria, EnrollmentStatus status,
	        Integer startIndex, Integer limit);
	
	long getCountOfAssignedEnrollments(AssignedEnrollmentCriteria criteria, EnrollmentStatus status);
	
	/**
	 * @see org.openmrs.module.training.api.TrainingEnrollmentService#getCountsOfAssignedEnrollmentsByStatus(AssignedEnrollmentCriteria)
	 */
	Map<EnrollmentStatus, Long> getCountsOfAssignedEnrollmentsByStatus(AssignedEnrollmentCriteria criteria);
	
	CourseEnrollment saveCourseEnrollment(CourseEnrollment enrollment);
	
	/**
	 * @param excluded the names of the roles to leave out
	 * @return the other roles, by name
	 */
	List<Role> getRoles(Collection<String> excluded);
	
	/**
	 * @return the role with the name, or null if there is none
	 */
	Role getRole(String name);
	
	/**
	 * Sets the progress of the course's enrollments that are not completed or voided to the share of
	 * the counted modules they completed. Lock the course first, so that its modules don't change
	 * meanwhile.
	 * 
	 * @param countedModules the modules that completing the course needs
	 */
	void updateProgressInCourse(Course course, List<CourseModule> countedModules);
	
	/**
	 * @return the course's enrollments that are not completed or voided, with all the counted modules
	 *         completed, read again from the database
	 */
	List<CourseEnrollment> getCourseEnrollmentsToComplete(Course course);
	
	/**
	 * @return whether anyone enrolled in the course, counting voided enrollments too but not test
	 *         enrollments
	 */
	boolean hasCourseEnrollments(Course course);
	
	/**
	 * Deletes the test enrollments in the course, with their progress, attempts, feedback and
	 * completion records. Lock the course first, so that no test enrollment is added meanwhile.
	 */
	void deleteTestEnrollments(Course course);
	
	/**
	 * Locks the rows of the enrollment's user, the authenticated user and the enrollment until the
	 * transaction ends, then writes the session's pending changes and reloads the enrollment, so that
	 * requests that change the same enrollment run one after the other. Locks are always taken in the
	 * order users, courses, enrollments. Call it before any other database access, including reads
	 * since the last commit, which OpenMRS makes in a transaction too: on MySQL a transaction reads
	 * from the snapshot taken at its first read, which would not show what the request it waited for
	 * committed.
	 */
	void lockCourseEnrollment(CourseEnrollment enrollment);
	
	/**
	 * Locks the enrollments as {@link #lockCourseEnrollment(CourseEnrollment)} does, with their users
	 * locked first.
	 */
	void lockCourseEnrollments(List<CourseEnrollment> enrollments);
	
	/**
	 * @param users at most a few hundred, which the query lists
	 * @return the users' enrollments in the course that are not voided, test enrollments included
	 */
	List<CourseEnrollment> getCourseEnrollments(Course course, Collection<User> users);
	
	/**
	 * Locks the users' rows and the authenticated user's until the transaction ends, so that requests
	 * that enroll the same users run one after the other. Without users it locks the authenticated
	 * user's row alone, before inserts that will be followed by a course lock: each insert reads that
	 * row as its creator, and taking the lock only afterwards could deadlock. Call it before any other
	 * database access in the transaction, for the reasons given at
	 * {@link #lockCourseEnrollment(CourseEnrollment)}.
	 */
	void lockUsers(User... users);
	
	ModuleProgress getModuleProgressByUuid(String uuid);
	
	/**
	 * @return the progress that is not voided, or null if the module was not started
	 */
	ModuleProgress getModuleProgress(CourseEnrollment enrollment, CourseModule courseModule);
	
	List<ModuleProgress> getModuleProgressByEnrollment(CourseEnrollment enrollment);
	
	/**
	 * @return the progress in the module that is not voided, of the enrollments that are not voided or
	 *         completed
	 */
	List<ModuleProgress> getOpenModuleProgressByModule(CourseModule courseModule);
	
	/**
	 * @return the progress that is not voided, of the enrollments in the course that are not voided or
	 *         tests
	 */
	List<ProgressRecord> getProgressRecordsInCourse(Course course);
	
	/**
	 * @param today the day after which a course due that day is overdue
	 * @return the counts of the course's enrollments that are not voided or tests
	 */
	EnrollmentTotals getEnrollmentTotals(Course course, LocalDate today);
	
	ModuleProgress saveModuleProgress(ModuleProgress moduleProgress);
	
	/**
	 * Deletes progress that a reset undoes. A module has one progress row per enrollment, voided or
	 * not, so a voided row would keep the student from starting the module again.
	 */
	void deleteModuleProgress(ModuleProgress moduleProgress);
	
	/**
	 * @return whether any enrollment has progress in the module, voided progress included, or last
	 *         accessed it
	 */
	boolean isCourseModuleStarted(CourseModule courseModule);
	
	CourseCompletion saveCourseCompletion(CourseCompletion completion);
	
	CourseCompletion getCourseCompletionByUuid(String uuid);
	
	/**
	 * @param verificationCode the code in uppercase
	 * @return the completion record with the code that is not voided, or null if there is none
	 */
	CourseCompletion getCourseCompletionByVerificationCode(String verificationCode);
	
	/**
	 * @return the user's completion records that are not voided, newest first
	 */
	List<CourseCompletion> getCourseCompletions(User user);
	
	/**
	 * @return the enrollment's newest completion record that is not voided, or null if it has none
	 */
	CourseCompletion getLatestCourseCompletion(CourseEnrollment enrollment);
}
