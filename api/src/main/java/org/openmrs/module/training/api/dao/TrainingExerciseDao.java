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

import java.util.Collection;
import java.util.List;

import org.openmrs.Concept;
import org.openmrs.Form;
import org.openmrs.User;
import org.openmrs.module.training.model.Course;
import org.openmrs.module.training.model.CourseEnrollment;
import org.openmrs.module.training.model.Exercise;
import org.openmrs.module.training.model.ExerciseAttempt;

/**
 * Database access for exercises and exercise attempts.
 */
public interface TrainingExerciseDao {
	
	Exercise getExerciseByUuid(String uuid);
	
	List<Exercise> searchExercises(String query, boolean includeRetired);
	
	/**
	 * @return whether a student has a graded attempt at the exercise that is not voided, in an
	 *         enrollment that is neither a test nor voided
	 */
	boolean isExerciseAnswered(Exercise exercise);
	
	Exercise saveExercise(Exercise exercise);
	
	/**
	 * Deletes the exercise with its names.
	 */
	void deleteExercise(Exercise exercise);
	
	/**
	 * @return whether anyone attempted the exercise in any course, counting voided attempts too
	 */
	boolean hasExerciseAttempts(Exercise exercise);
	
	ExerciseAttempt getExerciseAttemptByUuid(String uuid);
	
	/**
	 * @param exercise the exercise, or null for all exercises
	 * @return the enrollment's attempts that are not voided, newest first
	 */
	List<ExerciseAttempt> getExerciseAttempts(CourseEnrollment enrollment, Exercise exercise);
	
	/**
	 * @return the attempts that are not voided, by the enrollments in the course that are not voided or
	 *         tests
	 */
	List<ExerciseAttempt> getExerciseAttemptsInCourse(Course course);
	
	/**
	 * @param namedUuid a uuid that the attempts' responses contain, or null for all of them
	 * @return the graded attempts at concept and form creation exercises, voided ones and those of test
	 *         enrollments included, since what the student created stays, newest first
	 */
	List<ExerciseAttempt> getGradedCreationAttempts(String namedUuid);
	
	/**
	 * @return the concepts with the given uuids, retired ones included
	 */
	List<Concept> getConceptsByUuids(Collection<String> uuids);
	
	/**
	 * @return the forms with the given uuids, retired ones included
	 */
	List<Form> getFormsByUuids(Collection<String> uuids);
	
	/**
	 * Reloads the attempt from the database, discarding changes to it that were not written yet.
	 */
	void refreshExerciseAttempt(ExerciseAttempt attempt);
	
	/**
	 * @return the highest attempt number among the enrollment's attempts at the exercise, voided ones
	 *         included, or 0 if there are none
	 */
	int getHighestAttemptNumber(CourseEnrollment enrollment, Exercise exercise);
	
	ExerciseAttempt saveExerciseAttempt(ExerciseAttempt attempt);
	
	/**
	 * @return the concepts that are not retired, that the user created and that have the fully
	 *         specified name
	 */
	List<Concept> getConceptsByCreatorAndFullySpecifiedName(User creator, String name);
	
	/**
	 * @return the forms that are not retired, that the user created and that have the name
	 */
	List<Form> getFormsByCreatorAndName(User creator, String name);
}
