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
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

import org.openmrs.module.training.api.util.TrainingJsonUtil;
import org.openmrs.module.training.model.CourseAnalytics.AnswerCount;
import org.openmrs.module.training.model.ExerciseType;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * Counts the answers that students gave to a multiple choice or a true or false question, which
 * shows the wrong answers that many students choose.
 */
final class AnswerDistribution {
	
	private AnswerDistribution() {
	}
	
	/**
	 * @param responses the graded responses to the question, one per student
	 * @return the number of students who chose each answer the question allows, in the question's
	 *         order, or null for another type of question
	 */
	static List<AnswerCount> of(ExerciseType type, JsonNode content, JsonNode validation, List<JsonNode> responses) {
		List<AnswerCount> counts = new ArrayList<>();
		switch (type) {
			case MULTIPLE_CHOICE: {
				Set<String> correctAnswers = texts(validation.path("correctAnswers")).collect(Collectors.toSet());
				Map<String, Long> chosen = count(
				    responses.stream().flatMap(response -> texts(response.path("selectedOptions"))));
				List<String> userLocales = TrainingJsonUtil.localeKeys();
				for (JsonNode option : content.path("options")) {
					String id = option.path("id").asText();
					counts.add(new AnswerCount(id, TrainingJsonUtil.getLocalizedText(option.path("text"), userLocales),
					        correctAnswers.contains(id), chosen.getOrDefault(id, 0L)));
				}
				return counts;
			}
			case TRUE_FALSE: {
				String correctAnswer = validation.path("correctAnswer").asText();
				Map<String, Long> chosen = count(responses.stream().map(response -> response.path("answer").asText()));
				for (String answer : Arrays.asList("true", "false")) {
					counts.add(new AnswerCount(answer, null, answer.equals(correctAnswer), chosen.getOrDefault(answer, 0L)));
				}
				return counts;
			}
			default:
				return null;
		}
	}
	
	private static Stream<String> texts(JsonNode array) {
		return StreamSupport.stream(array.spliterator(), false).map(JsonNode::asText);
	}
	
	private static Map<String, Long> count(Stream<String> answers) {
		return answers.collect(Collectors.groupingBy(Function.identity(), Collectors.counting()));
	}
}
