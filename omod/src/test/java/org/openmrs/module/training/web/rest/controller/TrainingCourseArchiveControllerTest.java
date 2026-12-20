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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipInputStream;

import org.junit.jupiter.api.Test;
import org.openmrs.api.APIAuthenticationException;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.web.rest.BaseTrainingResourceTest;
import org.openmrs.module.training.web.rest.controller.TrainingCourseArchiveController.CourseConflictException;
import org.openmrs.module.webservices.rest.SimpleObject;
import org.openmrs.module.webservices.rest.web.response.IllegalRequestException;
import org.openmrs.module.webservices.rest.web.v1_0.controller.BaseRestController;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;

public class TrainingCourseArchiveControllerTest extends BaseTrainingResourceTest {
	
	private static final String COURSE = "c0000000-0000-0000-0000-000000000001";
	
	@Test
	public void exportCourse_shouldDownloadTheCourseAsAZipFileNamedAfterIt() throws Exception {
		MockHttpServletResponse response = download("coursearchive/" + COURSE);
		
		assertEquals("application/zip", response.getContentType());
		assertEquals("attachment; filename=\"introduction-to-openmrs.zip\"", response.getHeader("Content-Disposition"));
		try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(response.getContentAsByteArray()))) {
			assertEquals("course.json", zip.getNextEntry().getName());
		}
	}
	
	@Test
	public void exportCourse_shouldRefuseAStudent() {
		Context.becomeUser(STUDENT);
		
		assertThrows(APIAuthenticationException.class, () -> download("coursearchive/" + COURSE));
	}
	
	@Test
	public void importCourse_shouldReportAFileThatIsNotAValidCourseArchiveAsABadRequest() {
		MockMultipartFile text = new MockMultipartFile("file", "notes.json", "application/json",
		        "Not a course".getBytes(StandardCharsets.UTF_8));
		assertThrows(IllegalRequestException.class, () -> upload("coursearchive", text));
		
		MockMultipartFile otherJson = new MockMultipartFile("file", "course.json", "application/json",
		        "{\"formatVersion\": 2}".getBytes(StandardCharsets.UTF_8));
		assertThrows(IllegalRequestException.class, () -> upload("coursearchive", otherJson));
	}
	
	@Test
	public void importCourse_shouldReportACourseThatIsAlreadyHereAsAConflictAndImportItAsACopy() throws Exception {
		String courseJson = "{\"formatVersion\": 1, \"uuid\": \"c9000000-0000-0000-0000-000000000001\","
		        + " \"name\": {\"en\": \"Imported\"}, \"modules\": [{\"uuid\": \"c9000000-0000-0000-0000-000000000002\","
		        + " \"required\": true, \"lesson\": {\"uuid\": \"c9000000-0000-0000-0000-000000000003\","
		        + " \"name\": {\"en\": \"Welcome\"},"
		        + " \"content\": [{\"type\": \"paragraph\", \"content\": {\"en\": \"Hello\"}}]}}]}";
		MockMultipartFile file = new MockMultipartFile("file", "course.json", "application/json",
		        courseJson.getBytes(StandardCharsets.UTF_8));
		upload("coursearchive", file);
		
		CourseConflictException conflict = assertThrows(CourseConflictException.class, () -> upload("coursearchive", file));
		MockHttpServletResponse response = new MockHttpServletResponse();
		new BaseRestController().handleException(conflict, new MockHttpServletRequest(), response);
		assertEquals(409, response.getStatus());
		
		SimpleObject copy = upload("coursearchive?asCopy=true", file);
		assertNotEquals("c9000000-0000-0000-0000-000000000001", copy.get("uuid"));
		assertEquals("Imported", copy.get("name"));
	}
}
