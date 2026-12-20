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
import java.nio.charset.StandardCharsets;
import java.nio.file.NoSuchFileException;
import java.util.Collections;
import java.util.List;

import javax.servlet.http.HttpServletResponse;

import org.apache.commons.io.IOUtils;
import org.openmrs.api.APIAuthenticationException;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.api.TrainingMediaService;
import org.openmrs.module.training.api.util.TrainingPrivilegeConstants;
import org.openmrs.module.training.model.TrainingMedia;
import org.openmrs.module.training.web.rest.resources.TrainingResources;
import org.openmrs.module.webservices.rest.SimpleObject;
import org.openmrs.module.webservices.rest.web.RestConstants;
import org.openmrs.module.webservices.rest.web.response.IllegalRequestException;
import org.openmrs.module.webservices.rest.web.response.ObjectNotFoundException;
import org.openmrs.module.webservices.rest.web.v1_0.controller.BaseRestController;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpRange;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.multipart.MultipartFile;

/**
 * Uploads, serves and deletes lesson media. A custom controller because uploads are multipart
 * requests and downloads are files, which resources do not support.
 */
@Controller
@RequestMapping("/rest/" + RestConstants.VERSION_1 + "/training/media")
public class TrainingMediaController extends BaseRestController {
	
	private static final Logger log = LoggerFactory.getLogger(TrainingMediaController.class);
	
	private static final String PDF = "application/pdf";
	
	@RequestMapping(method = RequestMethod.POST)
	@ResponseBody
	@ResponseStatus(HttpStatus.CREATED)
	public SimpleObject upload(@RequestParam("file") MultipartFile file) throws IOException {
		// Checked before the file is read into memory; the service checks both again.
		if (!Context.hasPrivilege(TrainingPrivilegeConstants.MANAGE_COURSES)) {
			throw new APIAuthenticationException(Context.getMessageSourceService().getMessage("error.privilegesRequired",
			    new Object[] { TrainingPrivilegeConstants.MANAGE_COURSES }, Context.getLocale()));
		}
		long maxFileSize = getMediaService().getMaxFileSize();
		if (file.getSize() > maxFileSize) {
			throw new IllegalRequestException(Context.getMessageSourceService().getMessage("training.media.file.tooLarge",
			    new Object[] { maxFileSize }, Context.getLocale()));
		}
		byte[] bytes = file.getBytes();
		TrainingMedia media = TrainingResources.asBadRequest(
		    () -> getMediaService().uploadTrainingMedia(bytes, file.getOriginalFilename(), file.getContentType()));
		return new SimpleObject().add("uuid", media.getUuid()).add("filename", media.getFilename())
		        .add("size", media.getFileSize()).add("contentType", media.getContentType());
	}
	
	/**
	 * Serves the file, or the one range of it that the request asks for. Safari plays video only from a
	 * server that answers range requests, and other browsers need them to seek.
	 * 
	 * @param download whether the browser should save the file rather than show it
	 */
	@RequestMapping(value = "/{uuid}", method = RequestMethod.GET)
	public void download(@PathVariable("uuid") String uuid,
	        @RequestParam(value = "download", defaultValue = "false") boolean download,
	        @RequestHeader(value = HttpHeaders.RANGE, required = false) String range, HttpServletResponse response)
	        throws IOException {
		TrainingMedia media = getMedia(uuid);
		try (InputStream content = openContent(media)) {
			long size = media.getFileSize();
			List<HttpRange> ranges = parseRanges(range);
			// Several ranges at once are rare, and the whole file is a valid answer to them.
			boolean partial = ranges.size() == 1;
			long start = partial ? ranges.get(0).getRangeStart(size) : 0;
			long end = partial ? ranges.get(0).getRangeEnd(size) : size - 1;
			if (partial && start > end) {
				response.setStatus(HttpStatus.REQUESTED_RANGE_NOT_SATISFIABLE.value());
				response.setHeader(HttpHeaders.CONTENT_RANGE, "bytes */" + size);
				return;
			}
			if (partial) {
				response.setStatus(HttpStatus.PARTIAL_CONTENT.value());
				response.setHeader(HttpHeaders.CONTENT_RANGE, "bytes " + start + "-" + end + "/" + size);
			}
			response.setHeader(HttpHeaders.ACCEPT_RANGES, "bytes");
			response.setContentType(media.getContentType());
			response.setContentLengthLong(end - start + 1);
			response.setHeader(HttpHeaders.CONTENT_DISPOSITION,
			    ContentDisposition.builder(download ? "attachment" : "inline")
			            .filename(media.getFilename(), StandardCharsets.UTF_8).build().toString());
			// The browser keeps to the stored type, so a file uploaded as an image is never run as a page.
			response.setHeader("X-Content-Type-Options", "nosniff");
			// A type that can hold script, such as SVG or HTML if an administrator allows it, cannot run it. A PDF is
			// left out because browsers refuse to show a sandboxed PDF, and their viewers keep its scripts from the page.
			if (!PDF.equals(media.getContentType())) {
				response.setHeader("Content-Security-Policy", "sandbox");
			}
			IOUtils.copyLarge(content, response.getOutputStream(), start, end - start + 1);
		}
	}
	
	@RequestMapping(value = "/{uuid}", method = RequestMethod.DELETE)
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@PathVariable("uuid") String uuid) {
		getMediaService().voidTrainingMedia(getMedia(uuid), "Deleted training media");
	}
	
	/**
	 * @throws ObjectNotFoundException if there is no media with the uuid or it is voided
	 */
	private TrainingMedia getMedia(String uuid) {
		TrainingMedia media = getMediaService().getTrainingMediaByUuid(uuid);
		if (media == null || media.getVoided()) {
			throw new ObjectNotFoundException();
		}
		return media;
	}
	
	/**
	 * @return the ranges of the Range header, or none without one or if it is not in bytes or
	 *         malformed, which HTTP says to ignore
	 */
	private static List<HttpRange> parseRanges(String range) {
		try {
			return HttpRange.parseRanges(range);
		}
		catch (IllegalArgumentException e) {
			return Collections.emptyList();
		}
	}
	
	/**
	 * @throws ObjectNotFoundException if the file is missing from the application data directory
	 */
	private InputStream openContent(TrainingMedia media) throws IOException {
		try {
			return getMediaService().getTrainingMediaContent(media);
		}
		catch (NoSuchFileException e) {
			log.warn("The file of the media {} ({}) is missing from the application data directory", media.getFilename(),
			    media.getUuid(), e);
			throw new ObjectNotFoundException();
		}
	}
	
	private TrainingMediaService getMediaService() {
		return Context.getService(TrainingMediaService.class);
	}
}
