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
import org.openmrs.module.training.model.CourseFeedback;
import org.openmrs.module.training.model.CourseModule;
import org.openmrs.module.training.model.Exercise;
import org.openmrs.module.training.model.Lesson;

/**
 * Database access for courses, course modules and course feedback.
 */
public interface TrainingCourseDao {
	
	Course getCourseByUuid(String uuid);
	
	/**
	 * @param query text to find in a name or description, ignoring case; blank matches every course
	 * @param enrolledUser a user whose courses are found whether or not they are published or retired,
	 *            or null
	 */
	List<Course> searchCourses(String query, boolean includeRetired, boolean publishedOnly, User enrolledUser);
	
	Course saveCourse(Course course);
	
	/**
	 * Locks the rows of the authenticated user and the course until the transaction ends, then writes
	 * the session's pending changes and reloads the course, so that requests that change the course,
	 * its modules or who takes it run one after the other. Call it before any other database access,
	 * for the reasons given at {@link TrainingEnrollmentDao#lockCourseEnrollment(CourseEnrollment)}.
	 */
	void lockCourse(Course course);
	
	/**
	 * Locks like {@link #lockCourse(Course)}, and raises the course's version, which a change to its
	 * names or descriptions alone does not.
	 */
	void lockCourseForSave(Course course);
	
	/**
	 * Locks like {@link #lockCourse(Course)}, and also the course's enrollments that are not completed,
	 * before it writes anything. Changing a module and then the enrollments' progress would otherwise
	 * deadlock with a student's request, which holds its enrollment's lock while it saves progress that
	 * refers to the module.
	 */
	void lockCourseAndOpenEnrollments(Course course);
	
	/**
	 * Locks the module's course and its enrollments that are not completed, as
	 * {@link #lockCourseAndOpenEnrollments(Course)} does, and reads whether the module is required
	 * after the locks and before writing the change to it.
	 * 
	 * @return whether the module is required as the database holds it, or null if it was never saved
	 */
	Boolean lockCourseAndGetSavedRequired(CourseModule courseModule);
	
	/**
	 * Reloads the course without locking it, so that a decision on it sees what other transactions
	 * committed. Call it first, right after the locks, for the reasons given at
	 * {@link TrainingEnrollmentDao#lockCourseEnrollment(CourseEnrollment)}.
	 */
	void refreshCourse(Course course);
	
	/**
	 * Whether the course has modules that are not voided, read with a lock so that it sees what other
	 * transactions committed even when a plain read came first, as explained at
	 * {@link TrainingEnrollmentDao#lockCourseEnrollment(CourseEnrollment)}.
	 */
	boolean hasCourseModules(Course course);
	
	/**
	 * Deletes the course with its names, descriptions and modules, voided ones included.
	 */
	void deleteCourse(Course course);
	
	CourseModule getCourseModuleByUuid(String uuid);
	
	/**
	 * @return the modules that are not voided, ordered by sort weight
	 */
	List<CourseModule> getCourseModulesByCourse(Course course);
	
	CourseModule saveCourseModule(CourseModule courseModule);
	
	/**
	 * @return the modules of any course that show the lesson, voided ones included
	 */
	List<CourseModule> getCourseModulesByLesson(Lesson lesson);
	
	/**
	 * @return the modules of any course that hold the exercise, voided ones included
	 */
	List<CourseModule> getCourseModulesByExercise(Exercise exercise);
	
	void deleteCourseModule(CourseModule courseModule);
	
	CourseFeedback getCourseFeedbackByUuid(String uuid);
	
	CourseFeedback getCourseFeedbackByEnrollment(CourseEnrollment enrollment);
	
	/**
	 * @return the feedback that is not voided and not from a test enrollment, newest first
	 */
	List<CourseFeedback> getCourseFeedbacksByCourse(Course course);
	
	CourseFeedback saveCourseFeedback(CourseFeedback courseFeedback);
}
