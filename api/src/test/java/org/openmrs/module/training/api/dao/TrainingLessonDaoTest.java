/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.training.api.dao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.openmrs.module.training.api.dao.TrainingCourseDaoTest.DATASET;
import static org.openmrs.module.training.api.dao.TrainingCourseDaoTest.ids;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openmrs.test.jupiter.BaseModuleContextSensitiveTest;
import org.springframework.beans.factory.annotation.Autowired;

public class TrainingLessonDaoTest extends BaseModuleContextSensitiveTest {
	
	@Autowired
	private TrainingLessonDao dao;
	
	@BeforeEach
	public void setUp() {
		executeDataSet(DATASET);
	}
	
	@Test
	public void getLessonByUuid_shouldReturnTheMatchingLesson() {
		assertEquals(1, dao.getLessonByUuid("l0000000-0000-0000-0000-000000000001").getId());
	}
	
	@Test
	public void getAllLessons_shouldExcludeRetiredLessons() {
		assertEquals(ids(1), ids(dao.getAllLessons(false)));
	}
	
	@Test
	public void getAllLessons_shouldIncludeRetiredLessonsOrderedByDateCreated() {
		assertEquals(ids(2, 1), ids(dao.getAllLessons(true)));
	}
}
