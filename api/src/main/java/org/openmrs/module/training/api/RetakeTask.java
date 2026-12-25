/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.training.api;

import java.util.List;
import java.util.stream.Collectors;

import org.openmrs.api.context.Context;
import org.openmrs.module.training.model.CourseEnrollment;
import org.openmrs.scheduler.tasks.AbstractTask;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * A daily task that makes an assigned course due again when its certificate is about to expire, so
 * that the student finds it among the courses to take.
 */
public class RetakeTask extends AbstractTask {
	
	private static final Logger log = LoggerFactory.getLogger(RetakeTask.class);
	
	public static final String NAME = "Training: Retakes";
	
	public static final String DESCRIPTION = "Makes assigned training courses due again before their certificates expire.";
	
	/**
	 * Starts each retake in a transaction of its own. One that fails, such as because the student
	 * started it at the same moment, is logged and leaves the others.
	 */
	@Override
	public void execute() {
		TrainingEnrollmentService service = Context.getService(TrainingEnrollmentService.class);
		List<String> uuids = service.getAssignedEnrollmentsToRetake().stream().map(CourseEnrollment::getUuid)
		        .collect(Collectors.toList());
		for (String uuid : uuids) {
			// A class may all expire on one day, and what the session holds slows every save down.
			Context.clearSession();
			try {
				service.retakeCourse(service.getCourseEnrollmentByUuid(uuid));
			}
			catch (RuntimeException e) {
				log.error("The retake of enrollment {} could not start", uuid, e);
			}
		}
		log.info("Went through {} assigned enrollments whose certificates expire soon", uuids.size());
	}
}
