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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.openmrs.module.training.api.TrainingCourseServiceTest.DAO_DATASET;
import static org.openmrs.module.training.api.TrainingCourseServiceTest.SERVICE_DATASET;
import static org.openmrs.module.training.api.TrainingCourseServiceTest.STUDENT;
import static org.openmrs.module.training.api.util.TrainingPrivilegeConstants.MANAGE_COURSES;
import static org.openmrs.module.training.api.util.TrainingPrivilegeConstants.VIEW_ANALYTICS;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openmrs.api.APIAuthenticationException;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.model.Course;
import org.openmrs.module.training.model.CourseEnrollment;
import org.openmrs.module.training.model.CourseModule;
import org.openmrs.module.training.model.CourseModuleType;
import org.openmrs.module.training.model.Exercise;
import org.openmrs.module.training.model.ModuleProgress;
import org.openmrs.test.jupiter.BaseModuleContextSensitiveTest;

public class TrainingEnrollmentServiceTest extends BaseModuleContextSensitiveTest {
	
	private TrainingEnrollmentService service;
	
	private TrainingCourseService courseService;
	
	@BeforeEach
	public void setUp() {
		executeDataSet(DAO_DATASET);
		executeDataSet(SERVICE_DATASET);
		service = Context.getService(TrainingEnrollmentService.class);
		courseService = Context.getService(TrainingCourseService.class);
		Context.becomeUser(STUDENT);
	}
	
	@Test
	public void getCourseEnrollmentByUuid_shouldRejectAnotherUsersEnrollment() {
		assertThrows(APIAuthenticationException.class,
		    () -> service.getCourseEnrollmentByUuid("n0000000-0000-0000-0000-000000000003"));
	}
	
	@Test
	public void getCourseEnrollments_shouldRejectAllUsersWithoutTheAnalyticsPrivilege() {
		assertThrows(APIAuthenticationException.class, () -> service.getCourseEnrollments(null, null, null, null, null));
	}
	
	@Test
	public void getCourseEnrollments_shouldReturnTheStudentsOwnEnrollments() {
		assertEquals(1, service.getCourseEnrollments(Context.getAuthenticatedUser(), null, null, null, null).size());
	}
	
	@Test
	public void startModule_shouldRejectAModuleWhoseRequiredPredecessorIsNotCompleted() {
		CourseEnrollment enrollment = studentEnrollment();
		CourseModule lesson = courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000001");
		assertThrows(TrainingRuleException.class, () -> service.startModule(enrollment, lesson));
	}
	
	@Test
	public void startModule_shouldRecordTheModuleAsLastAccessed() {
		CourseEnrollment enrollment = studentEnrollment();
		CourseModule exercise = courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000002");
		ModuleProgress progress = service.startModule(enrollment, exercise);
		assertEquals(exercise, progress.getCourseModule());
		assertEquals(exercise, enrollment.getLastAccessedModule());
	}
	
	@Test
	public void completeModule_shouldNotCompleteARequiredExerciseThatWasNotDone() {
		CourseEnrollment enrollment = studentEnrollment();
		CourseModule exercise = courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000002");
		assertThrows(TrainingRuleException.class, () -> service.completeModule(enrollment, exercise));
	}
	
	@Test
	public void completeModule_shouldRejectAnotherUsersEnrollment() {
		Context.addProxyPrivilege(VIEW_ANALYTICS);
		CourseEnrollment enrollment = service.getCourseEnrollmentByUuid("n0000000-0000-0000-0000-000000000003");
		Context.removeProxyPrivilege(VIEW_ANALYTICS);
		CourseModule lesson = courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000001");
		assertThrows(APIAuthenticationException.class, () -> service.completeModule(enrollment, lesson));
	}
	
	@Test
	public void startModule_shouldCompleteAnExerciseTheStudentCanNoLongerRetry() {
		CourseEnrollment enrollment = service
		        .enrollInCourse(courseService.getCourseByUuid("c0000000-0000-0000-0000-000000000001"));
		CourseModule exercise = courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000002");
		CourseModule lesson = courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000001");
		TrainingExerciseService exerciseService = Context.getService(TrainingExerciseService.class);
		service.startModule(enrollment, exercise);
		exerciseService.submitExerciseAttempt(exerciseService.startExerciseAttempt(enrollment, exercise.getExercise()),
		    "{\"answer\":true}");
		
		exercise.getExercise().setAllowRetry(false);
		service.startModule(enrollment, exercise);
		service.startModule(enrollment, lesson);
		
		assertTrue(service.getModuleProgress(enrollment).stream()
		        .anyMatch(p -> p.getCourseModule().equals(exercise) && p.getCompleted()));
	}
	
