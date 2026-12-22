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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.lang.reflect.Proxy;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.zip.ZipInputStream;

import org.junit.jupiter.api.Test;
import org.openmrs.api.APIAuthenticationException;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.api.CourseAlreadyImportedException;
import org.openmrs.module.training.api.TrainingCourseService;
import org.openmrs.module.training.web.rest.BaseTrainingResourceTest;
import org.openmrs.module.training.web.rest.controller.TrainingCourseArchiveController.CourseConflictException;
import org.openmrs.module.webservices.rest.SimpleObject;
import org.openmrs.module.webservices.rest.web.response.IllegalRequestException;
import org.openmrs.module.webservices.rest.web.v1_0.controller.BaseRestController;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;

public class TrainingCourseArchiveControllerTest extends BaseTrainingResourceTest {
	
	private static final String COURSE = "c0000000-0000-0000-0000-000000000001";
	
	@Test
	public void exportCourse_shouldDownloadTheCourseAsAZipFileNamedAfterIt() throws Exception {
		MockHttpServletResponse response = download("coursearchive/" + COURSE);
		
		assertEquals("application/zip", response.getContentType());
		assertEquals("attachment; filename=\"introduction-to-openmrs.zip\"; filename*=UTF-8''introduction-to-openmrs.zip",
		    response.getHeader("Content-Disposition"));
		try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(response.getContentAsByteArray()))) {
			assertEquals("course.json", zip.getNextEntry().getName());
		}
	}
	
	@Test
	public void exportCourse_shouldNameTheFileInTheCoursesScriptAndInAsciiForClientsThatNeedIt() throws Exception {
		String french = (String) post("course", "{\"names\":{\"en\":\"Rédiger des notes cliniques\"}}").get("uuid");
		assertEquals(
		    "attachment; filename=\"rediger-des-notes-cliniques.zip\";"
		            + " filename*=UTF-8''r%C3%A9diger-des-notes-cliniques.zip",
		    download("coursearchive/" + french).getHeader("Content-Disposition"));
		
		String arabic = (String) post("course", "{\"names\":{\"en\":\"كتابة الملاحظات السريرية\"}}").get("uuid");
		String header = download("coursearchive/" + arabic).getHeader("Content-Disposition");
		assertTrue(header.startsWith("attachment; filename=\"course.zip\"; filename*=UTF-8''"), header);
		assertEquals("كتابة-الملاحظات-السريرية.zip",
		    URLDecoder.decode(header.substring(header.indexOf("''") + 2), StandardCharsets.UTF_8.name()));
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
		assertEquals("Imported (copy)", copy.get("name"));
	}
	
	@Test
	public void importCourse_shouldReportACourseAnotherRequestImportedMeanwhileAsAConflict() {
		List<Boolean> asCopyPerTry = new ArrayList<>();
		TrainingCourseArchiveController controller = controllerWhoseImports(asCopyPerTry,
		    new DataIntegrityViolationException("Duplicate uuid"), new CourseAlreadyImportedException("c9"));
		
		assertThrows(CourseConflictException.class, () -> controller.importCourse(courseFile(), false));
		assertEquals(Arrays.asList(false, false), asCopyPerTry);
	}
	
	@Test
	public void importCourse_shouldLetThroughAConstraintErrorThatTryingAgainDoesNotExplain() {
		DataIntegrityViolationException error = new DataIntegrityViolationException("Column cannot be null");
		TrainingCourseArchiveController controller = controllerWhoseImports(new ArrayList<>(), error, error);
		
		assertEquals(error,
		    assertThrows(DataIntegrityViolationException.class, () -> controller.importCourse(courseFile(), false)));
	}
	
	@Test
	public void importCourse_shouldNotTryACopyAgain() {
		List<Boolean> asCopyPerTry = new ArrayList<>();
		TrainingCourseArchiveController controller = controllerWhoseImports(asCopyPerTry,
		    new DataIntegrityViolationException("Column cannot be null"));
		
		assertThrows(DataIntegrityViolationException.class, () -> controller.importCourse(courseFile(), true));
		assertEquals(Arrays.asList(true), asCopyPerTry);
	}
	
	/** A controller whose service fails each import with the next of the errors. */
	private static TrainingCourseArchiveController controllerWhoseImports(List<Boolean> asCopyPerTry,
	        RuntimeException... errors) {
		Iterator<RuntimeException> nextError = Arrays.asList(errors).iterator();
		TrainingCourseService service = (TrainingCourseService) Proxy.newProxyInstance(
		    TrainingCourseService.class.getClassLoader(), new Class<?>[] { TrainingCourseService.class },
		    (proxy, method, args) -> {
			    if (!method.getName().equals("importCourse")) {
				    throw new UnsupportedOperationException(method.getName());
			    }
			    asCopyPerTry.add((Boolean) args[1]);
			    throw nextError.next();
		    });
		return new TrainingCourseArchiveController() {
			
			@Override
			TrainingCourseService getCourseService() {
				return service;
			}
		};
	}
	
	private static MockMultipartFile courseFile() {
		return new MockMultipartFile("file", "course.json", "application/json", "{}".getBytes(StandardCharsets.UTF_8));
	}
}
