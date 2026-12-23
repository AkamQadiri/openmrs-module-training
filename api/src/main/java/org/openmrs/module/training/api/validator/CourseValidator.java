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
import org.openmrs.module.training.model.Course;
import org.openmrs.module.training.model.CourseDescription;
import org.openmrs.module.training.model.CourseName;
import org.openmrs.validator.ValidateUtil;
import org.springframework.validation.Errors;
import org.springframework.validation.ValidationUtils;
import org.springframework.validation.Validator;

/**
 * Validates a {@link Course}: it needs a name that is not voided, its pass mark must be a
 * percentage from 1 to 100, and its texts must fit their columns.
 */
@Handler(supports = { Course.class }, order = 50)
public class CourseValidator implements Validator {
	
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
		
		LocalizedTextLengths.validate(errors, "names", course.getNames(), CourseName.class, "name", CourseName::getName,
		    CourseName::getLocale);
		LocalizedTextLengths.validate(errors, "descriptions", course.getDescriptions(), CourseDescription.class,
		    "description", CourseDescription::getDescription, CourseDescription::getLocale);
		ValidateUtil.validateFieldLengths(errors, course.getClass(), "retireReason");
	}
}
