/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.training.model;

/**
 * Where a student stands in an assigned course, for finding the enrollments in each state. Each
 * enrollment is in one state.
 */
public enum EnrollmentStatus {
	/** See {@link CourseEnrollment#isNotStarted()}, and not overdue. */
	NOT_STARTED,
	/** Opened a module, without completing the course, and not overdue. */
	IN_PROGRESS,
	/** Completed, and passed if the course had a pass mark. */
	COMPLETED,
	/** Completed with a score below the pass mark. */
	NOT_PASSED,
	/** Not completed by the due date. */
	OVERDUE
}
