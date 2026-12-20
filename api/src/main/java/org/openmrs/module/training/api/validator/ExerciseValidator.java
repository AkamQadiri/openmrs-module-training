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

import org.apache.commons.lang3.StringUtils;
import org.openmrs.annotation.Handler;
import org.openmrs.api.ValidationException;
import org.openmrs.module.training.model.Exercise;
import org.openmrs.module.training.model.ExerciseName;
import org.openmrs.validator.ValidateUtil;
import org.springframework.validation.Errors;
import org.springframework.validation.ValidationUtils;
import org.springframework.validation.Validator;

/**
 * Validates an {@link Exercise}: it needs a type, a name that is not voided, content and a correct
 * answer, its JSON must match the schemas for its type, and its names must fit their column.
 */
@Handler(supports = { Exercise.class }, order = 50)
public class ExerciseValidator implements Validator {
	
	@Override
	public boolean supports(Class<?> clazz) {
		return Exercise.class.isAssignableFrom(clazz);
	}
	
	@Override
	public void validate(Object target, Errors errors) {
		Exercise exercise = (Exercise) target;
		
		if (exercise == null) {
			errors.reject("training.error.general");
			return;
		}
		
		ValidationUtils.rejectIfEmpty(errors, "exerciseType", "training.exercise.type.required");
		ValidationUtils.rejectIfEmptyOrWhitespace(errors, "content", "training.exercise.content.required");
		if (exercise.getExerciseType() != null && exercise.getExerciseType().isGradedByValidation()) {
			ValidationUtils.rejectIfEmptyOrWhitespace(errors, "validation", "training.exercise.validation.required");
		}
		
		if (exercise.getNames() == null || exercise.getNames().stream().allMatch(ExerciseName::getVoided)) {
			errors.rejectValue("names", "training.exercise.name.required");
		}
		
		if (StringUtils.isNotBlank(exercise.getContent()) && exercise.getExerciseType() != null) {
			try {
				TrainingJsonSchemaValidator.get().validateExerciseContent(exercise.getContent(), exercise.getExerciseType());
			}
			catch (ValidationException e) {
				errors.rejectValue("content", "training.exercise.content.invalid", new Object[] { e.getMessage() }, null);
			}
		}
		
		if (exercise.getExerciseType() != null && exercise.getExerciseType().isGradedByValidation()
		        && StringUtils.isNotBlank(exercise.getValidation())) {
			try {
				TrainingJsonSchemaValidator.get().validateExerciseValidation(exercise.getValidation(),
				    exercise.getExerciseType());
			}
			catch (ValidationException e) {
				errors.rejectValue("validation", "training.exercise.validation.invalid", new Object[] { e.getMessage() },
				    null);
			}
		}
		
		if (exercise.getEstimatedMinutes() != null && exercise.getEstimatedMinutes() < 0) {
			errors.rejectValue("estimatedMinutes", "training.exercise.estimatedMinutes.invalid");
		}
		
		try {
			TrainingJsonSchemaValidator.get().validateExerciseFeedback(exercise.getFeedback());
		}
		catch (ValidationException e) {
			errors.rejectValue("feedback", "training.exercise.feedback.invalid", new Object[] { e.getMessage() }, null);
		}
		
		LocalizedTextLengths.validate(errors, "names", exercise.getNames(), ExerciseName.class, "name",
		    ExerciseName::getName, ExerciseName::getLocale);
		ValidateUtil.validateFieldLengths(errors, exercise.getClass(), "retireReason");
	}
}
