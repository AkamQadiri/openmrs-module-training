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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.openmrs.module.training.api.TrainingCourseServiceTest.DAO_DATASET;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.model.CourseAnalytics;
import org.openmrs.module.training.model.CourseAnalytics.AnswerCount;
import org.openmrs.module.training.model.CourseAnalytics.ModuleStatistics;
import org.openmrs.module.training.model.CourseEnrollment;
import org.openmrs.module.training.model.CourseModule;
import org.openmrs.module.training.model.CourseModuleType;
import org.openmrs.module.training.api.dao.TrainingExerciseDao;
import org.openmrs.module.training.model.ExerciseAttempt;
import org.openmrs.module.training.model.ExerciseAttemptStatus;
import org.openmrs.module.training.model.UserAnalytics;
import org.openmrs.module.training.model.UserAnalytics.CourseDetail;
import org.openmrs.test.jupiter.BaseModuleContextSensitiveTest;
import org.springframework.beans.factory.annotation.Autowired;

public class TrainingAnalyticsServiceTest extends BaseModuleContextSensitiveTest {
	
	private static final String COURSE_1 = "c0000000-0000-0000-0000-000000000001";
	
	private static final String COURSE_2 = "c0000000-0000-0000-0000-000000000002";
	
	@Autowired
	private TrainingExerciseDao exerciseDao;
	
	@BeforeEach
	public void setUp() {
		executeDataSet(DAO_DATASET);
		executeDataSet("org/openmrs/module/training/include/TrainingSharedExerciseDataset.xml");
	}
	
	@Test
	public void getCourseAnalytics_shouldCountOnlyTheAttemptsMadeInTheCourse() {
		assertEquals(0.0, exerciseStatistics(COURSE_1).getFirstTryPassRate());
		assertEquals(100.0, exerciseStatistics(COURSE_2).getFirstTryPassRate());
		assertEquals(1, exerciseStatistics(COURSE_2).getStudentsAnswered());
	}
	
	@Test
	public void getCourseAnalytics_shouldCountAStudentWhoPassedAfterFailingAsNotPassingOnTheFirstTry() {
		// User 1 answers wrong and then right; user 501 answers right at once.
		grade("a0000000-0000-0000-0000-000000000002", true, null);
		grade("a0000000-0000-0000-0000-000000000003", true, null);
		
		ModuleStatistics statistics = exerciseStatistics(COURSE_1);
		assertEquals(2, statistics.getStudentsAnswered());
		assertEquals(50.0, statistics.getFirstTryPassRate());
		assertEquals(1.5, statistics.getAverageAttempts());
	}
	
	@Test
	public void getCourseAnalytics_shouldNotCountTheAnswersAStudentGaveAfterPassing() {
		// Answers after a student's first correct one don't count, so user 1 has two and user 501 has one.
		grade("a0000000-0000-0000-0000-000000000002", true, null);
		grade("a0000000-0000-0000-0000-000000000003", true, null);
		ExerciseAttempt passed = Context.getService(TrainingExerciseService.class)
		        .getExerciseAttemptByUuid("a0000000-0000-0000-0000-000000000003");
		for (int attemptNumber = 2; attemptNumber <= 4; attemptNumber++) {
			ExerciseAttempt practice = new ExerciseAttempt();
			practice.setExercise(passed.getExercise());
			practice.setEnrollment(passed.getEnrollment());
			practice.setAttemptNumber(attemptNumber);
			practice.setStatus(ExerciseAttemptStatus.COMPLETED);
			practice.setDateStarted(passed.getDateStarted());
			practice.setCorrect(attemptNumber % 2 == 0);
			exerciseDao.saveExerciseAttempt(practice);
		}
		
		assertEquals(1.5, exerciseStatistics(COURSE_1).getAverageAttempts());
	}
	
	@Test
	public void getCourseAnalytics_shouldGiveTheMedianTimeOfTheAnswers() {
		// With the 120 seconds of the first answer, the middle time is 2 minutes, where the average is 4.
		grade("a0000000-0000-0000-0000-000000000002", true, 600L);
		grade("a0000000-0000-0000-0000-000000000003", true, 0L);
		
		assertEquals(2.0, exerciseStatistics(COURSE_1).getMedianTimeSpentMinutes());
	}
	
	@Test
	public void getCourseAnalytics_shouldLeaveOutTheAnswerStatisticsOfAnExerciseNobodyAnswered() {
		grade("a0000000-0000-0000-0000-000000000001", null, null);
		
		ModuleStatistics statistics = exerciseStatistics(COURSE_1);
		assertEquals(0, statistics.getStudentsAnswered());
		assertNull(statistics.getFirstTryPassRate());
		assertNull(statistics.getAverageAttempts());
		assertNull(statistics.getMedianTimeSpentMinutes());
	}
	
