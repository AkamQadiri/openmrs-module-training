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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.openmrs.module.training.api.TrainingCourseServiceTest.DAO_DATASET;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openmrs.api.context.Context;
import org.openmrs.test.jupiter.BaseModuleContextSensitiveTest;

public class TrainingAnalyticsServiceTest extends BaseModuleContextSensitiveTest {
	
	@BeforeEach
	public void setUp() {
		executeDataSet(DAO_DATASET);
		executeDataSet("org/openmrs/module/training/include/TrainingSharedExerciseDataset.xml");
	}
	
	@Test
	public void getCourseAnalytics_shouldCountOnlyTheAttemptsMadeInTheCourse() {
		assertEquals(0.0, exerciseStatistics("c0000000-0000-0000-0000-000000000001").get("successRate"));
		assertEquals(100.0, exerciseStatistics("c0000000-0000-0000-0000-000000000002").get("successRate"));
		assertEquals(1, exerciseStatistics("c0000000-0000-0000-0000-000000000002").get("totalAttempts"));
	}
	
	@Test
	public void getCourseAnalytics_shouldCountTheAttemptsOfEachStudent() {
		// Grades user 501's attempt, so course 1 has one graded attempt from each of users 1 and 501.
		Context.getService(TrainingExerciseService.class).getExerciseAttemptByUuid("a0000000-0000-0000-0000-000000000003")
		        .setCorrect(true);
		
		Map<String, Object> statistics = exerciseStatistics("c0000000-0000-0000-0000-000000000001");
		assertEquals(2, statistics.get("uniqueUsers"));
		assertEquals(1.0, statistics.get("averageAttemptsPerUser"));
	}
	
	@Test
	@SuppressWarnings("unchecked")
	public void getUserAnalytics_shouldNameTheCourseOfEachEnrollment() {
		Map<String, Object> analytics = Context.getService(TrainingAnalyticsService.class)
		        .getUserAnalytics(Context.getUserService().getUser(1));
		
		List<Map<String, Object>> courseDetails = (List<Map<String, Object>>) analytics.get("courseDetails");
		assertEquals(
		    new HashSet<>(Arrays.asList("c0000000-0000-0000-0000-000000000001", "c0000000-0000-0000-0000-000000000002")),
		    courseDetails.stream().map(detail -> detail.get("courseUuid")).collect(Collectors.toSet()));
	}
	
	@SuppressWarnings("unchecked")
	private static Map<String, Object> exerciseStatistics(String courseUuid) {
		Map<String, Object> analytics = Context.getService(TrainingAnalyticsService.class)
		        .getCourseAnalytics(Context.getService(TrainingCourseService.class).getCourseByUuid(courseUuid));
		List<Map<String, Object>> statistics = (List<Map<String, Object>>) analytics.get("exerciseStatistics");
		assertEquals(1, statistics.size());
		return statistics.get(0);
	}
}
