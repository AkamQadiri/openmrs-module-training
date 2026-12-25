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

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

import org.openmrs.Location;
import org.openmrs.Role;
import org.openmrs.User;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.api.CourseAssignment;
import org.openmrs.module.training.api.TrainingCourseService;
import org.openmrs.module.training.api.TrainingEnrollmentService;
import org.openmrs.module.training.model.Course;
import org.openmrs.module.training.web.rest.resources.TrainingResources;
import org.openmrs.module.webservices.rest.SimpleObject;
import org.openmrs.module.webservices.rest.web.RestConstants;
import org.openmrs.module.webservices.rest.web.response.IllegalRequestException;
import org.openmrs.module.webservices.rest.web.v1_0.controller.BaseRestController;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.ResponseBody;

/**
 * Assigns a course to users, or once to everyone who has a role now or whose default location is a
 * location or one below it, with an optional due date. A custom controller because one request
 * creates or updates many enrollments, which a resource does not support.
 */
@Controller
@RequestMapping("/rest/" + RestConstants.VERSION_1 + "/training/assignment")
public class TrainingAssignmentController extends BaseRestController {
	
	/**
	 * @param body {@code course}, one of {@code users} (uuids), {@code role} (a uuid) and
	 *            {@code location} (a uuid), and optionally {@code dateDue}, a date such as 2026-12-31
	 * @return how many users got the assignment, how many of them had already completed the course, and
	 *         how many already had the course assigned and kept their due date
	 */
	@RequestMapping(method = RequestMethod.POST)
	@ResponseBody
	public SimpleObject assignCourse(@RequestBody SimpleObject body) {
		Course course = Context.getService(TrainingCourseService.class).getCourseByUuid(asString(body.get("course")));
		if (course == null) {
			throw invalid();
		}
		LocalDate dateDue = TrainingResources.parseDate(body.get("dateDue"));
		Object users = body.get("users");
		Object role = body.get("role");
		Object location = body.get("location");
		if (Stream.of(users, role, location).filter(Objects::nonNull).count() != 1) {
			throw invalid();
		}
		CourseAssignment assignment;
		if (users instanceof List) {
			List<User> found = new ArrayList<>();
			for (Object uuid : (List<?>) users) {
				User user = Context.getUserService().getUserByUuid(asString(uuid));
				if (user == null) {
					throw invalid();
				}
				found.add(user);
			}
			assignment = TrainingResources.asBadRequest(() -> getService().assignCourse(course, found, dateDue));
		} else if (role != null) {
			Role found = Context.getUserService().getRoleByUuid(asString(role));
			if (found == null) {
				throw invalid();
			}
			assignment = TrainingResources.asBadRequest(() -> getService().assignCourseToRole(course, found, dateDue));
		} else if (location != null) {
			Location found = Context.getLocationService().getLocationByUuid(asString(location));
			if (found == null) {
				throw invalid();
			}
			assignment = TrainingResources.asBadRequest(() -> getService().assignCourseToLocation(course, found, dateDue));
		} else {
			throw invalid();
		}
		return new SimpleObject().add("assigned", assignment.getAssigned().size())
		        .add("alreadyAssigned", assignment.getAlreadyAssigned().size())
		        .add("alreadyCompleted", assignment.getAlreadyCompleted().size());
	}
	
	private static String asString(Object value) {
		return value instanceof String ? (String) value : null;
	}
	
	private static IllegalRequestException invalid() {
		return new IllegalRequestException(Context.getMessageSourceService().getMessage("training.assignment.invalid"));
	}
	
	private TrainingEnrollmentService getService() {
		return Context.getService(TrainingEnrollmentService.class);
	}
}
