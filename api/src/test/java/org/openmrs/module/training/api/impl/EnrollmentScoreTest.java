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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;

import org.junit.jupiter.api.Test;
import org.openmrs.module.training.model.CourseModule;
import org.openmrs.module.training.model.CourseModuleType;
import org.openmrs.module.training.model.Exercise;
import org.openmrs.module.training.model.ExerciseAttempt;

public class EnrollmentScoreTest {
	
	@Test
	public void of_shouldScoreEachExerciseByItsFirstGradedAttempt() {
		Exercise retried = new Exercise();
		Exercise firstTime = new Exercise();
		Exercise unanswered = new Exercise();
		Exercise failed = new Exercise();
		
		EnrollmentScore score = EnrollmentScore.of(
		    Arrays.asList(exerciseModule(retried), exerciseModule(firstTime), exerciseModule(unanswered),
		        exerciseModule(failed)),
		    Arrays.asList(attempt(retried, 2, true), attempt(retried, 1, false), attempt(firstTime, 1, true),
		        attempt(unanswered, 1, null), attempt(failed, 1, false)));
		
		assertEquals(25, score.getPercent());
	}
	
	@Test
	public void of_shouldGiveNoScoreToACourseWithoutExercises() {
		assertNull(EnrollmentScore.of(Collections.emptyList(), Collections.emptyList()).getPercent());
	}
	
	@Test
	public void getPercent_shouldRoundDownSoThatTheScoreShownNeverReachesAPassMarkItMissed() {
		Exercise first = new Exercise();
		Exercise second = new Exercise();
		Exercise third = new Exercise();
		EnrollmentScore twoOfThree = EnrollmentScore.of(
		    Arrays.asList(exerciseModule(first), exerciseModule(second), exerciseModule(third)),
		    Arrays.asList(attempt(first, 1, true), attempt(second, 1, true), attempt(third, 1, false)));
		
		assertEquals(66, twoOfThree.getPercent());
		assertFalse(twoOfThree.passes(67));
		assertTrue(twoOfThree.passes(66));
	}
	
	@Test
	public void passes_shouldPassACourseWithoutExercisesAndBeNullWithoutAPassMark() {
		EnrollmentScore noExercises = EnrollmentScore.of(Collections.emptyList(), Collections.emptyList());
		
		assertTrue(noExercises.passes(80));
		assertNull(noExercises.passes(null));
	}
	
	private static CourseModule exerciseModule(Exercise exercise) {
		CourseModule module = new CourseModule();
		module.setModuleType(CourseModuleType.EXERCISE);
		module.setExercise(exercise);
		module.setRequired(false);
		return module;
	}
	
	private static ExerciseAttempt attempt(Exercise exercise, int attemptNumber, Boolean correct) {
		ExerciseAttempt attempt = new ExerciseAttempt();
		attempt.setExercise(exercise);
		attempt.setAttemptNumber(attemptNumber);
		attempt.setCorrect(correct);
		return attempt;
	}
}
