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
import static org.openmrs.module.training.api.util.TrainingPrivilegeConstants.TAKE_COURSES;
import static org.openmrs.module.training.api.util.TrainingPrivilegeConstants.VIEW_ANALYTICS;

import java.util.List;

import org.openmrs.annotation.Authorized;
import org.openmrs.api.OpenmrsService;
import org.openmrs.module.training.model.CourseEnrollment;
import org.openmrs.module.training.model.Exercise;
import org.openmrs.module.training.model.ExerciseAttempt;
import org.openmrs.module.training.model.ExerciseRegradeResult;
import org.openmrs.module.training.model.StudentMetadata;

/**
 * Manages exercises and the attempts students make at them.
 */
public interface TrainingExerciseService extends OpenmrsService {
	
	/**
	 * @return the exercise with the given uuid, or null if there is none
	 */
	@Authorized(GET_COURSES)
	Exercise getExerciseByUuid(String uuid);
	
	/**
	 * @param query text in a name, in any language, ignoring case; blank for all exercises
	 * @return the matching exercises, oldest first
	 */
	@Authorized(MANAGE_COURSES)
	List<Exercise> searchExercises(String query, boolean includeRetired);
	
	/**
	 * Tells course managers whether students have answered the exercise, since changing its answer
	 * doesn't regrade their attempts until {@link #regradeExercise(Exercise)} is called.
	 * 
	 * @return whether a student has a graded attempt at the exercise, in an enrollment that is neither
	 *         a test nor voided
	 */
	@Authorized(MANAGE_COURSES)
	boolean isExerciseAnswered(Exercise exercise);
	
	/**
	 * Saves the exercise. The items of an ordering exercise are stored out of their correct order, so
	 * that the content the students receive doesn't give the answer away.
	 * 
	 * @throws org.openmrs.api.ValidationException if the exercise is invalid, such as content that does
	 *             not match the exercise type's schema
	 * @throws TrainingRuleException if the type of an exercise that students answered changes, or
	 *             questions are added to it or removed, which their answers no longer fit
	 */
	@Authorized(MANAGE_COURSES)
	Exercise saveExercise(Exercise exercise);
	
	/**
	 * Grades the students' answers to the exercise again, after a fix to its correct answer or
	 * requirements. In every enrollment that is not voided, in any course, the first graded attempt,
	 * which the score counts, is graded again by the current answer. A completed course's result is
	 * worked out again with the pass mark it was completed with, in its current completion record too;
	 * the date it was completed stays. The progress through the course does not change. A concept or
	 * form creation or clinic task attempt is graded again against the concept, form or patient it was
	 * graded against, as it is now and in the student's default language; one without it, or one whose
	 * student started another attempt since, is left as it was and not counted; grading it needs the
	 * privileges to get what is graded, which the Training: Instructor role has through the student
	 * role. The exercise records who regraded it and when.
	 * 
	 * @return the numbers of attempts graded again and of those whose grade changed
	 */
	@Authorized(MANAGE_COURSES)
	ExerciseRegradeResult regradeExercise(Exercise exercise);
	
	/**
	 * Retires the exercise with the reason.
	 * 
	 * @throws org.openmrs.api.ValidationException if the reason is longer than its column
	 */
	@Authorized(MANAGE_COURSES)
	Exercise retireExercise(Exercise exercise, String reason);
	
	/**
	 * Unretires the exercise.
	 */
	@Authorized(MANAGE_COURSES)
	Exercise unretireExercise(Exercise exercise);
	
	/**
	 * Deletes the exercise from the database, with its names and the voided course modules that held
	 * it. An exercise that a course module holds, or that a student opened or attempted in any course,
	 * cannot be purged; retire it instead.
	 * 
	 * @throws TrainingRuleException if a course module that is not voided holds the exercise, a student
	 *             opened a module that holds it, or it has attempts, voided ones included
	 */
	@Authorized(PURGE_COURSES)
	void purgeExercise(Exercise exercise);
	
	/**
	 * @return the attempt with the given uuid, or null if there is none
	 * @throws org.openmrs.api.APIAuthenticationException if the enrollment belongs to another user and
	 *             the caller cannot view analytics
	 */
	@Authorized({ TAKE_COURSES, VIEW_ANALYTICS })
	ExerciseAttempt getExerciseAttemptByUuid(String uuid);
	
	/**
	 * @return the enrollment's attempts at all exercises that are not voided, newest first
	 * @throws org.openmrs.api.APIAuthenticationException if the enrollment belongs to another user and
	 *             the caller cannot view analytics
	 */
	@Authorized({ TAKE_COURSES, VIEW_ANALYTICS })
	List<ExerciseAttempt> getExerciseAttempts(CourseEnrollment enrollment);
	
