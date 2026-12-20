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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

public class CourseEnrollmentTest {
	
	@Test
	public void getPassed_shouldPassAScoreThatReachesThePassMark() {
		assertTrue(completed(80, 80).getPassed());
		assertFalse(completed(79, 80).getPassed());
	}
	
	@Test
	public void getPassed_shouldPassACourseWithoutExercisesToFail() {
		assertTrue(completed(null, 80).getPassed());
	}
	
	@Test
	public void getPassed_shouldBeNullWithoutAPassMark() {
		assertNull(completed(50, null).getPassed());
	}
	
	private static CourseEnrollment completed(Integer score, Integer passMark) {
		CourseEnrollment enrollment = new CourseEnrollment();
		enrollment.setScore(score);
		enrollment.setPassMark(passMark);
		return enrollment;
	}
}
