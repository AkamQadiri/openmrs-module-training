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
import org.openmrs.module.training.api.util.TrainingPrivilegeConstants;
import org.openmrs.module.training.model.Exercise;
import org.openmrs.module.training.model.ExerciseRegradeResult;
import org.openmrs.module.webservices.rest.SimpleObject;
import org.openmrs.module.webservices.rest.web.RestConstants;
import org.openmrs.module.webservices.rest.web.response.ObjectNotFoundException;
import org.openmrs.module.webservices.rest.web.v1_0.controller.BaseRestController;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.ResponseBody;

/**
 * Grades the students' answers to an exercise again after its correct answer was fixed. A custom
 * controller because the action changes many attempts and enrollments, which a resource does not
 * support.
 */
@Controller
@RequestMapping("/rest/" + RestConstants.VERSION_1 + "/training/exercise/{uuid}/regrade")
public class TrainingExerciseRegradeController extends BaseRestController {
	
	/**
	 * @return how many attempts were graded again, and how many of them changed grade
	 */
	@RequestMapping(method = RequestMethod.POST)
	@ResponseBody
	public SimpleObject regrade(@PathVariable("uuid") String uuid) {
		// Checked before the lookup, so that a user without the privilege cannot tell which exercises exist.
		if (!Context.hasPrivilege(TrainingPrivilegeConstants.MANAGE_COURSES)) {
			throw new APIAuthenticationException(Context.getMessageSourceService().getMessage("error.privilegesRequired",
			    new Object[] { TrainingPrivilegeConstants.MANAGE_COURSES }, Context.getLocale()));
		}
		Exercise exercise = getService().getExerciseByUuid(uuid);
		if (exercise == null) {
			throw new ObjectNotFoundException();
		}
		ExerciseRegradeResult result = getService().regradeExercise(exercise);
		return new SimpleObject().add("regraded", result.getRegraded()).add("changed", result.getChanged());
	}
	
	private TrainingExerciseService getService() {
		return Context.getService(TrainingExerciseService.class);
	}
}
