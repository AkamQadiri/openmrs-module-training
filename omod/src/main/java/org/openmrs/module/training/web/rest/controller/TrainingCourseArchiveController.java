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
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.Locale;

import javax.servlet.http.HttpServletResponse;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.exception.ExceptionUtils;
import org.hibernate.exception.ConstraintViolationException;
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
import org.springframework.dao.DataIntegrityViolationException;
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
			response.setHeader(HttpHeaders.CONTENT_DISPOSITION, getContentDisposition(course));
			Files.copy(archive, response.getOutputStream());
		}
		finally {
			Files.deleteIfExists(archive);
		}
	}
	
	/**
	 * Imports the course archive in the file. A course that is already here is reported as a conflict,
	 * so that the client can offer to import it as a copy, with asCopy. So is one that another request
	 * imported at the same time: the database refuses that only when the import is saved, with the same
	 * error as other broken constraints, so the import is tried once more, which finds the course or
	 * fails again with the real error. Media files stored by the failed try are deleted with its
	 * rollback.
	 */
	@RequestMapping(method = RequestMethod.POST)
	@ResponseBody
	@ResponseStatus(HttpStatus.CREATED)
	public SimpleObject importCourse(@RequestParam("file") MultipartFile file,
	        @RequestParam(value = "asCopy", defaultValue = "false") boolean asCopy) {
		Course course = TrainingResources.asBadRequest(() -> {
			try {
				return tryImport(file, asCopy);
			}
			catch (RuntimeException e) {
				// A copy has new uuids, which no other request can have taken.
				if (asCopy || ExceptionUtils.indexOfType(e, ConstraintViolationException.class) < 0
				        && ExceptionUtils.indexOfType(e, DataIntegrityViolationException.class) < 0) {
					throw e;
				}
				return tryImport(file, false);
			}
		});
		return new SimpleObject().add("uuid", course.getUuid()).add("name", course.getName());
	}
	
	private Course tryImport(MultipartFile file, boolean asCopy) {
		try (InputStream in = file.getInputStream()) {
			return getCourseService().importCourse(in, asCopy);
		}
		catch (CourseAlreadyImportedException e) {
			throw new CourseConflictException(e.getMessage());
		}
		catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
	
	/**
	 * Names the file after the course, in lowercase words joined by hyphens: in any script in
	 * {@code filename*}, which browsers use, and in ASCII letters without accents in {@code filename},
	 * for clients that know only that one. A name with no letters or digits in ASCII, such as an Arabic
	 * or Chinese one, gives {@code course.zip} there.
	 */
	private static String getContentDisposition(Course course) {
		String name = Normalizer.normalize(StringUtils.defaultString(course.getName()), Normalizer.Form.NFC)
		        .toLowerCase(Locale.ROOT);
		String asciiName = Normalizer.normalize(name, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
		return "attachment; filename=\"" + toFilename(asciiName, "[^a-z0-9]+") + "\"; filename*=UTF-8''"
		        + percentEncode(toFilename(name, "[^\\p{L}\\p{M}\\p{N}]+"));
	}
	
	/**
	 * @param separators what to replace with a hyphen
	 * @return the name with hyphens for the separators, at most 80 characters long, as a ZIP file name
	 */
	private static String toFilename(String name, String separators) {
		String words = StringUtils.strip(name.replaceAll(separators, "-"), "-");
		if (words.codePointCount(0, words.length()) > 80) {
			words = StringUtils.stripEnd(words.substring(0, words.offsetByCodePoints(0, 80)), "-");
		}
		return (words.isEmpty() ? "course" : words) + ".zip";
	}
	
	/**
	 * @return the UTF-8 bytes of the name, with each that is not an ASCII letter, digit, hyphen or
	 *         period as %XX, as RFC 5987 encodes a header parameter
	 */
	private static String percentEncode(String name) {
		StringBuilder encoded = new StringBuilder();
		for (byte b : name.getBytes(StandardCharsets.UTF_8)) {
			char c = (char) (b & 0xFF);
			if (c < 0x80 && (Character.isLetterOrDigit(c) || c == '-' || c == '.')) {
				encoded.append(c);
			} else {
				encoded.append(String.format("%%%02X", b & 0xFF));
			}
		}
		return encoded.toString();
	}
	
	/** Sent as 409 Conflict, which REST takes from the annotation. */
	@ResponseStatus(HttpStatus.CONFLICT)
	static class CourseConflictException extends ResponseException {
		
		private static final long serialVersionUID = 1L;
		
		CourseConflictException(String message) {
			super(message);
		}
	}
	
	/** Package-private so that tests can give the controller a service that fails. */
	TrainingCourseService getCourseService() {
		return Context.getService(TrainingCourseService.class);
	}
}