	@Test
	public void startModule_shouldCompleteTheLessonTheStudentMovesOnFrom() {
		CourseEnrollment enrollment = service
		        .enrollInCourse(courseService.getCourseByUuid("c0000000-0000-0000-0000-000000000001"));
		CourseModule exercise = courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000002");
		CourseModule lesson = courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000001");
		CourseModule nextExercise = courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000004");
		
		service.startModule(enrollment, exercise);
		assertThrows(TrainingRuleException.class, () -> service.startModule(enrollment, lesson));
		
		markExerciseOneDone(enrollment);
		service.startModule(enrollment, lesson);
		service.startModule(enrollment, nextExercise);
		
		assertTrue(service.getModuleProgress(enrollment).stream()
		        .anyMatch(p -> p.getCourseModule().equals(lesson) && p.getCompleted()));
		assertEquals(66, enrollment.getProgressPercentage());
	}
	
	@Test
	public void completeModule_shouldRejectAModuleWhoseRequiredPredecessorIsNotCompleted() {
		CourseModule lesson = courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000001");
		assertThrows(TrainingRuleException.class, () -> service.completeModule(studentEnrollment(), lesson));
	}
	
	@Test
	public void completeModule_shouldCompleteTheCourseWhenOnlyOptionalModulesAreLeft() {
		CourseEnrollment enrollment = studentEnrollment();
		courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000004").setRequired(false);
		markExerciseOneDone(enrollment);
		service.startModule(enrollment, courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000001"));
		assertEquals(50, enrollment.getProgressPercentage());
		
		service.startModule(enrollment, courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000004"));
		
		assertEquals(100, enrollment.getProgressPercentage());
		assertNotNull(enrollment.getDateCompleted());
	}
	
	@Test
	public void startModule_shouldRecomputeTheProgressWhenAModuleWasAddedToACompletedCourse() {
		executeDataSet("org/openmrs/module/training/include/TrainingCompletedPrerequisitesDataset.xml");
		CourseEnrollment enrollment = studentEnrollment();
		TrainingExerciseService exerciseService = Context.getService(TrainingExerciseService.class);
		exerciseService.submitExerciseAttempt(exerciseService.startExerciseAttempt(enrollment,
		    exerciseService.getExerciseByUuid("e0000000-0000-0000-0000-000000000003")), "{\"answer\":true}");
		assertEquals(100, enrollment.getProgressPercentage());
		
		Context.addProxyPrivilege(MANAGE_COURSES);
		CourseModule added = new CourseModule();
		added.setCourse(enrollment.getCourse());
		added.setModuleType(CourseModuleType.LESSON);
		added.setLesson(
		    Context.getService(TrainingLessonService.class).getLessonByUuid("l0000000-0000-0000-0000-000000000001"));
		added.setSortWeight(4);
		courseService.saveCourseModule(added);
		Context.removeProxyPrivilege(MANAGE_COURSES);
		
		service.startModule(enrollment, courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000001"));
		
		assertEquals(75, enrollment.getProgressPercentage());
		assertNotNull(enrollment.getDateCompleted());
	}
	
	@Test
	public void enrollInCourse_shouldRejectAnUnpublishedCourse() {
		Context.addProxyPrivilege(MANAGE_COURSES);
		Course course = courseService.getCourseByUuid("c0000000-0000-0000-0000-000000000002");
		Context.removeProxyPrivilege(MANAGE_COURSES);
		assertThrows(TrainingRuleException.class, () -> service.enrollInCourse(course));
	}
	
	@Test
	public void enrollInCourse_shouldRejectAMissingCourse() {
		assertThrows(TrainingRuleException.class, () -> service.enrollInCourse(null));
	}
	
	@Test
	public void enrollInCourse_shouldRejectARetiredCourse() {
		Course course = courseService.getCourseByUuid("c0000000-0000-0000-0000-000000000003");
		assertThrows(TrainingRuleException.class, () -> service.enrollInCourse(course));
	}
	
	@Test
	public void enrollInCourse_shouldReturnTheExistingEnrollmentInACourseThatWasUnpublished() {
		Course course = courseService.getCourseByUuid("c0000000-0000-0000-0000-000000000001");
		course.setPublished(false);
		assertEquals(studentEnrollment(), service.enrollInCourse(course));
	}
	
	private void markExerciseOneDone(CourseEnrollment enrollment) {
		TrainingExerciseService exerciseService = Context.getService(TrainingExerciseService.class);
		exerciseService.submitExerciseAttempt(exerciseService.startExerciseAttempt(enrollment,
		    exerciseService.getExerciseByUuid("e0000000-0000-0000-0000-000000000001")), "{\"answer\":false}");
	}
	
	private CourseEnrollment studentEnrollment() {
		return service.getCourseEnrollmentByUuid("n0000000-0000-0000-0000-000000000005");
	}
	
	@Test
	public void startExerciseAttempt_shouldRejectAnExerciseWhoseRequiredModulesAreNotCompleted() {
		Exercise exercise = Context.getService(TrainingExerciseService.class)
		        .getExerciseByUuid("e0000000-0000-0000-0000-000000000003");
		assertThrows(TrainingRuleException.class,
		    () -> Context.getService(TrainingExerciseService.class).startExerciseAttempt(studentEnrollment(), exercise));
	}
}
