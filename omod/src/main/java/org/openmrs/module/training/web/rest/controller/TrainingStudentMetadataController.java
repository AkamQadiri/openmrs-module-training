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
import java.util.stream.Collectors;

import org.openmrs.api.context.Context;
import org.openmrs.module.training.api.TrainingExerciseService;
import org.openmrs.module.training.model.StudentMetadata;
import org.openmrs.module.training.web.rest.resources.TrainingResources;
import org.openmrs.module.webservices.rest.SimpleObject;
import org.openmrs.module.webservices.rest.web.RestConstants;
import org.openmrs.module.webservices.rest.web.RestUtil;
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

/**
 * Lists the concepts and forms that students created in exercises, and retires them. A custom
 * controller because they are core concepts and forms, which course managers may not otherwise
 * manage.
 */
@Controller
@RequestMapping("/rest/" + RestConstants.VERSION_1 + "/training/studentmetadata")
public class TrainingStudentMetadataController extends BaseRestController {
	
	/**
	 * Pages the list in the database, and always gives its total count.
	 */
	@RequestMapping(method = RequestMethod.GET)
	@ResponseBody
	public SimpleObject getStudentMetadata(@RequestParam(value = "q", required = false) String query,
	        @RequestParam(value = "startIndex", required = false) Integer startIndex,
	        @RequestParam(value = "limit", required = false) Integer limit) {
		int from = Math.max(startIndex != null ? startIndex : 0, 0);
		int pageSize = Math.min(Math.max(limit != null ? limit : RestUtil.getDefaultLimit(), 1),
		    RestUtil.getAbsoluteLimit());
		List<SimpleObject> results = getService().getStudentMetadata(query, from, pageSize).stream()
		        .map(TrainingStudentMetadataController::toSimpleObject).collect(Collectors.toList());
		return new SimpleObject().add("results", results).add("totalCount", getService().getCountOfStudentMetadata(query));
	}
	
	@RequestMapping(value = "/{uuid}", method = RequestMethod.DELETE)
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void retireStudentMetadata(@PathVariable("uuid") String uuid,
	        @RequestParam(value = "reason", required = false) String reason) {
		TrainingResources.asBadRequest(() -> {
			if (!getService().retireStudentMetadata(uuid, reason)) {
				throw new ObjectNotFoundException(
				        Context.getMessageSourceService().getMessage("training.studentMetadata.notFound"));
			}
			return null;
		});
	}
	
	private static SimpleObject toSimpleObject(StudentMetadata metadata) {
		return new SimpleObject().add("type", metadata.getType()).add("uuid", metadata.getUuid())
		        .add("name", metadata.getName()).add("retired", metadata.isRetired())
		        .add("studentName", metadata.getStudentName()).add("exerciseName", metadata.getExerciseName())
		        .add("courseName", metadata.getCourseName()).add("dateSubmitted", metadata.getDateSubmitted());
	}
	
	private TrainingExerciseService getService() {
		return Context.getService(TrainingExerciseService.class);
	}
}
