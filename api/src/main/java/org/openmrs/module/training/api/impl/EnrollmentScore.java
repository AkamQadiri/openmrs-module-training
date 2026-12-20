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

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BinaryOperator;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.openmrs.module.training.model.CourseModule;
import org.openmrs.module.training.model.CourseModuleType;
import org.openmrs.module.training.model.Exercise;
import org.openmrs.module.training.model.ExerciseAttempt;

/**
 * Works out how far a student is through a course and how well they did.
 */
final class EnrollmentScore {
	
	private EnrollmentScore() {
	}
	
	/**
	 * @return the modules the course needs: the required ones, or all of them in a course without
	 *         required modules
	 */
	static List<CourseModule> countedModules(List<CourseModule> modules) {
		List<CourseModule> requiredModules = modules.stream().filter(CourseModule::getRequired).collect(Collectors.toList());
		return requiredModules.isEmpty() ? modules : requiredModules;
	}
	
	/**
	 * @param modules the course's modules
	 * @param attempts the student's attempts in the course
	 * @return the share in percent of the exercises among the counted modules whose first graded
	 *         attempt was correct, or null if there are none; retries are for learning and don't raise
	 *         the score
	 */
	static Integer of(List<CourseModule> modules, Collection<ExerciseAttempt> attempts) {
		List<Exercise> exercises = countedModules(modules).stream()
		        .filter(module -> module.getModuleType() == CourseModuleType.EXERCISE).map(CourseModule::getExercise)
		        .collect(Collectors.toList());
		if (exercises.isEmpty()) {
			return null;
		}
		Map<Exercise, ExerciseAttempt> firstGradedAttempts = attempts.stream()
		        .filter(attempt -> attempt.getCorrect() != null).collect(Collectors.toMap(ExerciseAttempt::getExercise,
		            Function.identity(), BinaryOperator.minBy(Comparator.comparing(ExerciseAttempt::getAttemptNumber))));
		Set<Exercise> answeredCorrectly = firstGradedAttempts.values().stream().filter(ExerciseAttempt::getCorrect)
		        .map(ExerciseAttempt::getExercise).collect(Collectors.toSet());
		long correct = exercises.stream().filter(answeredCorrectly::contains).count();
		return (int) Math.round(correct * 100.0 / exercises.size());
	}
	
	/**
	 * @param score the student's score in a completed course, or null if it needs no exercises
	 * @return whether the score reaches the pass mark; a course without exercises has nothing to fail
	 */
	static boolean passed(Integer score, int passMark) {
		return score == null || score >= passMark;
	}
}