	/**
	 * Starts an attempt at an exercise in the enrollment's course. An attempt that is still in progress
	 * is returned instead of a new one, with its start time reset if it began over an hour ago.
	 * 
	 * @throws TrainingRuleException if the exercise is not in the course, a required module before it
	 *             is not completed, or the exercise does not allow retries and was already attempted
	 * @throws org.openmrs.api.APIAuthenticationException if the enrollment belongs to another user
	 */
	@Authorized(TAKE_COURSES)
	ExerciseAttempt startExerciseAttempt(CourseEnrollment enrollment, Exercise exercise);
	
	/**
	 * Keeps an unfinished answer in the attempt, so that the student can continue it later or on
	 * another device. It need not match the exercise type's schema.
	 * 
	 * @param response the answer so far as JSON
	 * @throws TrainingRuleException if the response is blank or larger than 64 KB, or the attempt is
	 *             not in progress
	 * @throws org.openmrs.api.APIAuthenticationException if the enrollment belongs to another user
	 */
	@Authorized(TAKE_COURSES)
	ExerciseAttempt saveDraftResponse(ExerciseAttempt attempt, String response);
	
	/**
	 * Evaluates the response, completes the attempt and, when the exercise is then done, completes its
	 * module: an optional exercise is done once answered, a required one once an answer was correct or
	 * the exercise allows no retries.
	 * 
	 * @param response the student's answer as JSON
	 * @throws TrainingRuleException if the response is blank or larger than 64 KB, or the attempt is
	 *             not in progress
	 * @throws org.openmrs.api.ValidationException if the response does not match the exercise type's
	 *             schema
	 * @throws org.openmrs.api.APIAuthenticationException if the enrollment belongs to another user
	 */
	@Authorized(TAKE_COURSES)
	ExerciseAttempt submitExerciseAttempt(ExerciseAttempt attempt, String response);
	
	/**
	 * Grades a manager's answer in the preview of a course, without keeping it. A practical task is
	 * graded against what the manager created, a patient registered in the last day.
	 * 
	 * @return the graded attempt, which is not saved
	 * @throws TrainingRuleException if the response is blank or larger than 64 KB, or a practical task
	 *             finds nothing to grade
	 * @throws org.openmrs.api.ValidationException if the response does not match the exercise type's
	 *             schema
	 */
	@Authorized(MANAGE_COURSES)
	ExerciseAttempt checkResponse(Exercise exercise, String response);
	
	/**
	 * Gives the correct answer once the attempt is graded and the student cannot answer the exercise
	 * again: the attempt was correct, or the exercise allows no retries, the student has no other
	 * attempt at it open and no other course holds it. The answer has the shape of a response to the
	 * exercise, such as {@code {"selectedOptions": ["b"]}}.
	 * 
	 * @return the answer as JSON, or null while the student can still try again and for practical tasks
	 * @throws org.openmrs.api.APIAuthenticationException if the enrollment belongs to another user and
	 *             the caller cannot view analytics
	 */
	@Authorized({ TAKE_COURSES, VIEW_ANALYTICS })
	String getCorrectAnswer(ExerciseAttempt attempt);
	
	/**
	 * Lists the concepts and forms that students created in concept and form creation exercises, as
	 * their graded attempts name them, so that course managers can retire them. Only those the student
	 * created after enrolling are listed, and those that were purged since are left out.
	 * 
	 * @param query words that are each in a name of the concept or form, the student, the exercise or
	 *            the course, ignoring case, or null for all
	 * @param startIndex the first one to return, or null for the first
	 * @param limit the most to return, or null for all of them
	 * @return the concepts and forms, the newest first
	 */
	@Authorized(MANAGE_COURSES)
	List<StudentMetadata> getStudentMetadata(String query, Integer startIndex, Integer limit);
	
	/**
	 * @return the number of concepts and forms that {@link #getStudentMetadata} finds
	 */
	@Authorized(MANAGE_COURSES)
	long getCountOfStudentMetadata(String query);
	
	/**
	 * Retires a concept or form that a student created in an exercise, which course managers can do
	 * without the privileges to manage concepts and forms: the daemon user retires it, and records the
	 * caller as who retired it. Core records the daemon user as who last changed it. Call it outside a
	 * transaction, as it waits for the daemon.
	 * 
	 * @param reason why it is retired, or null for a default reason
	 * @return false if {@link #getStudentMetadata} does not find it, and true if it is retired, also if
	 *         it already was
	 * @throws TrainingRuleException if the reason is longer than 255 characters
	 */
	@Authorized(MANAGE_COURSES)
	boolean retireStudentMetadata(String uuid, String reason);
}
