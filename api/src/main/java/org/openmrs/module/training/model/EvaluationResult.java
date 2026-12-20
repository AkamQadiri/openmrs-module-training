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
import java.util.List;

import org.openmrs.api.context.Context;

/**
 * The grade of an exercise response, with localized messages that explain why it was wrong. A new
 * result is correct until it is marked wrong.
 */
public class EvaluationResult {
	
	private boolean correct = true;
	
	private final List<String> errors = new ArrayList<>();
	
	private String response;
	
	public boolean isCorrect() {
		return correct;
	}
	
	public void setCorrect(boolean correct) {
		this.correct = correct;
	}
	
	/**
	 * @return the response as graded: the student's response, with the uuid of the concept or form that
	 *         was found by its name
	 */
	public String getResponse() {
		return response;
	}
	
	public void setResponse(String response) {
		this.response = response;
	}
	
	public List<String> getErrors() {
		return errors;
	}
	
	/**
	 * Adds the localized message for the key and marks the result as wrong.
	 */
	public void addError(String messageKey, Object... args) {
		String localizedMessage = Context.getMessageSourceService().getMessage(messageKey, args, messageKey,
		    Context.getLocale());
		this.errors.add(localizedMessage);
		setCorrect(false);
	}
}
