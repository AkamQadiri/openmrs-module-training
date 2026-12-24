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

import java.util.Collections;
import java.util.stream.Collectors;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openmrs.Location;
import org.openmrs.Role;
import org.openmrs.User;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.TrainingModuleActivator;
import org.openmrs.module.training.api.TrainingEnrollmentService;
import org.openmrs.module.training.api.impl.TrainingEnrollmentServiceImpl;
import org.openmrs.module.training.api.util.InThreadTrainingDaemon;
import org.openmrs.module.training.api.util.TrainingRoleConstants;
import org.openmrs.module.training.web.rest.BaseTrainingResourceTest;
import org.openmrs.module.webservices.rest.SimpleObject;
import org.openmrs.module.webservices.rest.web.response.IllegalRequestException;
import org.openmrs.util.RoleConstants;

public class TrainingStudentControllerTest extends BaseTrainingResourceTest {
	
	@BeforeEach
	public void setUp() {
		new TrainingModuleActivator().started();
		InThreadTrainingDaemon.<TrainingEnrollmentServiceImpl> implementationOf(getService())
		        .setDaemon(new InThreadTrainingDaemon());
	}
	
	@AfterEach
	public void restoreDaemon() {
		InThreadTrainingDaemon.<TrainingEnrollmentServiceImpl> implementationOf(getService())
		        .setDaemon(InThreadTrainingDaemon.realDaemon());
	}
	
	private static TrainingEnrollmentService getService() {
		return Context.getService(TrainingEnrollmentService.class);
	}
	
	@Test
	public void createStudent_shouldGiveTheStudentRoleOnlyWhateverRolesTheRequestGives() throws Exception {
		String superUser = Context.getUserService().getRole(RoleConstants.SUPERUSER).getUuid();
		
		SimpleObject result = post("student", "{\"username\":\"nadia\",\"password\":\"Shared123\",\"givenName\":\"Nadia\","
		        + "\"gender\":\"F\",\"roles\":[\"" + superUser + "\"]}");
		
		User student = Context.getUserService().getUserByUuid((String) result.get("uuid"));
		assertEquals("nadia", result.get("username"));
		assertEquals(Collections.singleton(TrainingRoleConstants.STUDENT),
		    student.getRoles().stream().map(Role::getName).collect(Collectors.toSet()));
	}
	
	@Test
	public void createStudent_shouldRejectInvalidDataAsABadRequest() {
		String valid = "\"givenName\":\"Nadia\",\"gender\":\"F\"";
		assertThrows(IllegalRequestException.class,
		    () -> post("student", "{\"username\":\"nadia\",\"password\":\"short\"," + valid + "}"));
		assertThrows(IllegalRequestException.class,
		    () -> post("student", "{\"username\":\"Nadia123\",\"password\":\"Nadia123\"," + valid + "}"));
		assertThrows(IllegalRequestException.class,
		    () -> post("student", "{\"username\":\"na dia\",\"password\":\"Shared123\"," + valid + "}"));
		assertEquals("A user already has the username or system id admin", assertThrows(IllegalRequestException.class,
		    () -> post("student", "{\"username\":\"admin\",\"password\":\"Shared123\"," + valid + "}")).getMessage());
		assertThrows(IllegalRequestException.class, () -> post("student",
		    "{\"username\":\"nadia\",\"password\":\"Shared123\",\"defaultLocation\":\"missing\"," + valid + "}"));
		String withoutGender = "{\"username\":\"nadia\",\"password\":\"Shared123\",\"givenName\":\"Nadia\"}";
		assertEquals("Gender must be M, F, O or U",
		    assertThrows(IllegalRequestException.class, () -> post("student", withoutGender)).getMessage());
		Location retired = Context.getLocationService().getLocation(1);
		retired.setRetired(true);
		assertThrows(IllegalRequestException.class,
		    () -> post("student", "{\"username\":\"nadia\",\"password\":\"Shared123\"," + "\"defaultLocation\":\""
		            + retired.getUuid() + "\"," + valid + "}"));
	}
}
