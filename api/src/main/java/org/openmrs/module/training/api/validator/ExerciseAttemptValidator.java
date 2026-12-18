/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.training.api.validator;

import org.openmrs.annotation.Handler;
import org.openmrs.api.ValidationException;
import org.openmrs.module.training.model.ExerciseAttempt;
import org.openmrs.validator.ValidateUtil;
import org.springframework.validation.Errors;
import org.springframework.validation.ValidationUtils;
import org.springframework.validation.Validator;

/**
 * Validates an {@link ExerciseAttempt}: its required fields, and its response against the response
 * schema of the exercise's type.
 */
@Handler(supports = { ExerciseAttempt.class }, order = 50)
public class ExerciseAttemptValidator implements Validator {
	
	@Override
	public boolean supports(Class<?> clazz) {
		return ExerciseAttempt.class.isAssignableFrom(clazz);
	}
	
	@Override
	public void validate(Object target, Errors errors) {
		ExerciseAttempt attempt = (ExerciseAttempt) target;
		
		if (attempt == null) {
			errors.reject("training.error.general");
			return;
		}
		
		ValidationUtils.rejectIfEmpty(errors, "exercise", "training.attempt.exercise.required");
		ValidationUtils.rejectIfEmpty(errors, "enrollment", "training.attempt.enrollment.required");
		ValidationUtils.rejectIfEmpty(errors, "attemptNumber", "training.attempt.attemptNumber.required");
		ValidationUtils.rejectIfEmpty(errors, "dateStarted", "training.attempt.dateStarted.required");
		ValidationUtils.rejectIfEmpty(errors, "status", "training.attempt.status.required");
		
		if (attempt.getExercise() != null) {
			try {
				TrainingJsonSchemaValidator.get().validateExerciseAttemptResponse(attempt.getResponse(),
				    attempt.getExercise().getExerciseType());
			}
			catch (ValidationException e) {
				errors.rejectValue("response", "training.attempt.response.invalid", new Object[] { e.getMessage() }, null);
			}
		}
		
		ValidateUtil.validateFieldLengths(errors, attempt.getClass(), "voidReason");
	}
}
