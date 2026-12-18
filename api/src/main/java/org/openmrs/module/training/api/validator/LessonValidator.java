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
import org.openmrs.module.training.model.Lesson;
import org.openmrs.module.training.model.LessonDescription;
import org.openmrs.module.training.model.LessonName;
import org.openmrs.validator.ValidateUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.validation.Errors;
import org.springframework.validation.ValidationUtils;
import org.springframework.validation.Validator;

/**
 * Validates a {@link Lesson}: it needs a name that is not voided, its content must match the lesson
 * content schema, and its texts must fit their columns.
 */
@Handler(supports = { Lesson.class }, order = 50)
public class LessonValidator implements Validator {
	
	@Autowired
	private TrainingJsonSchemaValidator jsonSchemaValidator;
	
	@Override
	public boolean supports(Class<?> clazz) {
		return Lesson.class.isAssignableFrom(clazz);
	}
	
	@Override
	public void validate(Object target, Errors errors) {
		Lesson lesson = (Lesson) target;
		
		if (lesson == null) {
			errors.reject("training.error.general");
			return;
		}
		
		ValidationUtils.rejectIfEmptyOrWhitespace(errors, "content", "training.lesson.content.required");
		
		if (StringUtils.isNotBlank(lesson.getContent())) {
			try {
				jsonSchemaValidator.validateLessonContent(lesson.getContent());
			}
			catch (ValidationException e) {
				errors.rejectValue("content", "training.lesson.content.invalid", new Object[] { e.getMessage() }, null);
			}
		}
		
		if (lesson.getNames() == null || lesson.getNames().stream().allMatch(LessonName::getVoided)) {
			errors.rejectValue("names", "training.lesson.name.required");
		}
		
		if (lesson.getEstimatedMinutes() != null && lesson.getEstimatedMinutes() < 0) {
			errors.rejectValue("estimatedMinutes", "training.lesson.estimatedMinutes.invalid");
		}
		
		LocalizedTextLengths.validate(errors, "names", lesson.getNames(), LessonName.class, "name", LessonName::getName,
		    LessonName::getLocale);
		LocalizedTextLengths.validate(errors, "descriptions", lesson.getDescriptions(), LessonDescription.class,
		    "description", LessonDescription::getDescription, LessonDescription::getLocale);
		ValidateUtil.validateFieldLengths(errors, lesson.getClass(), "retireReason");
	}
}
