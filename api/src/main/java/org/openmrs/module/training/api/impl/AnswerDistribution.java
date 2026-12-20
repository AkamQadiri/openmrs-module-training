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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.openmrs.module.training.api.util.TrainingJsonUtil;
import org.openmrs.module.training.model.CourseAnalytics.AnswerCount;
import org.openmrs.module.training.model.Exercise;
import org.openmrs.module.training.model.ExerciseAttempt;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.MissingNode;

/**
 * Counts the answers that students gave to a multiple choice or a true or false exercise, which
 * shows the wrong answers that many students choose.
 */
final class AnswerDistribution {
	
	private AnswerDistribution() {
	}
	
	/**
	 * @param attempts graded attempts, one per student
	 * @return a count for each answer the exercise allows, in the exercise's order, or null for another
	 *         type of exercise
	 */
	static List<AnswerCount> of(Exercise exercise, List<ExerciseAttempt> attempts) {
		List<AnswerCount> counts = new ArrayList<>();
		switch (exercise.getExerciseType()) {
			case MULTIPLE_CHOICE: {
				String correctAnswer = correctAnswer(exercise).asText();
				Map<String, Long> chosen = count(attempts, response -> response.path("selectedOption").asText());
				List<String> userLocales = TrainingJsonUtil.localeKeys();
				for (JsonNode option : parse(exercise.getContent()).path("options")) {
					String id = option.path("id").asText();
					counts.add(new AnswerCount(id, TrainingJsonUtil.getLocalizedText(option.path("text"), userLocales),
					        id.equals(correctAnswer), chosen.getOrDefault(id, 0L)));
				}
				return counts;
			}
			case TRUE_FALSE: {
				boolean correctAnswer = correctAnswer(exercise).asBoolean();
				Map<String, Long> chosen = count(attempts, response -> String.valueOf(response.path("answer").asBoolean()));
				for (boolean answer : new boolean[] { true, false }) {
					String id = String.valueOf(answer);
					counts.add(new AnswerCount(id, null, answer == correctAnswer, chosen.getOrDefault(id, 0L)));
				}
				return counts;
			}
			default:
				return null;
		}
	}
	
	private static JsonNode correctAnswer(Exercise exercise) {
		return parse(exercise.getValidation()).path("correctAnswer");
	}
	
	private static JsonNode parse(String json) {
		JsonNode node = TrainingJsonUtil.parseJsonNode(json);
		return node == null ? MissingNode.getInstance() : node;
	}
	
	private static Map<String, Long> count(List<ExerciseAttempt> attempts, Function<JsonNode, String> answer) {
		return attempts.stream().map(attempt -> answer.apply(parse(attempt.getResponse())))
		        .collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));
	}
}
