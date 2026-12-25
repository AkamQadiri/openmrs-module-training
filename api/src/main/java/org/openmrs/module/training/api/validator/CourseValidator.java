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
import org.openmrs.module.training.model.Course;
import org.openmrs.module.training.model.CourseDescription;
import org.openmrs.module.training.model.CourseName;
import org.openmrs.validator.ValidateUtil;
import org.springframework.validation.Errors;
import org.springframework.validation.ValidationUtils;
import org.springframework.validation.Validator;

/**
 * Validates a {@link Course}: it needs a name that is not voided, its pass mark must be a
 * percentage from 1 to 100, its certificate must be valid long enough, and its texts must fit their
 * columns.
 */
@Handler(supports = { Course.class }, order = 50)
public class CourseValidator implements Validator {
	
	/**
	 * With fewer, a student could be asked to take the course again right after completing it, see
	 * {@link org.openmrs.module.training.model.CourseEnrollment#RETAKE_DAYS}.
	 */
	private static final int MIN_VALID_MONTHS = 2;
	
	private static final int MAX_VALID_MONTHS = 120;
	
	@Override
	public boolean supports(Class<?> clazz) {
		return Course.class.isAssignableFrom(clazz);
	}
	
	@Override
	public void validate(Object target, Errors errors) {
		Course course = (Course) target;
		
		if (course == null) {
			errors.reject("training.error.general");
			return;
		}
		
		if (course.getNames() == null || course.getNames().stream().allMatch(CourseName::getVoided)) {
			errors.rejectValue("names", "training.course.name.required");
		}
		
		ValidationUtils.rejectIfEmpty(errors, "published", "training.course.published.required");
		if (course.getPassMark() != null && (course.getPassMark() < 1 || course.getPassMark() > 100)) {
			errors.rejectValue("passMark", "training.course.passMark.invalid");
		}
		if (course.getValidMonths() != null
		        && (course.getValidMonths() < MIN_VALID_MONTHS || course.getValidMonths() > MAX_VALID_MONTHS)) {
			errors.rejectValue("validMonths", "training.course.validMonths.invalid",
			    new Object[] { MIN_VALID_MONTHS, MAX_VALID_MONTHS }, null);
		}
		validateLocalizedText(errors, "objectives", course.getObjectives());
		validateLocalizedText(errors, "audience", course.getAudience());
		
		LocalizedTextLengths.validate(errors, "names", course.getNames(), CourseName.class, "name", CourseName::getName,
		    CourseName::getLocale);
		LocalizedTextLengths.validate(errors, "descriptions", course.getDescriptions(), CourseDescription.class,
		    "description", CourseDescription::getDescription, CourseDescription::getLocale);
		ValidateUtil.validateFieldLengths(errors, course.getClass(), "retireReason");
	}
	
	private static void validateLocalizedText(Errors errors, String field, String text) {
		if (text == null) {
			return;
		}
		try {
			TrainingJsonSchemaValidator.get().validateLocalizedText(text);
		}
		catch (ValidationException e) {
			errors.rejectValue(field, "training.localizedText.invalid", new Object[] { field, e.getMessage() }, null);
		}
	}
}
