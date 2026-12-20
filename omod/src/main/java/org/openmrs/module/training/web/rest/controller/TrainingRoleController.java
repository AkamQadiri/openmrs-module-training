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

import java.util.stream.Collectors;

import org.openmrs.api.context.Context;
import org.openmrs.module.training.api.TrainingEnrollmentService;
import org.openmrs.module.webservices.rest.SimpleObject;
import org.openmrs.module.webservices.rest.web.RestConstants;
import org.openmrs.module.webservices.rest.web.v1_0.controller.BaseRestController;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.ResponseBody;

/**
 * Lists the roles that course managers can assign a course to and analysts can filter the assigned
 * training by, which the core role resource lists only to users who can manage roles.
 */
@Controller
@RequestMapping("/rest/" + RestConstants.VERSION_1 + "/training/role")
public class TrainingRoleController extends BaseRestController {
	
	@RequestMapping(method = RequestMethod.GET)
	@ResponseBody
	public SimpleObject getAssignableRoles() {
		return new SimpleObject().add("results",
		    Context.getService(TrainingEnrollmentService.class).getAssignableRoles().stream()
		            .map(role -> new SimpleObject().add("uuid", role.getUuid()).add("display", role.getName()))
		            .collect(Collectors.toList()));
	}
}
