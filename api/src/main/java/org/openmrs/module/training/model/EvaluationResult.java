/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.training.model;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.openmrs.api.context.Context;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * The grade of an exercise response, with the messages that explain why it was wrong. A new result
 * is correct until it is marked wrong. An attempt keeps it as JSON, and the messages are put
 * together in the language of whoever reads them.
 */
public class EvaluationResult {
	
	private boolean correct = true;
	
	private final List<EvaluationError> errors = new ArrayList<>();
	
	private final Map<String, EvaluationResult> questions = new LinkedHashMap<>();
	
	public boolean isCorrect() {
		return correct;
	}
	
	public void setCorrect(boolean correct) {
		this.correct = correct;
	}
	
	public List<EvaluationError> getErrors() {
		return errors;
	}
	
	/**
	 * @return the result of each question by its id, in the order of the questions, or none unless the
	 *         exercise has several questions
	 */
	public Map<String, EvaluationResult> getQuestions() {
		return questions;
	}
	
	/**
	 * Adds the message with the key and marks the result as wrong.
	 * 
	 * @param args the message's arguments: texts, numbers or null
	 */
	public void addError(String messageKey, Object... args) {
		errors.add(new EvaluationError(messageKey, Arrays.asList(args)));
		setCorrect(false);
	}
	
	/**
	 * Adds the result of a question. The whole is correct only if every question is.
	 */
	public void addQuestion(String id, EvaluationResult result) {
		questions.put(id, result);
		if (!result.isCorrect()) {
			setCorrect(false);
		}
	}
	
	/**
	 * A message that explains what was wrong.
	 */
	public static class EvaluationError {
		
		private final String messageKey;
		
		private final List<Object> args;
		
		@JsonCreator
		public EvaluationError(@JsonProperty("messageKey") String messageKey, @JsonProperty("args") List<Object> args) {
			this.messageKey = messageKey;
			this.args = args;
		}
		
		/**
		 * @return the message in the user's language
		 */
		public String toMessage() {
			return Context.getMessageSourceService().getMessage(messageKey, args.toArray(), messageKey, Context.getLocale());
		}
		
		public String getMessageKey() {
			return messageKey;
		}
		
		public List<Object> getArgs() {
			return args;
		}
	}
}
