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
import java.util.Map;

import org.openmrs.api.context.Context;
import org.openmrs.module.training.api.TrainingMediaService;
import org.openmrs.module.training.api.TrainingRuleException;
import org.openmrs.module.webservices.rest.SimpleObject;
import org.openmrs.module.webservices.rest.web.RestConstants;
import org.openmrs.module.webservices.rest.web.response.IllegalRequestException;
import org.openmrs.module.webservices.rest.web.response.ObjectNotFoundException;
import org.openmrs.module.webservices.rest.web.v1_0.controller.BaseRestController;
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
 * Uploads, describes and deletes lesson media. A custom controller because uploads are multipart
 * requests, which resources do not accept.
 */
@Controller
@RequestMapping("/rest/" + RestConstants.VERSION_1 + "/training/media")
public class TrainingMediaController extends BaseRestController {
	
	@RequestMapping(method = RequestMethod.POST)
	@ResponseBody
	@ResponseStatus(HttpStatus.CREATED)
	public SimpleObject upload(@RequestParam("file") MultipartFile file) throws IOException {
		String uuid;
		try {
			uuid = getMediaService().uploadMedia(file.getBytes(), file.getOriginalFilename(), file.getContentType());
		}
		catch (TrainingRuleException e) {
			throw new IllegalRequestException(e.getMessage(), e);
		}
		return new SimpleObject().add("uuid", uuid).add("filename", file.getOriginalFilename()).add("size", file.getSize())
		        .add("contentType", file.getContentType());
	}
	
	@RequestMapping(value = "/{uuid}", method = RequestMethod.GET)
	@ResponseBody
	public SimpleObject getMediaInfo(@PathVariable("uuid") String uuid) {
		Map<String, Object> mediaInfo = getMediaService().getMediaInfo(uuid);
		if (mediaInfo == null) {
			throw new ObjectNotFoundException();
		}
		SimpleObject result = new SimpleObject();
		result.putAll(mediaInfo);
		return result;
	}
	
	@RequestMapping(value = "/{uuid}", method = RequestMethod.DELETE)
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void delete(@PathVariable("uuid") String uuid) {
		if (getMediaService().getMediaInfo(uuid) == null) {
			throw new ObjectNotFoundException();
		}
		getMediaService().deleteMedia(uuid);
	}
	
	private TrainingMediaService getMediaService() {
		return Context.getService(TrainingMediaService.class);
	}
}
