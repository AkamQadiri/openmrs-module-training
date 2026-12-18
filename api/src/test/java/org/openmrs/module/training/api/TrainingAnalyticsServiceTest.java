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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.openmrs.module.training.api.TrainingCourseServiceTest.DAO_DATASET;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.model.CourseModule;
import org.openmrs.module.training.model.CourseModuleType;
import org.openmrs.module.training.model.ExerciseAttempt;
import org.openmrs.test.jupiter.BaseModuleContextSensitiveTest;

public class TrainingAnalyticsServiceTest extends BaseModuleContextSensitiveTest {
	
	private static final String COURSE_1 = "c0000000-0000-0000-0000-000000000001";
	
	private static final String COURSE_2 = "c0000000-0000-0000-0000-000000000002";
	
	@BeforeEach
	public void setUp() {
		executeDataSet(DAO_DATASET);
		executeDataSet("org/openmrs/module/training/include/TrainingSharedExerciseDataset.xml");
	}
	
	@Test
	public void getCourseAnalytics_shouldCountOnlyTheAttemptsMadeInTheCourse() {
		assertEquals(0.0, exerciseStatistics(COURSE_1).get("firstTryPassRate"));
		assertEquals(100.0, exerciseStatistics(COURSE_2).get("firstTryPassRate"));
		assertEquals(1, exerciseStatistics(COURSE_2).get("studentsAnswered"));
	}
	
	@Test
	public void getCourseAnalytics_shouldCountAStudentWhoPassedAfterFailingAsNotPassingOnTheFirstTry() {
		// User 1 answers wrong and then right; user 501 answers right at once.
		grade("a0000000-0000-0000-0000-000000000002", true, null);
		grade("a0000000-0000-0000-0000-000000000003", true, null);
		
		Map<String, Object> statistics = exerciseStatistics(COURSE_1);
		assertEquals(2, statistics.get("studentsAnswered"));
		assertEquals(50.0, statistics.get("firstTryPassRate"));
		assertEquals(1.5, statistics.get("averageAttempts"));
	}
	
	@Test
	public void getCourseAnalytics_shouldGiveTheMedianTimeOfTheAnswers() {
		// With the 120 seconds of the first answer, the middle time is 2 minutes, where the average is 4.
		grade("a0000000-0000-0000-0000-000000000002", true, 600L);
		grade("a0000000-0000-0000-0000-000000000003", true, 0L);
		
		assertEquals(2.0, exerciseStatistics(COURSE_1).get("medianTimeSpentMinutes"));
	}
	
	@Test
	public void getCourseAnalytics_shouldLeaveOutTheAnswerStatisticsOfAnExerciseNobodyAnswered() {
		grade("a0000000-0000-0000-0000-000000000001", null, null);
		
		Map<String, Object> statistics = exerciseStatistics(COURSE_1);
		assertEquals(0, statistics.get("studentsAnswered"));
		assertFalse(statistics.containsKey("firstTryPassRate"));
		assertFalse(statistics.containsKey("averageAttempts"));
		assertFalse(statistics.containsKey("medianTimeSpentMinutes"));
	}
	
	@Test
	public void getCourseAnalytics_shouldCountTheStudentsWhoStartedAndCompletedEachModule() {
		List<Map<String, Object>> statistics = moduleStatistics(COURSE_1);
		
		// The voided module and its progress are left out.
		assertEquals(Arrays.asList("m0000000-0000-0000-0000-000000000002", "m0000000-0000-0000-0000-000000000001"),
		    statistics.stream().map(module -> module.get("moduleUuid")).collect(Collectors.toList()));
		assertEquals(Arrays.asList(2, 1),
		    statistics.stream().map(module -> module.get("studentsStarted")).collect(Collectors.toList()));
		assertEquals(Arrays.asList(0L, 1L),
		    statistics.stream().map(module -> module.get("studentsCompleted")).collect(Collectors.toList()));
	}
	
	@Test
	public void getCourseAnalytics_shouldCountOnlyTheAnswersOfStudentsWhoStartedTheModule() {
		TrainingCourseService courseService = Context.getService(TrainingCourseService.class);
		CourseModule removed = courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000002");
		courseService.voidCourseModule(removed, "Removed");
		CourseModule addedBack = new CourseModule();
		addedBack.setCourse(removed.getCourse());
		addedBack.setModuleType(CourseModuleType.EXERCISE);
		addedBack.setExercise(removed.getExercise());
		addedBack.setSortWeight(5);
		courseService.saveCourseModule(addedBack);
		
		Map<String, Object> statistics = exerciseStatistics(COURSE_1);
		assertEquals(0, statistics.get("studentsStarted"));
		assertEquals(0, statistics.get("studentsAnswered"));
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
	
	private static void grade(String attemptUuid, Boolean correct, Long timeSpentSeconds) {
		ExerciseAttempt attempt = Context.getService(TrainingExerciseService.class).getExerciseAttemptByUuid(attemptUuid);
		attempt.setCorrect(correct);
		attempt.setTimeSpentSeconds(timeSpentSeconds);
	}
	
	@SuppressWarnings("unchecked")
	private static List<Map<String, Object>> moduleStatistics(String courseUuid) {
		Map<String, Object> analytics = Context.getService(TrainingAnalyticsService.class)
		        .getCourseAnalytics(Context.getService(TrainingCourseService.class).getCourseByUuid(courseUuid));
		return (List<Map<String, Object>>) analytics.get("moduleStatistics");
	}
	
	/**
	 * @return the statistics of the course's one exercise
	 */
	private static Map<String, Object> exerciseStatistics(String courseUuid) {
		List<Map<String, Object>> exercises = moduleStatistics(courseUuid).stream()
		        .filter(module -> module.get("moduleType") == CourseModuleType.EXERCISE).collect(Collectors.toList());
		assertEquals(1, exercises.size());
		return exercises.get(0);
	}
}
