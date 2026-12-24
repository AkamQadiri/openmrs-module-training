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
	
	private final int correct;
	
	private final int total;
	
	EnrollmentScore(int correct, int total) {
		this.correct = correct;
		this.total = total;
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
	 * @return the exercise modules among the modules the course needs, which the score counts
	 */
	static List<CourseModule> countedExerciseModules(List<CourseModule> modules) {
		return countedModules(modules).stream().filter(module -> module.getModuleType() == CourseModuleType.EXERCISE)
		        .collect(Collectors.toList());
	}
	
	/**
	 * Counts the exercises among the counted modules whose first graded attempt was correct; retries
	 * are for learning and don't raise the score.
	 * 
	 * @param modules the course's modules
	 * @param attempts the student's attempts in the course
	 */
	static EnrollmentScore of(List<CourseModule> modules, Collection<ExerciseAttempt> attempts) {
		List<Exercise> exercises = countedExerciseModules(modules).stream().map(CourseModule::getExercise)
		        .collect(Collectors.toList());
		Map<Exercise, ExerciseAttempt> firstGradedAttempts = attempts.stream()
		        .filter(attempt -> attempt.getCorrect() != null).collect(Collectors.toMap(ExerciseAttempt::getExercise,
		            Function.identity(), BinaryOperator.minBy(Comparator.comparing(ExerciseAttempt::getAttemptNumber))));
		Set<Exercise> answeredCorrectly = firstGradedAttempts.values().stream().filter(ExerciseAttempt::getCorrect)
		        .map(ExerciseAttempt::getExercise).collect(Collectors.toSet());
		return new EnrollmentScore((int) exercises.stream().filter(answeredCorrectly::contains).count(), exercises.size());
	}
	
	int getCorrect() {
		return correct;
	}
	
	int getTotal() {
		return total;
	}
	
	/**
	 * Rounds down, so that a score shown never reaches a pass mark the student missed: 2 of 3 is 66.
	 * 
	 * @return the share in percent of the counted exercises answered correctly, or null if there are
	 *         none
	 */
	Integer getPercent() {
		return total == 0 ? null : (int) (correct * 100L / total);
	}
	
	/**
	 * Compares the share before it is rounded, so that 2 of 3 (66.7%) does not reach a pass mark of 67.
	 * A course without exercises is passed by completing it.
	 * 
	 * @return whether the share reached the pass mark, or null without a pass mark
	 */
	Boolean passes(Integer passMark) {
		if (passMark == null) {
			return null;
		}
		return correct * 100L >= (long) passMark * total;
	}
}
