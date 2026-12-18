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
 * Uploads, serves and deletes lesson media. A custom controller because uploads are multipart
 * requests and downloads are files, which resources do not support.
 */
@Controller
@RequestMapping("/rest/" + RestConstants.VERSION_1 + "/training/media")
public class TrainingMediaController extends BaseRestController {
	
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
	
	@RequestMapping(value = "/{uuid}", method = RequestMethod.GET)
	public void download(@PathVariable("uuid") String uuid, HttpServletResponse response) throws IOException {
		TrainingMedia media = getMedia(uuid);
		try (InputStream content = getMediaService().getTrainingMediaContent(media)) {
			response.setContentType(media.getContentType());
			response.setContentLengthLong(media.getFileSize());
			response.setHeader(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.builder("inline")
			        .filename(media.getFilename(), StandardCharsets.UTF_8).build().toString());
			// The browser keeps to the stored type, so a file uploaded as an image is never run as a page.
			response.setHeader("X-Content-Type-Options", "nosniff");
			// A type that can hold script, such as SVG or HTML if an administrator allows it, cannot run it.
			response.setHeader("Content-Security-Policy", "sandbox");
			IOUtils.copy(content, response.getOutputStream());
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
	
	private TrainingMediaService getMediaService() {
		return Context.getService(TrainingMediaService.class);
	}
}
