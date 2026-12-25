/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.training.api.util;

import java.util.ArrayList;
import java.util.List;

import org.openmrs.module.training.model.Exercise;
import org.openmrs.module.training.model.ExerciseType;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * A question of an exercise with several, with its part of the exercise's content, answers and
 * feedback. A part the exercise lacks is a missing node.
 */
public final class ExerciseQuestion {
	
	private final String id;
	
	private final ExerciseType type;
	
	private final JsonNode content;
	
	private final JsonNode validation;
	
	private final JsonNode feedback;
	
	private ExerciseQuestion(String id, ExerciseType type, JsonNode content, JsonNode validation, JsonNode feedback) {
		this.id = id;
		this.type = type;
		this.content = content;
		this.validation = validation;
		this.feedback = feedback;
	}
	
	/**
	 * @param exercise a {@link ExerciseType#QUESTION_SET} whose content matches its schema
	 * @return the questions in their order
	 */
	public static List<ExerciseQuestion> of(Exercise exercise) {
		JsonNode validation = TrainingJsonUtil.parseOrMissing(exercise.getValidation());
		JsonNode feedback = TrainingJsonUtil.parseOrMissing(exercise.getFeedback());
		List<ExerciseQuestion> questions = new ArrayList<>();
		for (JsonNode question : TrainingJsonUtil.parseOrMissing(exercise.getContent()).path("questions")) {
			String id = question.path("id").asText();
			questions.add(new ExerciseQuestion(id, ExerciseType.valueOf(question.path("type").asText()),
			        question.path("content"), validation.path("questions").path(id), feedback.path("questions").path(id)));
		}
		return questions;
	}
	
	public String getId() {
		return id;
	}
	
	public ExerciseType getType() {
		return type;
	}
	
	public JsonNode getContent() {
		return content;
	}
	
	public JsonNode getValidation() {
		return validation;
	}
	
	public JsonNode getFeedback() {
		return feedback;
	}
}
