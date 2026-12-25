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

import org.openmrs.api.APIAuthenticationException;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.api.TrainingExerciseService;
import org.openmrs.module.training.api.util.TrainingJsonUtil;
import org.openmrs.module.training.api.util.TrainingPrivilegeConstants;
import org.openmrs.module.training.model.Exercise;
import org.openmrs.module.training.model.ExerciseAttempt;
import org.openmrs.module.training.model.ExerciseRegradeResult;
import org.openmrs.module.training.web.rest.resources.ExerciseAttemptSubResource;
import org.openmrs.module.training.web.rest.resources.TrainingResources;
import org.openmrs.module.webservices.rest.SimpleObject;
import org.openmrs.module.webservices.rest.web.ConversionUtil;
import org.openmrs.module.webservices.rest.web.RestConstants;
import org.openmrs.module.webservices.rest.web.representation.CustomRepresentation;
import org.openmrs.module.webservices.rest.web.response.ObjectNotFoundException;
import org.openmrs.module.webservices.rest.web.v1_0.controller.BaseRestController;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.ResponseBody;

/**
 * Lets course managers grade the students' answers to an exercise again after its correct answer
 * was fixed, and check an answer of their own in the preview of a course. A custom controller
 * because a resource does not support actions.
 */
@Controller
@RequestMapping("/rest/" + RestConstants.VERSION_1 + "/training/exercise/{uuid}")
public class TrainingExerciseController extends BaseRestController {
	
	/**
	 * @return how many attempts were graded again, and how many of them changed grade
	 */
	@RequestMapping(value = "/regrade", method = RequestMethod.POST)
	@ResponseBody
	public SimpleObject regrade(@PathVariable("uuid") String uuid) {
		ExerciseRegradeResult result = getService().regradeExercise(getExercise(uuid));
		return new SimpleObject().add("regraded", result.getRegraded()).add("changed", result.getChanged());
	}
	
	/**
	 * Grades the answer that the body gives as {@code response}, without keeping it.
	 * 
	 * @return the grade with its messages, as an attempt has them
	 */
	@RequestMapping(value = "/check", method = RequestMethod.POST)
	@ResponseBody
	public Object check(@PathVariable("uuid") String uuid, @RequestBody SimpleObject body) {
		Exercise exercise = getExercise(uuid);
		String response = TrainingJsonUtil.toJson(body.get("response"));
		ExerciseAttempt attempt = TrainingResources.asBadRequest(() -> getService().checkResponse(exercise, response));
		return ConversionUtil.convertToRepresentation(attempt, new CustomRepresentation(ExerciseAttemptSubResource.GRADE));
	}
	
	/**
	 * Checks the privilege before the lookup, so that a user without it cannot tell which exercises
	 * exist.
	 */
	private Exercise getExercise(String uuid) {
		if (!Context.hasPrivilege(TrainingPrivilegeConstants.MANAGE_COURSES)) {
			throw new APIAuthenticationException(Context.getMessageSourceService().getMessage("error.privilegesRequired",
			    new Object[] { TrainingPrivilegeConstants.MANAGE_COURSES }, Context.getLocale()));
		}
		Exercise exercise = getService().getExerciseByUuid(uuid);
		if (exercise == null) {
			throw new ObjectNotFoundException();
		}
		return exercise;
	}
	
	private TrainingExerciseService getService() {
		return Context.getService(TrainingExerciseService.class);
	}
}