	@Test
	public void getCourseAnalytics_shouldCountTheStudentsWhoStartedAndCompletedEachModule() {
		List<ModuleStatistics> statistics = moduleStatistics(COURSE_1);
		
		// The voided module and its progress are left out.
		assertEquals(Arrays.asList("m0000000-0000-0000-0000-000000000002", "m0000000-0000-0000-0000-000000000001"),
		    statistics.stream().map(ModuleStatistics::getModuleUuid).collect(Collectors.toList()));
		assertEquals(Arrays.asList(2, 1),
		    statistics.stream().map(ModuleStatistics::getStudentsStarted).collect(Collectors.toList()));
		assertEquals(Arrays.asList(0L, 1L),
		    statistics.stream().map(ModuleStatistics::getStudentsCompleted).collect(Collectors.toList()));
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
		
		ModuleStatistics statistics = exerciseStatistics(COURSE_1);
		assertEquals(0, statistics.getStudentsStarted());
		assertEquals(0, statistics.getStudentsAnswered());
	}
	
	@Test
	public void getCourseAnalytics_shouldCountTheAnswerEachStudentGaveFirst() {
		Context.getService(TrainingExerciseService.class).getExerciseByUuid("e0000000-0000-0000-0000-000000000001")
		        .setValidation("{\"correctAnswer\":false}");
		answer("a0000000-0000-0000-0000-000000000001", "{\"answer\":true}", false);
		answer("a0000000-0000-0000-0000-000000000002", "{\"answer\":false}", true);
		answer("a0000000-0000-0000-0000-000000000003", "{\"answer\":true}", false);
		
		List<AnswerCount> distribution = exerciseStatistics(COURSE_1).getAnswerDistribution();
		
		assertEquals(Arrays.asList("true", "false"),
		    distribution.stream().map(AnswerCount::getAnswer).collect(Collectors.toList()));
		assertEquals(Arrays.asList(2L, 0L), distribution.stream().map(AnswerCount::getCount).collect(Collectors.toList()));
		assertEquals(Arrays.asList(false, true),
		    distribution.stream().map(AnswerCount::isCorrect).collect(Collectors.toList()));
	}
	
	@Test
	public void getCourseAnalytics_shouldCountTheAssignedAndOverdueEnrollments() {
		TrainingEnrollmentService enrollmentService = Context.getService(TrainingEnrollmentService.class);
		CourseEnrollment overdue = enrollmentService.getCourseEnrollmentByUuid("n0000000-0000-0000-0000-000000000001");
		overdue.setAssignedBy(Context.getAuthenticatedUser());
		overdue.setDateDue(LocalDate.now().minusDays(1));
		CourseEnrollment assigned = enrollmentService.getCourseEnrollmentByUuid("n0000000-0000-0000-0000-000000000003");
		assigned.setAssignedBy(Context.getAuthenticatedUser());
		// Due today, which is not overdue until the day is over.
		assigned.setDateDue(LocalDate.now());
		
		CourseAnalytics analytics = courseAnalytics(COURSE_1);
		
		assertEquals(2, analytics.getAssignedEnrollments());
		assertEquals(1, analytics.getOverdueEnrollments());
	}
	
	@Test
	public void getCourseAnalytics_shouldCountTheStudentsWhoHaveNotStarted() {
		TrainingEnrollmentService enrollmentService = Context.getService(TrainingEnrollmentService.class);
		CourseEnrollment started = enrollmentService.getCourseEnrollmentByUuid("n0000000-0000-0000-0000-000000000001");
		TrainingCourseService courseService = Context.getService(TrainingCourseService.class);
		started.setLastAccessedModule(
		    courseService.getCourseModulesByCourse(courseService.getCourseByUuid(COURSE_1)).get(0));
		
		CourseAnalytics analytics = courseAnalytics(COURSE_1);
		
		assertEquals(1L, analytics.getNotStartedEnrollments());
		assertEquals(1L, analytics.getInProgressEnrollments());
	}
	
	@Test
	public void getCourseAnalytics_shouldGiveTheAverageScoreAndTheStudentsWhoPassed() {
		Context.getService(TrainingCourseService.class).getCourseByUuid(COURSE_1).setPassMark(80);
		TrainingEnrollmentService enrollmentService = Context.getService(TrainingEnrollmentService.class);
		// Each passes by the pass mark it was completed with, which the course's has since replaced.
		complete(enrollmentService.getCourseEnrollmentByUuid("n0000000-0000-0000-0000-000000000001"), 70, 60);
		complete(enrollmentService.getCourseEnrollmentByUuid("n0000000-0000-0000-0000-000000000003"), 30, 60);
		
		CourseAnalytics analytics = courseAnalytics(COURSE_1);
		
		assertEquals(50.0, analytics.getAverageScore());
		assertEquals(80, analytics.getPassMark());
		assertEquals(1L, analytics.getPassedEnrollments());
	}
	
