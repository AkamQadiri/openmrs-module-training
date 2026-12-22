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

import org.openmrs.Location;
import org.openmrs.User;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.api.TrainingEnrollmentService;
import org.openmrs.module.training.web.rest.resources.TrainingResources;
import org.openmrs.module.webservices.rest.SimpleObject;
import org.openmrs.module.webservices.rest.web.RestConstants;
import org.openmrs.module.webservices.rest.web.response.IllegalRequestException;
import org.openmrs.module.webservices.rest.web.v1_0.controller.BaseRestController;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Creates student accounts for course managers. A custom controller because core's user resource
 * needs the privileges to add people and users, which would let a manager edit any person and give
 * new users other roles.
 */
@Controller
@RequestMapping("/rest/" + RestConstants.VERSION_1 + "/training/student")
public class TrainingStudentController extends BaseRestController {
	
	/**
	 * @param body {@code username}, {@code password}, {@code givenName}, {@code gender}, and optionally
	 *            {@code familyName} and {@code defaultLocation} (a uuid); other properties, such as
	 *            roles, are ignored
	 * @return the new user's {@code uuid} and {@code username}
	 */
	@RequestMapping(method = RequestMethod.POST)
	@ResponseStatus(HttpStatus.CREATED)
	@ResponseBody
	public SimpleObject createStudent(@RequestBody SimpleObject body) {
		Location defaultLocation = getDefaultLocation(body.get("defaultLocation"));
		User user = TrainingResources.asBadRequest(() -> Context.getService(TrainingEnrollmentService.class).createStudent(
		    asString(body.get("username")), asString(body.get("password")), asString(body.get("givenName")),
		    asString(body.get("familyName")), asString(body.get("gender")), defaultLocation));
		return new SimpleObject().add("uuid", user.getUuid()).add("username", user.getUsername());
	}
	
	/**
	 * @return the location with the uuid, or null if the uuid is null
	 * @throws IllegalRequestException if no location has the uuid
	 */
	private static Location getDefaultLocation(Object uuid) {
		if (uuid == null) {
			return null;
		}
		Location location = Context.getLocationService().getLocationByUuid(asString(uuid));
		if (location == null) {
			throw new IllegalRequestException(Context.getMessageSourceService()
			        .getMessage("training.student.defaultLocation.notFound", new Object[] { uuid }, Context.getLocale()));
		}
		return location;
	}
	
	private static String asString(Object value) {
		return value instanceof String ? (String) value : null;
	}
}
