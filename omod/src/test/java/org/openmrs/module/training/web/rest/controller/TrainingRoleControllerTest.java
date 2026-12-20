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

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.openmrs.module.training.web.rest.BaseTrainingResourceTest;

public class TrainingRoleControllerTest extends BaseTrainingResourceTest {
	
	@Test
	public void getAssignableRoles_shouldListEachRoleByUuidAndName() throws Exception {
		List<Map<String, Object>> roles = get("role").get("results");
		
		assertTrue(roles.stream().anyMatch(role -> "d1000000-0000-0000-0000-000000000001".equals(role.get("uuid"))
		        && "Training Test Student".equals(role.get("display"))));
	}
}
