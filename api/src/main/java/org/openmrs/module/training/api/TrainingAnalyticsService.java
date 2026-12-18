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

import static org.openmrs.module.training.api.util.TrainingPrivilegeConstants.TAKE_COURSES;
import static org.openmrs.module.training.api.util.TrainingPrivilegeConstants.VIEW_ANALYTICS;

import org.openmrs.User;
import org.openmrs.annotation.Authorized;
import org.openmrs.api.OpenmrsService;
import org.openmrs.module.training.model.Course;
import org.openmrs.module.training.model.CourseAnalytics;
import org.openmrs.module.training.model.UserAnalytics;

/**
 * Computes statistics on enrollments, exercise attempts and feedback.
 */
public interface TrainingAnalyticsService extends OpenmrsService {
	
	/**
	 * @return enrollment and completion counts, how many students started and completed each module and
	 *         how they did on each exercise, and a feedback summary
	 */
	@Authorized(VIEW_ANALYTICS)
	CourseAnalytics getCourseAnalytics(Course course);
	
	/**
	 * Students can see their own analytics; other users' analytics need the
	 * {@value org.openmrs.module.training.api.util.TrainingPrivilegeConstants#VIEW_ANALYTICS}
	 * privilege.
	 * 
	 * @return course counts, the overall progress and the progress in each course
	 * @throws org.openmrs.api.APIAuthenticationException if the user is not the caller and the caller
	 *             cannot view analytics
	 */
	@Authorized({ TAKE_COURSES, VIEW_ANALYTICS })
	UserAnalytics getUserAnalytics(User user);
}
