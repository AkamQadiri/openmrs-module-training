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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.openmrs.module.training.api.TrainingCourseServiceTest.DAO_DATASET;
import static org.openmrs.module.training.api.TrainingCourseServiceTest.SERVICE_DATASET;
import static org.openmrs.module.training.api.TrainingCourseServiceTest.STUDENT;

import java.util.Date;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openmrs.api.APIAuthenticationException;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.api.dao.TrainingEnrollmentDao;
import org.openmrs.module.training.model.Course;
import org.openmrs.module.training.model.CourseEnrollment;
import org.openmrs.module.training.model.Exercise;
import org.openmrs.module.training.model.Lesson;
import org.openmrs.test.jupiter.BaseModuleContextSensitiveTest;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Unretiring and purging courses, lessons and exercises.
 */
public class TrainingUnretireAndPurgeTest extends BaseModuleContextSensitiveTest {
	
	private static final String COURSE = "c0000000-0000-0000-0000-000000000001";
	
	private static final String RETIRED_COURSE = "c0000000-0000-0000-0000-000000000003";
	
	private static final String LESSON = "l0000000-0000-0000-0000-000000000001";
	
	private static final String RETIRED_LESSON = "l0000000-0000-0000-0000-000000000002";
	
	private static final String EXERCISE = "e0000000-0000-0000-0000-000000000001";
	
	private static final String RETIRED_EXERCISE = "e0000000-0000-0000-0000-000000000002";
	
	private static final String ATTEMPTED_EXERCISE = "e0000000-0000-0000-0000-000000000004";
	
	private TrainingCourseService courseService;
	
	private TrainingLessonService lessonService;
	
	private TrainingExerciseService exerciseService;
	
	@Autowired
	private TrainingEnrollmentDao enrollmentDao;
	
	@BeforeEach
	public void setUp() {
		executeDataSet(DAO_DATASET);
		executeDataSet(SERVICE_DATASET);
		executeDataSet("org/openmrs/module/training/include/TrainingPurgeDataset.xml");
		courseService = Context.getService(TrainingCourseService.class);
		lessonService = Context.getService(TrainingLessonService.class);
		exerciseService = Context.getService(TrainingExerciseService.class);
	}
	
	@Test
	public void unretireCourse_shouldClearTheRetirement() {
		Course course = courseService.retireCourse(courseService.getCourseByUuid(COURSE), "Outdated");
		
		courseService.unretireCourse(course);
		
		assertFalse(course.getRetired());
		assertNull(course.getRetiredBy());
		assertNull(course.getDateRetired());
		assertNull(course.getRetireReason());
	}
	
	@Test
	public void unretireLesson_shouldClearTheRetirement() {
		Lesson lesson = lessonService.unretireLesson(lessonService.getLessonByUuid(RETIRED_LESSON));
		
		assertFalse(lesson.getRetired());
		assertNull(lesson.getRetiredBy());
		assertNull(lesson.getRetireReason());
	}
	
	@Test
	public void unretireExercise_shouldClearTheRetirement() {
		Exercise exercise = exerciseService.unretireExercise(exerciseService.getExerciseByUuid(RETIRED_EXERCISE));
		
		assertFalse(exercise.getRetired());
		assertNull(exercise.getRetiredBy());
		assertNull(exercise.getRetireReason());
	}
	
	@Test
	public void purgeCourse_shouldDeleteTheCourseWithItsModulesButKeepTheirLessonsAndExercises() {
		courseService.purgeCourse(courseService.getCourseByUuid(RETIRED_COURSE));
		Context.flushSession();
		Context.clearSession();
		
		assertNull(courseService.getCourseByUuid(RETIRED_COURSE));
		assertNull(courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000006"));
		assertNull(courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000007"));
		assertNotNull(lessonService.getLessonByUuid(RETIRED_LESSON));
		assertNotNull(exerciseService.getExerciseByUuid(RETIRED_EXERCISE));
	}
	
	@Test
	public void purgeCourse_shouldDeleteTheTestEnrollmentsOfManagersWhoTriedTheCourse() {
		Course course = courseService.getCourseByUuid(RETIRED_COURSE);
		CourseEnrollment tryOut = new CourseEnrollment();
		tryOut.setUser(Context.getAuthenticatedUser());
		tryOut.setCourse(course);
		tryOut.setDateEnrolled(new Date());
		tryOut.setTest(true);
		enrollmentDao.saveCourseEnrollment(tryOut);
		
		courseService.purgeCourse(course);
		Context.flushSession();
		Context.clearSession();
		
		assertNull(courseService.getCourseByUuid(RETIRED_COURSE));
		assertNull(enrollmentDao.getCourseEnrollmentByUuid(tryOut.getUuid()));
	}
	
	@Test
	public void purgeCourse_shouldRefuseACourseThatStudentsEnrolledIn() {
		Course course = courseService.getCourseByUuid(COURSE);
		assertThrows(TrainingRuleException.class, () -> courseService.purgeCourse(course));
	}
	
	@Test
	public void purgeCourse_shouldRequireThePurgePrivilege() {
		Course course = courseService.getCourseByUuid(RETIRED_COURSE);
		Context.becomeUser(STUDENT);
		
		assertThrows(APIAuthenticationException.class, () -> courseService.purgeCourse(course));
	}
	
	@Test
	public void purgeLesson_shouldDeleteTheLessonWithTheVoidedModulesThatShowedIt() {
		lessonService.purgeLesson(lessonService.getLessonByUuid(RETIRED_LESSON));
		Context.flushSession();
		Context.clearSession();
		
		assertNull(lessonService.getLessonByUuid(RETIRED_LESSON));
		assertNull(courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000006"));
		assertNotNull(courseService.getCourseByUuid(RETIRED_COURSE));
	}
	
	@Test
	public void purgeLesson_shouldRefuseALessonThatACourseShows() {
		Lesson lesson = lessonService.getLessonByUuid(LESSON);
		assertThrows(TrainingRuleException.class, () -> lessonService.purgeLesson(lesson));
	}
	
	@Test
	public void purgeLesson_shouldRefuseALessonThatStudentsOpenedInAModuleThatIsNowVoided() {
		courseService.voidCourseModule(courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000001"),
		    "Removed");
		Lesson lesson = lessonService.getLessonByUuid(LESSON);
		
		assertThrows(TrainingRuleException.class, () -> lessonService.purgeLesson(lesson));
	}
	
	@Test
	public void purgeExercise_shouldDeleteTheExerciseWithTheVoidedModulesThatHeldIt() {
		exerciseService.purgeExercise(exerciseService.getExerciseByUuid(RETIRED_EXERCISE));
		Context.flushSession();
		Context.clearSession();
		
		assertNull(exerciseService.getExerciseByUuid(RETIRED_EXERCISE));
		assertNull(courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000007"));
	}
	
	@Test
	public void purgeExercise_shouldRefuseAnExerciseThatACourseHolds() {
		Exercise exercise = exerciseService.getExerciseByUuid(EXERCISE);
		assertThrows(TrainingRuleException.class, () -> exerciseService.purgeExercise(exercise));
	}
	
	@Test
	public void purgeExercise_shouldRefuseAnExerciseThatStudentsAttempted() {
		Exercise exercise = exerciseService.getExerciseByUuid(ATTEMPTED_EXERCISE);
		assertThrows(TrainingRuleException.class, () -> exerciseService.purgeExercise(exercise));
	}
}
