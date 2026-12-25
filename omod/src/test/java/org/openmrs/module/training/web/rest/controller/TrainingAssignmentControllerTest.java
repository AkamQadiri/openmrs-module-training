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

import java.util.List;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Date;

import org.junit.jupiter.api.Test;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.api.TrainingEnrollmentService;
import org.openmrs.module.training.api.util.TrainingPrivilegeConstants;
import org.openmrs.module.training.web.rest.BaseTrainingResourceTest;
import org.openmrs.module.webservices.rest.SimpleObject;
import org.openmrs.module.webservices.rest.web.response.IllegalRequestException;

public class TrainingAssignmentControllerTest extends BaseTrainingResourceTest {
	
	private static final String COURSE = "c0000000-0000-0000-0000-000000000001";
	
	private static final String STUDENT_ROLE = "d1000000-0000-0000-0000-000000000001";
	
	private static final String ENROLLMENT = "enrollment/n0000000-0000-0000-0000-000000000005?v=custom:(assigned,dateDue,dateAssigned)";
	
	@Test
	public void assignCourse_shouldAssignTheUsersWhoHaveTheRoleWithTheDueDate() throws Exception {
		SimpleObject result = post("assignment",
		    "{\"course\":\"" + COURSE + "\",\"role\":\"" + STUDENT_ROLE + "\",\"dateDue\":\"2099-01-31\"}");
		
		assertEquals(1, (int) result.get("assigned"));
		SimpleObject enrollment = get(ENROLLMENT);
		assertEquals(true, enrollment.get("assigned"));
		assertEquals("2099-01-31", enrollment.get("dateDue"));
		assertNotNull(enrollment.get("dateAssigned"));
	}
	
	@Test
	public void assignCourse_shouldAssignARoleWithoutThePrivilegeToGetRoles() throws Exception {
		Context.becomeUser(STUDENT);
		Context.addProxyPrivilege(TrainingPrivilegeConstants.MANAGE_COURSES);
		
		SimpleObject result = post("assignment", "{\"course\":\"" + COURSE + "\",\"role\":\"" + STUDENT_ROLE + "\"}");
		
		Context.removeProxyPrivilege(TrainingPrivilegeConstants.MANAGE_COURSES);
		assertEquals(1, (int) result.get("assigned"));
	}
	
	@Test
	public void assignCourse_shouldAssignTheUsersOfALocation() throws Exception {
		String location = Context.getLocationService().getLocation(3).getUuid();
		Context.getUserService().setUserProperty(Context.getUserService().getUser(502), "defaultLocation", "3");
		
		SimpleObject result = post("assignment", "{\"course\":\"" + COURSE + "\",\"location\":\"" + location + "\"}");
		
		assertEquals(1, (int) result.get("assigned"));
		assertEquals(1, ((List<?>) get("enrollment?assigned=true&location=" + location).get("results")).size());
		assertEquals(0, ((List<?>) get("enrollment?assigned=true&completedLate=true").get("results")).size());
		assertThrows(IllegalRequestException.class, () -> post("assignment",
		    "{\"course\":\"" + COURSE + "\",\"location\":\"" + location + "\",\"role\":\"" + STUDENT_ROLE + "\"}"));
	}
	
	@Test
	public void assignCourse_shouldAssignTheGivenUsers() throws Exception {
		String student = Context.getUserService().getUser(502).getUuid();
		
		SimpleObject result = post("assignment", "{\"course\":\"" + COURSE + "\",\"users\":[\"" + student + "\"]}");
		
		assertEquals(1, (int) result.get("assigned"));
		assertEquals(true, get(ENROLLMENT).get("assigned"));
	}
	
	@Test
	public void assignCourse_shouldCountTheUsersWhoAlreadyHadTheCourseAssignedAndKeepTheirDueDate() throws Exception {
		post("assignment", "{\"course\":\"" + COURSE + "\",\"role\":\"" + STUDENT_ROLE + "\",\"dateDue\":\"2099-01-31\"}");
		
		SimpleObject result = post("assignment",
		    "{\"course\":\"" + COURSE + "\",\"role\":\"" + STUDENT_ROLE + "\",\"dateDue\":\"2099-02-28\"}");
		
		assertEquals(0, (int) result.get("assigned"));
		assertEquals(1, (int) result.get("alreadyAssigned"));
		assertEquals("2099-01-31", get(ENROLLMENT).get("dateDue"));
	}
	
	@Test
	public void assignCourse_shouldCountTheAssignedUsersWhoHadAlreadyCompletedTheCourse() throws Exception {
		Context.getService(TrainingEnrollmentService.class).getCourseEnrollmentByUuid("n0000000-0000-0000-0000-000000000005")
		        .setDateCompleted(new Date());
		
		SimpleObject result = post("assignment", "{\"course\":\"" + COURSE + "\",\"role\":\"" + STUDENT_ROLE + "\"}");
		
		assertEquals(1, (int) result.get("assigned"));
		assertEquals(1, (int) result.get("alreadyCompleted"));
	}
	
	@Test
	public void assignCourse_shouldRejectAnInvalidRequestOrOneThatBreaksARuleAsABadRequest() {
		String student = Context.getUserService().getUser(502).getUuid();
		String noTrainingRole = Context.getUserService().getUser(501).getUuid();
		assertThrows(IllegalRequestException.class,
		    () -> post("assignment", "{\"course\":\"" + COURSE + "\",\"users\":[\"" + noTrainingRole + "\"]}"));
		assertThrows(IllegalRequestException.class, () -> post("assignment",
		    "{\"course\":\"" + COURSE + "\",\"users\":[\"" + student + "\"],\"role\":\"" + STUDENT_ROLE + "\"}"));
		assertThrows(IllegalRequestException.class,
		    () -> post("assignment", "{\"course\":\"" + COURSE + "\",\"users\":[\"missing\"]}"));
		assertThrows(IllegalRequestException.class, () -> post("assignment", "{\"course\":\"missing\",\"users\":[]}"));
		assertThrows(IllegalRequestException.class, () -> post("assignment",
		    "{\"course\":\"" + COURSE + "\",\"users\":[\"" + student + "\"],\"dateDue\":\"2020-01-31\"}"));
		// A moment would depend on the time zone of whoever assigns the course.
		assertThrows(IllegalRequestException.class, () -> post("assignment",
		    "{\"course\":\"" + COURSE + "\",\"users\":[\"" + student + "\"],\"dateDue\":\"2099-01-31T00:00:00.000+0000\"}"));
	}
}
