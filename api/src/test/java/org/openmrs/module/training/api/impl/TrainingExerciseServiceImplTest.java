/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.training.api.impl;

import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;

import java.util.Locale;
import java.util.function.Consumer;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.openmrs.module.training.api.dao.TrainingCourseDao;
import org.openmrs.module.training.api.dao.TrainingEnrollmentDao;
import org.openmrs.module.training.api.dao.TrainingExerciseDao;
import org.openmrs.module.training.model.Exercise;
import org.openmrs.module.training.model.ExerciseName;
import org.openmrs.module.training.model.ExerciseType;
import org.openmrs.test.jupiter.BaseModuleContextSensitiveTest;

/**
 * Checks the lock order of writes to an exercise, which a regrade takes as users, then the
 * exercise.
 */
public class TrainingExerciseServiceImplTest extends BaseModuleContextSensitiveTest {
	
	private TrainingExerciseServiceImpl service;
	
	private TrainingExerciseDao dao;
	
	private TrainingEnrollmentDao enrollmentDao;
	
	private Exercise exercise;
	
	@BeforeEach
	public void setUp() {
		exercise = new Exercise();
		exercise.setExerciseType(ExerciseType.TRUE_FALSE);
		exercise.setContent("{\"statement\":{\"en\":\"OpenMRS is open source.\"}}");
		exercise.setValidation("{\"correctAnswer\":true}");
		ExerciseName name = new ExerciseName();
		name.setExercise(exercise);
		name.setLocale(Locale.ENGLISH);
		name.setName("Open source");
		exercise.getNames().add(name);
		dao = mock(TrainingExerciseDao.class);
		enrollmentDao = mock(TrainingEnrollmentDao.class);
		service = new TrainingExerciseServiceImpl();
		service.setDao(dao);
		service.setCourseDao(mock(TrainingCourseDao.class));
		service.setEnrollmentDao(enrollmentDao);
	}
	
	@Test
	public void saveExercise_shouldLockTheUsersBeforeTheExercise() {
		assertLocksUsersBeforeExercise(e -> service.saveExercise(e));
	}
	
	@Test
	public void retireExercise_shouldLockTheUsersBeforeTheExercise() {
		exercise.setRetired(true);
		exercise.setRetireReason("Outdated");
		assertLocksUsersBeforeExercise(e -> service.retireExercise(e, "Outdated"));
	}
	
	@Test
	public void unretireExercise_shouldLockTheUsersBeforeTheExercise() {
		assertLocksUsersBeforeExercise(e -> service.unretireExercise(e));
	}
	
	@Test
	public void regradeExercise_shouldLockTheUsersBeforeTheExerciseWhenNoOneAnsweredIt() {
		assertLocksUsersBeforeExercise(e -> service.regradeExercise(e));
	}
	
	@Test
	public void regradeExercise_shouldLockAndReloadTheExerciseBeforeGradingAndSavingIt() {
		service.regradeExercise(exercise);
		
		InOrder order = inOrder(enrollmentDao, dao);
		order.verify(enrollmentDao).lockUsers();
		order.verify(dao).lockExercise(exercise);
		order.verify(dao).saveExercise(exercise);
	}
	
	private void assertLocksUsersBeforeExercise(Consumer<Exercise> write) {
		write.accept(exercise);
		
		InOrder order = inOrder(enrollmentDao, dao);
		order.verify(enrollmentDao).lockUsers();
		order.verify(dao).saveExercise(exercise);
	}
}