	@Test
	public void getCourseAnalytics_shouldCountAStudentBelowThePassMarkAsNotPassedRatherThanCompleted() {
		TrainingEnrollmentService enrollmentService = Context.getService(TrainingEnrollmentService.class);
		complete(enrollmentService.getCourseEnrollmentByUuid("n0000000-0000-0000-0000-000000000001"), 70, 60);
		complete(enrollmentService.getCourseEnrollmentByUuid("n0000000-0000-0000-0000-000000000003"), 30, 60);
		
		CourseAnalytics analytics = courseAnalytics(COURSE_1);
		
		assertEquals(1L, analytics.getCompletedEnrollments());
		assertEquals(1L, analytics.getNotPassedEnrollments());
		assertEquals(0L, analytics.getInProgressEnrollments());
		assertEquals(50.0, analytics.getCompletionRate());
	}
	
	private static void complete(CourseEnrollment enrollment, int score, int passMark) {
		enrollment.setDateCompleted(new Date());
		enrollment.setScore(score);
		enrollment.setPassMark(passMark);
		enrollment.setPassed(score >= passMark);
	}
	
	@Test
	public void getUserAnalytics_shouldNameTheCourseOfEachEnrollment() {
		UserAnalytics analytics = Context.getService(TrainingAnalyticsService.class)
		        .getUserAnalytics(Context.getUserService().getUser(1));
		
		assertEquals(
		    new HashSet<>(Arrays.asList("c0000000-0000-0000-0000-000000000001", "c0000000-0000-0000-0000-000000000002")),
		    analytics.getCourseDetails().stream().map(CourseDetail::getCourseUuid).collect(Collectors.toSet()));
	}
	
	@Test
	public void getUserAnalytics_shouldCountACourseAsInProgressOnceAModuleIsOpened() {
		CourseEnrollment opened = Context.getService(TrainingEnrollmentService.class)
		        .getCourseEnrollmentByUuid("n0000000-0000-0000-0000-000000000001");
		TrainingCourseService courseService = Context.getService(TrainingCourseService.class);
		opened.setLastAccessedModule(courseService.getCourseModulesByCourse(opened.getCourse()).get(0));
		
		UserAnalytics analytics = Context.getService(TrainingAnalyticsService.class).getUserAnalytics(opened.getUser());
		
		assertEquals(2, analytics.getTotalCoursesEnrolled());
		assertEquals(1L, analytics.getCoursesInProgress());
	}
	
	@Test
	public void getUserAnalytics_shouldCountACourseBelowThePassMarkAsNotPassedRatherThanCompleted() {
		TrainingEnrollmentService enrollmentService = Context.getService(TrainingEnrollmentService.class);
		CourseEnrollment notPassed = enrollmentService.getCourseEnrollmentByUuid("n0000000-0000-0000-0000-000000000001");
		complete(notPassed, 30, 60);
		
		UserAnalytics analytics = Context.getService(TrainingAnalyticsService.class).getUserAnalytics(notPassed.getUser());
		
		assertEquals(0L, analytics.getCoursesCompleted());
		assertEquals(1L, analytics.getCoursesNotPassed());
	}
	
	/** Grades an attempt as answered in the given seconds, or as not answered when they are null. */
	private static void grade(String attemptUuid, Boolean correct, Long secondsSpent) {
		ExerciseAttempt attempt = Context.getService(TrainingExerciseService.class).getExerciseAttemptByUuid(attemptUuid);
		attempt.setCorrect(correct);
		attempt.setDateCompleted(
		    secondsSpent == null ? null : new Date(attempt.getDateStarted().getTime() + secondsSpent * 1000));
	}
	
	/** Grades an attempt with the given response. */
	private static void answer(String attemptUuid, String response, boolean correct) {
		ExerciseAttempt attempt = Context.getService(TrainingExerciseService.class).getExerciseAttemptByUuid(attemptUuid);
		attempt.setResponse(response);
		attempt.setCorrect(correct);
	}
	
	private static CourseAnalytics courseAnalytics(String courseUuid) {
		return Context.getService(TrainingAnalyticsService.class)
		        .getCourseAnalytics(Context.getService(TrainingCourseService.class).getCourseByUuid(courseUuid));
	}
	
	private static List<ModuleStatistics> moduleStatistics(String courseUuid) {
		return courseAnalytics(courseUuid).getModuleStatistics();
	}
	
	/**
	 * @return the statistics of the course's one exercise
	 */
	private static ModuleStatistics exerciseStatistics(String courseUuid) {
		List<ModuleStatistics> exercises = moduleStatistics(courseUuid).stream()
		        .filter(module -> module.getModuleType() == CourseModuleType.EXERCISE).collect(Collectors.toList());
		assertEquals(1, exercises.size());
		return exercises.get(0);
	}
}
