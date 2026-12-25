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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.openmrs.api.APIAuthenticationException;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.web.rest.BaseTrainingResourceTest;
import org.openmrs.module.webservices.rest.SimpleObject;
import org.openmrs.module.webservices.rest.web.response.IllegalRequestException;

public class TrainingAnalyticsControllerTest extends BaseTrainingResourceTest {
	
	private static final String COURSE = "c0000000-0000-0000-0000-000000000001";
	
	private static final Set<String> MODULE_KEYS = keys("moduleUuid", "moduleType", "required", "name", "studentsStarted",
	    "studentsCompleted");
	
	@Test
	public void getAssignedCounts_shouldCountEveryStatusAndRefuseADateThatIsNotOne() throws Exception {
		Context.addProxyPrivilege("View Training Analytics");
		
		SimpleObject counts = get("analytics/assigned?course=" + COURSE + "&completedFrom=2025-01-01");
		
		assertEquals(keys("completedLate", "NOT_STARTED", "IN_PROGRESS", "COMPLETED", "NOT_PASSED", "OVERDUE"),
		    counts.keySet());
		assertThrows(IllegalRequestException.class, () -> get("analytics/assigned?completedTo=31/12/2025"));
		assertEquals(0L, ((Number) get("analytics/assigned?course=missing").get("OVERDUE")).longValue());
		assertThrows(IllegalRequestException.class, () -> get("analytics/assigned?completedTo=%2B999999999-12-31"));
	}
	
	@Test
	public void getAssignedCounts_shouldRefuseAUserWhoMayNotViewAnalyticsEvenForACourseNotFound() {
		Context.becomeUser(STUDENT);
		
		assertThrows(APIAuthenticationException.class, () -> get("analytics/assigned?course=missing"));
	}
	
	@Test
	public void getCourseAnalytics_shouldSendTheStatisticsThatHaveAValue() throws Exception {
		SimpleObject analytics = get("analytics/course/" + COURSE);
		
		assertEquals(keys("totalEnrollments", "inProgressEnrollments", "notStartedEnrollments", "completedEnrollments",
		    "notPassedEnrollments", "completionRate", "assignedEnrollments", "overdueEnrollments", "moduleStatistics",
		    "feedbackSummary"), analytics.keySet());
		assertEquals(3, (int) analytics.get("totalEnrollments"));
		assertEquals(0.0, (double) analytics.get("completionRate"));
		
		List<Map<String, Object>> modules = analytics.get("moduleStatistics");
		Map<String, Object> unansweredExercise = modules.get(0);
		Set<String> exerciseKeys = new HashSet<>(MODULE_KEYS);
		exerciseKeys.addAll(keys("exerciseType", "studentsAnswered"));
		assertEquals(exerciseKeys, unansweredExercise.keySet());
		assertEquals("EXERCISE", unansweredExercise.get("moduleType"));
		assertEquals("TRUE_FALSE", unansweredExercise.get("exerciseType"));
		assertEquals(MODULE_KEYS, modules.get(1).keySet());
		assertEquals("LESSON", modules.get(1).get("moduleType"));
		
		Map<String, Object> feedback = analytics.get("feedbackSummary");
		assertEquals(keys("totalResponses", "averageClarityRating", "averageDifficultyRating", "averageUsefulnessRating",
		    "averageOverallRating", "comments"), feedback.keySet());
		assertEquals(4.5, feedback.get("averageClarityRating"));
	}
	
	@Test
	public void getUserAnalytics_shouldSendTheDatesAsEpochMillisecondsAndTheMissingOnesAsNull() throws Exception {
		SimpleObject analytics = get("analytics/user/" + Context.getUserService().getUser(1).getUuid());
		
		assertEquals(
		    keys("totalCoursesEnrolled", "coursesCompleted", "coursesNotPassed", "coursesInProgress", "courseDetails"),
		    analytics.keySet());
		List<Map<String, Object>> courseDetails = analytics.get("courseDetails");
		assertEquals(2, courseDetails.size());
		Map<String, Object> detail = courseDetails.get(0);
		assertEquals(keys("enrollmentUuid", "courseUuid", "courseName", "dateEnrolled", "dateCompleted", "dateLastAccessed",
		    "progressPercentage", "assigned", "dateDue", "overdue", "test", "score", "passed", "completedLate",
		    "dateExpires", "revoked", "canRetake"), detail.keySet());
		assertTrue(detail.get("dateEnrolled") instanceof Number);
		assertNull(detail.get("dateCompleted"));
	}
	
	private static Set<String> keys(String... keys) {
		return new HashSet<>(Arrays.asList(keys));
	}
}
