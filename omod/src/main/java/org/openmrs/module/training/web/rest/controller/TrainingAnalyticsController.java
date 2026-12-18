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

import java.util.Map;

import org.openmrs.User;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.api.TrainingAnalyticsService;
import org.openmrs.module.training.api.TrainingCourseService;
import org.openmrs.module.training.model.Course;
import org.openmrs.module.webservices.rest.SimpleObject;
import org.openmrs.module.webservices.rest.web.ConversionUtil;
import org.openmrs.module.webservices.rest.web.RestConstants;
import org.openmrs.module.webservices.rest.web.representation.Representation;
import org.openmrs.module.webservices.rest.web.response.ObjectNotFoundException;
import org.openmrs.module.webservices.rest.web.v1_0.controller.BaseRestController;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.ResponseBody;

/**
 * Serves the computed statistics of {@link TrainingAnalyticsService}, which are not stored objects
 * and so have no resource.
 */
@Controller
@RequestMapping("/rest/" + RestConstants.VERSION_1 + "/training/analytics")
public class TrainingAnalyticsController extends BaseRestController {
	
	@RequestMapping(value = "/course/{uuid}", method = RequestMethod.GET)
	@ResponseBody
	public SimpleObject getCourseAnalytics(@PathVariable("uuid") String courseUuid) {
		Course course = Context.getService(TrainingCourseService.class).getCourseByUuid(courseUuid);
		if (course == null) {
			throw new ObjectNotFoundException();
		}
		return toSimpleObject(getAnalyticsService().getCourseAnalytics(course));
	}
	
	@RequestMapping(value = "/user/{uuid}", method = RequestMethod.GET)
	@ResponseBody
	public SimpleObject getUserAnalytics(@PathVariable("uuid") String userUuid) {
		User user = Context.getUserService().getUserByUuid(userUuid);
		if (user == null) {
			throw new ObjectNotFoundException();
		}
		SimpleObject analytics = toSimpleObject(getAnalyticsService().getUserAnalytics(user));
		analytics.add("user", ConversionUtil.convertToRepresentation(user, Representation.REF));
		return analytics;
	}
	
	private static SimpleObject toSimpleObject(Map<String, Object> map) {
		SimpleObject object = new SimpleObject();
		object.putAll(map);
		return object;
	}
	
	private TrainingAnalyticsService getAnalyticsService() {
		return Context.getService(TrainingAnalyticsService.class);
	}
}
