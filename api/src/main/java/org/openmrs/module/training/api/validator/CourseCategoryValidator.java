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
import org.openmrs.module.training.api.util.TrainingJsonUtil;
import org.openmrs.module.training.model.CourseCategory;
import org.springframework.validation.Errors;
import org.springframework.validation.Validator;

/**
 * Validates a {@link CourseCategory}: it needs an English name.
 */
@Handler(supports = { CourseCategory.class }, order = 50)
public class CourseCategoryValidator implements Validator {
	
	@Override
	public boolean supports(Class<?> clazz) {
		return CourseCategory.class.isAssignableFrom(clazz);
	}
	
	@Override
	public void validate(Object target, Errors errors) {
		CourseCategory category = (CourseCategory) target;
		try {
			TrainingJsonSchemaValidator.get().validateLocalizedText(category.getNames());
			if (StringUtils.isBlank(TrainingJsonUtil.parseJsonNode(category.getNames()).get("en").asText())) {
				errors.rejectValue("names", "training.category.name.required");
			}
		}
		catch (ValidationException e) {
			errors.rejectValue("names", "training.category.name.required");
		}
	}
}
