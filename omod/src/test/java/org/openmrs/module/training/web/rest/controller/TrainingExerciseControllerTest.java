/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.training.web.rest.controller;

import java.util.Collections;
import org.openmrs.module.webservices.rest.web.response.IllegalRequestException;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.openmrs.api.APIAuthenticationException;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.web.rest.BaseTrainingResourceTest;
import org.openmrs.module.webservices.rest.SimpleObject;
import org.openmrs.module.webservices.rest.web.response.ObjectNotFoundException;

public class TrainingExerciseControllerTest extends BaseTrainingResourceTest {
	
	private static final String EXERCISE = "e0000000-0000-0000-0000-000000000003";
	
	@Test
	public void regrade_shouldCountTheAttemptsAndRecordWhoRegraded() throws Exception {
		assertNull(get("exercise/" + EXERCISE).get("dateRegraded"));
		
		SimpleObject result = post("exercise/" + EXERCISE + "/regrade", "");
		
		assertEquals(0, (int) result.get("regraded"));
		assertEquals(0, (int) result.get("changed"));
		SimpleObject exercise = get("exercise/" + EXERCISE);
		assertNotNull(exercise.get("dateRegraded"));
		assertEquals(Context.getAuthenticatedUser().getUuid(), ((Map<?, ?>) exercise.get("regradedBy")).get("uuid"));
		assertNotNull(((Map<?, ?>) exercise.get("regradedBy")).get("display"));
	}
	
	@Test
	public void regrade_shouldGiveNotFoundForAnUnknownExercise() {
		assertThrows(ObjectNotFoundException.class, () -> post("exercise/missing/regrade", ""));
	}
	
	@Test
	public void check_shouldGradeAnAnswerForAManagerOnly() throws Exception {
		SimpleObject grade = post("exercise/" + EXERCISE + "/check", "{\"response\":{\"answer\":true}}");
		assertEquals(true, grade.get("correct"));
		assertEquals(Collections.emptyList(), grade.get("evaluationErrors"));
		assertThrows(IllegalRequestException.class, () -> post("exercise/" + EXERCISE + "/check", "{}"));
		
		Context.becomeUser(STUDENT);
		assertThrows(APIAuthenticationException.class,
		    () -> post("exercise/" + EXERCISE + "/check", "{\"response\":{\"answer\":true}}"));
	}
	
	@Test
	public void regrade_shouldRefuseAUserWhoCannotManageCourses() {
		Context.becomeUser(STUDENT);
		assertThrows(APIAuthenticationException.class, () -> post("exercise/" + EXERCISE + "/regrade", ""));
	}
}
