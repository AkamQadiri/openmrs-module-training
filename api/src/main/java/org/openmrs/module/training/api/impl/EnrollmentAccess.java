/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.training.api.impl;

import org.openmrs.User;
import org.openmrs.api.APIAuthenticationException;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.api.util.TrainingPrivilegeConstants;
import org.openmrs.module.training.model.CourseEnrollment;

/**
 * Checks on whose enrollment data the authenticated user may read or change. {@code @Authorized}
 * checks privileges only, so these checks keep students out of each other's enrollments.
 */
final class EnrollmentAccess {
	
	private EnrollmentAccess() {
	}
	
	/**
	 * @throws APIAuthenticationException unless the enrollment belongs to the authenticated user
	 */
	static void requireOwner(CourseEnrollment enrollment) {
		if (!isAuthenticatedUser(enrollment.getUser())) {
			throw new APIAuthenticationException(
			        Context.getMessageSourceService().getMessage("training.enrollment.notOwner"));
		}
	}
	
	/**
	 * @param user the user whose data is read, or null for all users
	 * @throws APIAuthenticationException unless the user is the authenticated user or the authenticated
	 *             user can view analytics
	 */
	static void requireSelfOrAnalyst(User user) {
		if (!isAuthenticatedUser(user) && !Context.hasPrivilege(TrainingPrivilegeConstants.VIEW_ANALYTICS)) {
			throw new APIAuthenticationException(
			        Context.getMessageSourceService().getMessage("training.enrollment.otherUser.privilegeRequired",
			            new Object[] { TrainingPrivilegeConstants.VIEW_ANALYTICS }, Context.getLocale()));
		}
	}
	
	/**
	 * Course managers see completion records too, since they issue the certificates.
	 * 
	 * @param user the user whose records are read, or null for a record that does not exist
	 * @throws APIAuthenticationException unless the user is the authenticated user or the authenticated
	 *             user can view analytics or manage courses
	 */
	static void requireSelfOrCompletionReader(User user) {
		if (!isAuthenticatedUser(user) && !Context.hasPrivilege(TrainingPrivilegeConstants.VIEW_ANALYTICS)
		        && !Context.hasPrivilege(TrainingPrivilegeConstants.MANAGE_COURSES)) {
			throw new APIAuthenticationException(Context.getMessageSourceService().getMessage(
			    "training.completion.otherUser.privilegeRequired",
			    new Object[] { TrainingPrivilegeConstants.VIEW_ANALYTICS, TrainingPrivilegeConstants.MANAGE_COURSES },
			    Context.getLocale()));
		}
	}
	
	private static boolean isAuthenticatedUser(User user) {
		User authenticatedUser = Context.getAuthenticatedUser();
		return user != null && authenticatedUser != null && user.getUserId().equals(authenticatedUser.getUserId());
	}
}
