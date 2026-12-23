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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDate;
import java.util.Date;

import org.junit.jupiter.api.Test;

public class CourseEnrollmentTest {
	
	@Test
	public void isOverdue_shouldBeTrueFromTheDayAfterTheDueDateUntilTheCourseIsCompleted() {
		CourseEnrollment enrollment = new CourseEnrollment();
		assertFalse(enrollment.isOverdue());
		
		enrollment.setDateDue(LocalDate.now());
		assertFalse(enrollment.isOverdue());
		
		enrollment.setDateDue(LocalDate.now().minusDays(1));
		assertTrue(enrollment.isOverdue());
		
		enrollment.setDateCompleted(new Date());
		assertFalse(enrollment.isOverdue());
	}
}
