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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.api.TrainingExerciseService;
import org.openmrs.module.training.api.impl.TrainingExerciseServiceImpl;
import org.openmrs.module.training.api.util.InThreadTrainingDaemon;
import org.openmrs.module.training.web.rest.BaseTrainingResourceTest;
import org.openmrs.module.webservices.rest.web.response.IllegalRequestException;
import org.openmrs.module.webservices.rest.web.response.ObjectNotFoundException;
import org.springframework.mock.web.MockHttpServletRequest;

public class TrainingStudentMetadataControllerTest extends BaseTrainingResourceTest {
	
	@BeforeEach
	public void setUp() {
		InThreadTrainingDaemon.<TrainingExerciseServiceImpl> implementationOf(getService())
		        .setDaemon(new InThreadTrainingDaemon());
	}
	
	@AfterEach
	public void restoreDaemon() {
		InThreadTrainingDaemon.<TrainingExerciseServiceImpl> implementationOf(getService())
		        .setDaemon(InThreadTrainingDaemon.realDaemon());
	}
	
	private static TrainingExerciseService getService() {
		return Context.getService(TrainingExerciseService.class);
	}
	
	@Test
	public void retireStudentMetadata_shouldAnswerNotFoundWithAMessageForAConceptNoStudentCreated() {
		String uuid = Context.getConceptService().getConcept(3).getUuid();
		
		assertEquals("No student created this concept or form in an exercise",
		    assertThrows(ObjectNotFoundException.class, () -> delete("studentmetadata/" + uuid)).getMessage());
	}
	
	@Test
	public void retireStudentMetadata_shouldRejectAReasonLongerThanItsColumnBeforeLookingItUp() {
		String uuid = Context.getConceptService().getConcept(3).getUuid();
		
		assertEquals("The reason can have at most 255 characters",
		    assertThrows(IllegalRequestException.class, () -> handle(retireRequest(uuid, StringUtils.repeat("x", 256))))
		            .getMessage());
		assertThrows(ObjectNotFoundException.class, () -> handle(retireRequest(uuid, StringUtils.repeat("x", 255))));
	}
	
	private static MockHttpServletRequest retireRequest(String uuid, String reason) {
		MockHttpServletRequest request = new MockHttpServletRequest("DELETE", "/rest/v1/training/studentmetadata/" + uuid);
		request.setParameter("reason", reason);
		return request;
	}
}
