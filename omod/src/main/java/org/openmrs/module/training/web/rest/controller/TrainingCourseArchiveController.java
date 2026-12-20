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

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

import javax.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.api.CourseAlreadyImportedException;
import org.openmrs.module.training.api.TrainingCourseService;
import org.openmrs.module.training.model.Course;
import org.openmrs.module.training.web.rest.resources.TrainingResources;
import org.openmrs.module.webservices.rest.SimpleObject;
import org.openmrs.module.webservices.rest.web.RestConstants;
import org.openmrs.module.webservices.rest.web.response.ObjectNotFoundException;
import org.openmrs.module.webservices.rest.web.response.ResponseException;
import org.openmrs.module.webservices.rest.web.v1_0.controller.BaseRestController;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.multipart.MultipartFile;

/**
 * Exports a course as a course archive and imports one. A custom controller because the export is a
 * file download and the import a multipart upload, which resources do not support.
 */
@Controller
@RequestMapping("/rest/" + RestConstants.VERSION_1 + "/training/coursearchive")
public class TrainingCourseArchiveController extends BaseRestController {
	
	@RequestMapping(value = "/{uuid}", method = RequestMethod.GET)
	public void exportCourse(@PathVariable("uuid") String uuid, HttpServletResponse response) throws IOException {
		Course course = getCourseService().getCourseByUuid(uuid);
		if (course == null) {
			throw new ObjectNotFoundException();
		}
		// The archive is written in full before anything is sent, so that an error is sent as a normal error response
		// rather than as a broken download, and the transaction does not wait on a slow client.
		Path archive = Files.createTempFile("course-", ".zip");
		try {
			try (OutputStream out = Files.newOutputStream(archive)) {
				getCourseService().exportCourse(course, out);
			}
			response.setContentType("application/zip");
			response.setHeader(HttpHeaders.CONTENT_DISPOSITION,
			    ContentDisposition.attachment().filename(getArchiveName(course)).build().toString());
			Files.copy(archive, response.getOutputStream());
		}
		finally {
			Files.deleteIfExists(archive);
		}
	}
	
	/**
	 * Imports the course archive in the file. A course that is already here is reported as a conflict,
	 * so that the client can offer to import it as a copy, with asCopy.
	 */
	@RequestMapping(method = RequestMethod.POST)
	@ResponseBody
	@ResponseStatus(HttpStatus.CREATED)
	public SimpleObject importCourse(@RequestParam("file") MultipartFile file,
	        @RequestParam(value = "asCopy", defaultValue = "false") boolean asCopy) throws IOException {
		Course course;
		try (InputStream in = file.getInputStream()) {
			course = TrainingResources.asBadRequest(() -> {
				try {
					return getCourseService().importCourse(in, asCopy);
				}
				catch (CourseAlreadyImportedException e) {
					throw new CourseConflictException(e.getMessage());
				}
			});
		}
		return new SimpleObject().add("uuid", course.getUuid()).add("name", course.getName());
	}
	
	/**
	 * @return the course name in lowercase words joined by hyphens, which is safe in a header
	 */
	private static String getArchiveName(Course course) {
		String name = StringUtils.defaultString(course.getName()).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-");
		name = StringUtils.left(StringUtils.strip(name, "-"), 80);
		return (name.isEmpty() ? "course" : name) + ".zip";
	}
	
	/** Sent as 409 Conflict, which REST takes from the annotation. */
	@ResponseStatus(HttpStatus.CONFLICT)
	static class CourseConflictException extends ResponseException {
		
		private static final long serialVersionUID = 1L;
		
		CourseConflictException(String message) {
			super(message);
		}
	}
	
	private TrainingCourseService getCourseService() {
		return Context.getService(TrainingCourseService.class);
	}
}
