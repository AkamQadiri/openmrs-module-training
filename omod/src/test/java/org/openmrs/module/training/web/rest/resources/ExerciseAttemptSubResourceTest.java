/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.training.web.rest.resources;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Locale;

import org.junit.jupiter.api.Test;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.model.Exercise;
import org.openmrs.module.training.model.ExerciseAttempt;
import org.openmrs.module.training.model.ExerciseAttemptStatus;
import org.openmrs.web.test.jupiter.BaseModuleWebContextSensitiveTest;

public class ExerciseAttemptSubResourceTest extends BaseModuleWebContextSensitiveTest {
	
	@Test
	public void getFeedback_shouldGiveFeedbackInHebrew() {
		Exercise exercise = new Exercise();
		exercise.setFeedback("{\"incorrect\": {\"en\": \"Wrong\", \"he\": \"שגוי\"}}");
		ExerciseAttempt attempt = new ExerciseAttempt();
		attempt.setExercise(exercise);
		attempt.setStatus(ExerciseAttemptStatus.COMPLETED);
		attempt.setCorrect(false);
		Context.setLocale(new Locale("he", "IL"));
		
		assertEquals("שגוי", new ExerciseAttemptSubResource().getFeedback(attempt));
	}
}
