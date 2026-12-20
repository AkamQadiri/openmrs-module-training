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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.openmrs.module.training.api.dao.TrainingCourseDaoTest.DATASET;
import static org.openmrs.module.training.api.dao.TrainingCourseDaoTest.ids;

import java.util.Date;
import java.util.Locale;

import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.model.CourseEnrollment;
import org.openmrs.module.training.model.Exercise;
import org.openmrs.module.training.model.ExerciseAttempt;
import org.openmrs.module.training.model.ExerciseAttemptStatus;
import org.openmrs.module.training.model.ExerciseName;
import org.openmrs.test.jupiter.BaseModuleContextSensitiveTest;
import org.springframework.beans.factory.annotation.Autowired;

public class TrainingExerciseDaoTest extends BaseModuleContextSensitiveTest {
	
	@Autowired
	private TrainingExerciseDao dao;
	
	@Autowired
	private TrainingEnrollmentDao enrollmentDao;
	
	@BeforeEach
	public void setUp() {
		executeDataSet(DATASET);
	}
	
	@Test
	public void getExerciseByUuid_shouldReturnTheMatchingExercise() {
		assertEquals(2, dao.getExerciseByUuid("e0000000-0000-0000-0000-000000000002").getId());
	}
	
	@Test
	public void searchExercises_shouldExcludeRetiredExercises() {
		assertEquals(ids(1), ids(dao.searchExercises(null, false)));
	}
	
	@Test
	public void searchExercises_shouldIncludeRetiredExercisesOrderedByDateCreated() {
		assertEquals(ids(2, 1), ids(dao.searchExercises(null, true)));
	}
	
	@Test
	public void getExerciseAttemptByUuid_shouldReturnTheMatchingAttempt() {
		assertEquals(3, dao.getExerciseAttemptByUuid("a0000000-0000-0000-0000-000000000003").getId());
	}
	
	@Test
	public void getExerciseAttempts_shouldReturnTheEnrollmentsUnvoidedAttemptsLatestFirst() {
		Exercise exercise = dao.getExerciseByUuid("e0000000-0000-0000-0000-000000000001");
		CourseEnrollment enrollment = enrollmentDao.getCourseEnrollmentByUuid("n0000000-0000-0000-0000-000000000001");
		assertEquals(ids(2, 1), ids(dao.getExerciseAttempts(enrollment, exercise)));
	}
	
	@Test
	public void saveExerciseAttempt_shouldRejectASecondAttemptWithTheSameNumber() {
		ExerciseAttempt attempt = new ExerciseAttempt();
		attempt.setEnrollment(enrollmentDao.getCourseEnrollmentByUuid("n0000000-0000-0000-0000-000000000001"));
		attempt.setExercise(dao.getExerciseByUuid("e0000000-0000-0000-0000-000000000001"));
		attempt.setAttemptNumber(2);
		attempt.setStatus(ExerciseAttemptStatus.IN_PROGRESS);
		attempt.setDateStarted(new Date());
		attempt.setCreator(attempt.getEnrollment().getUser());
		attempt.setDateCreated(new Date());
		
		assertThrows(ConstraintViolationException.class, () -> {
			dao.saveExerciseAttempt(attempt);
			Context.flushSession();
		});
	}
	
	@Test
	public void refreshExerciseAttempt_shouldReadWhatAnotherTransactionChanged() {
		ExerciseAttempt attempt = dao.getExerciseAttemptByUuid("a0000000-0000-0000-0000-000000000002");
		Context.getAdministrationService().executeSQL(
		    "update training_exercise_attempt set status = 'COMPLETED' where exercise_attempt_id = 2", false);
		
		dao.refreshExerciseAttempt(attempt);
		
		assertEquals(ExerciseAttemptStatus.COMPLETED, attempt.getStatus());
	}
	
	@Test
	public void getHighestAttemptNumber_shouldCountVoidedAttempts() {
		CourseEnrollment enrollment = enrollmentDao.getCourseEnrollmentByUuid("n0000000-0000-0000-0000-000000000001");
		assertEquals(3,
		    dao.getHighestAttemptNumber(enrollment, dao.getExerciseByUuid("e0000000-0000-0000-0000-000000000001")));
		assertEquals(0,
		    dao.getHighestAttemptNumber(enrollment, dao.getExerciseByUuid("e0000000-0000-0000-0000-000000000002")));
	}
	
	@Test
	public void searchExercises_shouldMatchNamesInAnyLanguageIgnoringCaseAndWildcards() {
		Exercise exercise = dao.getExerciseByUuid("e0000000-0000-0000-0000-000000000001");
		ExerciseName name = new ExerciseName();
		name.setExercise(exercise);
		name.setName("Enregistrer les patients");
		name.setLocale(Locale.FRENCH);
		exercise.getNames().add(name);
		dao.saveExercise(exercise);
		
		assertEquals(ids(1), ids(dao.searchExercises(" PATIENTS ", false)));
		assertEquals(ids(), ids(dao.searchExercises("%", true)));
	}
	
	@Test
	public void isExerciseAnswered_shouldCountOnlyGradedAttemptsInEnrollmentsThatAreNeitherTestsNorVoided() {
		Exercise exercise = dao.getExerciseByUuid("e0000000-0000-0000-0000-000000000001");
		assertFalse(dao.isExerciseAnswered(exercise));
		
		ExerciseAttempt attempt = dao.getExerciseAttemptByUuid("a0000000-0000-0000-0000-000000000001");
		attempt.setCorrect(false);
		assertTrue(dao.isExerciseAnswered(exercise));
		
		attempt.getEnrollment().setVoided(true);
		assertFalse(dao.isExerciseAnswered(exercise));
		
		attempt.getEnrollment().setVoided(false);
		attempt.getEnrollment().setTest(true);
		assertFalse(dao.isExerciseAnswered(exercise));
	}
}
