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
import java.util.Date;
import java.util.List;

import org.openmrs.Concept;
import org.openmrs.Form;
import org.openmrs.Patient;
import org.openmrs.User;
import org.openmrs.module.training.model.Course;
import org.openmrs.module.training.model.CourseEnrollment;
import org.openmrs.module.training.model.Exercise;
import org.openmrs.module.training.model.ExerciseAttempt;
import org.openmrs.module.training.model.ExerciseType;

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
	 * Records who regraded the exercise and when. It does not count as a change to the exercise, which
	 * would refuse the save of an author who is editing it.
	 */
	void saveRegrade(Exercise exercise, User regradedBy, Date dateRegraded);
	
	/**
	 * @return the exercise's type as the database holds it, without writing the changes made to the
	 *         exercise, or null if it was never saved
	 */
	ExerciseType getSavedExerciseType(Exercise exercise);
	
	/**
	 * @return the exercise's content as the database holds it, without writing the changes made to the
	 *         exercise, or null if it was never saved
	 */
	String getSavedContent(Exercise exercise);
	
	/**
	 * Deletes the exercise with its names.
	 */
	void deleteExercise(Exercise exercise);
	
	/**
	 * @return whether anyone attempted the exercise in any course, counting voided attempts too
	 */
	boolean hasExerciseAttempts(Exercise exercise);
	
	/**
	 * Voids every attempt at the exercise, in the name of the authenticated user.
	 */
	void voidExerciseAttempts(Exercise exercise, String reason);
	
	/**
	 * @return when an attempt at the exercise in the enrollment was last voided, or null if none was
	 */
	Date getDateLastVoided(CourseEnrollment enrollment, Exercise exercise);
	
	ExerciseAttempt getExerciseAttemptByUuid(String uuid);
	
	/**
	 * @param exercise the exercise, or null for all exercises
	 * @return the enrollment's attempts that are not voided, newest first
	 */
	List<ExerciseAttempt> getExerciseAttempts(CourseEnrollment enrollment, Exercise exercise);
	
	/**
	 * @return the graded attempts at the exercise that are not voided, by the enrollments that are not
	 *         voided, test enrollments included, in any course, ordered by enrollment and attempt
	 *         number
	 */
	List<ExerciseAttempt> getGradedAttempts(Exercise exercise);
	
	/**
	 * @return the graded attempts that are not voided, by the enrollments in the course that are not
	 *         voided or tests
	 */
	List<AttemptRecord> getGradedAttemptRecordsInCourse(Course course);
	
	/**
	 * Finds the concepts and forms that students created after enrolling, through the latest graded
	 * attempt that names each, voided ones and those of test enrollments included, since what the
	 * student created stays.
	 * 
	 * @param uuid the uuid of the concept or form, or null for all of them
	 * @param query words that are each in a name of the concept or form, the student, the exercise or
	 *            the course, ignoring case, or null for all
	 * @param startIndex the first attempt to return, or null for the first
	 * @param limit the most attempts to return, or null for all of them
	 * @return the attempts, the newest first
	 */
	List<ExerciseAttempt> getStudentMetadataAttempts(String uuid, String query, Integer startIndex, Integer limit);
	
	/**
	 * @return the number of attempts that {@link #getStudentMetadataAttempts} finds for all uuids
	 */
	long getCountOfStudentMetadataAttempts(String query);
	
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
	 * Locks the exercise's row until the transaction ends and reloads the exercise, discarding changes
	 * to it that were not written yet. Lock the users and enrollments the transaction needs first.
	 */
	void lockExercise(Exercise exercise);
	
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
	
	/**
	 * @return the patients that are not voided and that the user registered since the date, the newest
	 *         first
	 */
	List<Patient> getPatientsByCreator(User creator, Date since);
}
