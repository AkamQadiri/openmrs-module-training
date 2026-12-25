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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.openmrs.module.training.api.util.TrainingPrivilegeConstants.VIEW_ANALYTICS;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openmrs.api.APIAuthenticationException;
import org.openmrs.api.ValidationException;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.model.Course;
import org.openmrs.module.training.model.CourseDescription;
import org.openmrs.module.training.model.CourseFeedback;
import org.openmrs.module.training.model.CourseModule;
import org.openmrs.module.training.model.CourseModuleType;
import org.openmrs.module.training.model.CourseName;
import org.openmrs.module.training.api.util.TrainingPrivilegeConstants;
import org.openmrs.test.jupiter.BaseModuleContextSensitiveTest;

import org.springframework.validation.BindException;
import org.springframework.validation.Errors;

public class TrainingCourseServiceTest extends BaseModuleContextSensitiveTest {
	
	static final String DAO_DATASET = "org/openmrs/module/training/include/TrainingDaoTestDataset.xml";
	
	static final String SERVICE_DATASET = "org/openmrs/module/training/include/TrainingServiceTestDataset.xml";
	
	/** The system id of user 502, a student in the service dataset. */
	static final String STUDENT = "3-4";
	
	private static final String COURSE = "c0000000-0000-0000-0000-000000000001";
	
	private static final String UNPUBLISHED_COURSE = "c0000000-0000-0000-0000-000000000002";
	
	private TrainingCourseService service;
	
	@BeforeEach
	public void setUp() {
		executeDataSet(DAO_DATASET);
		executeDataSet(SERVICE_DATASET);
		service = Context.getService(TrainingCourseService.class);
	}
	
	/**
	 * The modules of a course can change only while no student is enrolled in it.
	 */
	private static void makeEveryEnrollmentATryOut() {
		Context.getAdministrationService().executeSQL("update training_course_enrollment set test = true", false);
	}
	
	@Test
	public void getAllCourses_shouldRequireAPrivilege() {
		Context.logout();
		assertThrows(APIAuthenticationException.class, () -> service.getAllCourses(false));
	}
	
	@Test
	public void getAllCourses_shouldGiveStudentsOnlyThePublishedCoursesThatAreNotRetired() {
		Context.becomeUser(STUDENT);
		assertEquals(Arrays.asList(COURSE), uuids(service.getAllCourses(true)));
		assertEquals(Arrays.asList(COURSE), uuids(service.searchCourses(null, null, true, false)));
	}
	
	@Test
	public void getAllCourses_shouldGiveManagersUnpublishedAndRetiredCourses() {
		assertEquals(3, service.getAllCourses(true).size());
		assertEquals(3, service.searchCourses("", null, true, false).size());
	}
	
	@Test
	public void getAllCourses_shouldGiveAnalystsUnpublishedAndRetiredCourses() {
		Context.becomeUser(STUDENT);
		Context.addProxyPrivilege(TrainingPrivilegeConstants.VIEW_ANALYTICS);
		try {
			assertEquals(3, service.getAllCourses(true).size());
			assertEquals(3, service.searchCourses("", null, true, false).size());
		}
		finally {
			Context.removeProxyPrivilege(TrainingPrivilegeConstants.VIEW_ANALYTICS);
		}
	}
	
	@Test
	public void getCourseByUuid_shouldHideAnUnpublishedCourseFromAStudentWhoIsNotEnrolledInIt() {
		Context.becomeUser(STUDENT);
		assertNull(service.getCourseByUuid(UNPUBLISHED_COURSE));
	}
	
	@Test
	public void getCourseByUuid_shouldGiveAStudentTheUnpublishedCourseTheyAreEnrolledIn() {
		service.getCourseByUuid(COURSE).setPublished(false);
		Context.becomeUser(STUDENT);
		
		assertEquals(COURSE, service.getCourseByUuid(COURSE).getUuid());
		assertNotNull(service.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000002"));
		assertEquals(Arrays.asList(COURSE), uuids(service.getAllCourses(false)));
	}
	
	@Test
	public void searchCourses_shouldGiveAStudentTheRetiredCourseTheyAreEnrolledIn() {
		service.getCourseByUuid(COURSE).setRetired(true);
		Context.becomeUser(STUDENT);
		
		assertEquals(Arrays.asList(COURSE), uuids(service.searchCourses(null, null, false, false)));
	}
	
	@Test
	public void searchCourses_shouldGiveAnAnalystWhoAsksForPublishedCoursesTheRetiredCourseTheyAreEnrolledIn() {
		service.getCourseByUuid(COURSE).setRetired(true);
		Context.becomeUser(STUDENT);
		Context.addProxyPrivilege(TrainingPrivilegeConstants.VIEW_ANALYTICS);
		try {
			assertEquals(Arrays.asList(COURSE), uuids(service.searchCourses(null, null, false, true)));
			assertEquals(Arrays.asList(UNPUBLISHED_COURSE), uuids(service.searchCourses(null, null, false, false)));
		}
		finally {
			Context.removeProxyPrivilege(TrainingPrivilegeConstants.VIEW_ANALYTICS);
		}
	}
	
	@Test
	public void getCourseModuleByUuid_shouldHideTheModuleOfAnUnpublishedCourseFromAStudentWhoIsNotEnrolled() {
		service.getCourseByUuid(COURSE).setPublished(false);
		Context.becomeUser(STUDENT);
		Context.getService(TrainingEnrollmentService.class).getCourseEnrollmentByUuid("n0000000-0000-0000-0000-000000000005")
		        .setVoided(true);
		
		assertNull(service.getCourseByUuid(COURSE));
		assertNull(service.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000002"));
	}
	
	@Test
	public void getCourseByUuid_shouldHideAnUnpublishedCourseThatSomeoneIsEnrolledInFromASignedOutCaller() {
		service.getCourseByUuid(COURSE).setPublished(false);
		Context.logout();
		Context.addProxyPrivilege(TrainingPrivilegeConstants.GET_COURSES);
		try {
			assertNull(service.getCourseByUuid(COURSE));
		}
		finally {
			Context.removeProxyPrivilege(TrainingPrivilegeConstants.GET_COURSES);
		}
	}
	
	@Test
	public void getCourseByUuid_shouldGiveManagersAndAnalystsAnUnpublishedCourse() {
		assertNotNull(service.getCourseByUuid(UNPUBLISHED_COURSE));
		Context.becomeUser(STUDENT);
		Context.addProxyPrivilege(VIEW_ANALYTICS);
		try {
			assertNotNull(service.getCourseByUuid(UNPUBLISHED_COURSE));
		}
		finally {
			Context.removeProxyPrivilege(VIEW_ANALYTICS);
		}
	}
	
	@Test
	public void saveCourse_shouldRefuseToPublishACourseWithoutModules() {
		Course course = service.getCourseByUuid(UNPUBLISHED_COURSE);
		course.setPublished(true);
		assertThrows(TrainingRuleException.class, () -> service.saveCourse(course));
		
		Course newCourse = newCourse("Forms", Locale.ENGLISH);
		newCourse.setPublished(true);
		assertThrows(TrainingRuleException.class, () -> service.saveCourse(newCourse));
	}
	
	@Test
	public void saveCourse_shouldRefuseToPublishACourseWhoseModulesAreAllVoided() {
		makeEveryEnrollmentATryOut();
		Course course = service.getCourseByUuid(COURSE);
		course.setPublished(false);
		service.saveCourse(course);
		for (CourseModule module : service.getCourseModulesByCourse(course)) {
			service.voidCourseModule(module, "Removed");
		}
		
		course.setPublished(true);
		assertThrows(TrainingRuleException.class, () -> service.saveCourse(course));
	}
	
	@Test
	public void voidCourseModule_shouldRefuseToRemoveTheLastModuleOfAPublishedCourse() {
		makeEveryEnrollmentATryOut();
		Course course = service.getCourseByUuid(COURSE);
		course.setPublished(true);
		service.saveCourse(course);
		List<CourseModule> modules = service.getCourseModulesByCourse(course);
		for (CourseModule module : modules.subList(0, modules.size() - 1)) {
			service.voidCourseModule(module, "Removed");
		}
		
		CourseModule last = modules.get(modules.size() - 1);
		assertThrows(TrainingRuleException.class, () -> service.voidCourseModule(last, "Removed"));
	}
	
	@Test
	public void saveCourse_shouldKeepTheOtherChangesSavedWithPublishing() {
		Course course = service.getCourseByUuid(COURSE);
		course.setPublished(false);
		service.saveCourse(course);
		Context.flushSession();
		
		course.getNames().iterator().next().setName("Registering patients");
		course.setPublished(true);
		service.saveCourse(course);
		Context.flushSession();
		Context.clearSession();
		
		Course saved = service.getCourseByUuid(COURSE);
		assertTrue(saved.getPublished());
		assertEquals("Registering patients", saved.getNames().iterator().next().getName());
	}
	
	@Test
	public void saveCourse_shouldPublishACourseWithModules() {
		Course course = service.getCourseByUuid(COURSE);
		course.setPublished(true);
		assertEquals(course, service.saveCourse(course));
	}
	
	@Test
	public void searchLessons_shouldRequireTheManagePrivilege() {
		Context.becomeUser(STUDENT);
		assertThrows(APIAuthenticationException.class,
		    () -> Context.getService(TrainingLessonService.class).searchLessons(null, false));
	}
	
	private static List<String> uuids(List<Course> courses) {
		return courses.stream().map(Course::getUuid).collect(Collectors.toList());
	}
	
	@Test
	public void saveCourse_shouldRejectANameLongerThanItsColumn() {
		Course course = newCourse(StringUtils.repeat("x", 256), Locale.ENGLISH);
		assertThrows(ValidationException.class, () -> service.saveCourse(course));
	}
	
	@Test
	public void saveCourse_shouldRejectAPassMarkThatIsNotAPercentage() {
		Course course = newCourse("Forms", Locale.ENGLISH);
		course.setPassMark(0);
		assertThrows(ValidationException.class, () -> service.saveCourse(course));
		course.setPassMark(101);
		assertThrows(ValidationException.class, () -> service.saveCourse(course));
	}
	
	@Test
	public void saveCourse_shouldRejectALocaleLongerThanItsColumn() {
		Course course = newCourse("Forms", new Locale(StringUtils.repeat("x", 21)));
		assertThrows(ValidationException.class, () -> service.saveCourse(course));
	}
	
	@Test
	public void saveCourse_shouldSaveADescriptionAsLongAsItsColumnButNoLonger() {
		Course course = newCourse("Forms", Locale.ENGLISH);
		CourseDescription description = new CourseDescription();
		description.setCourse(course);
		description.setLocale(Locale.ENGLISH);
		description.setDescription(StringUtils.repeat("x", 1024));
		course.getDescriptions().add(description);
		service.saveCourse(course);
		Context.flushSession();
		
		description.setDescription(StringUtils.repeat("x", 1025));
		assertThrows(ValidationException.class, () -> service.saveCourse(course));
	}
	
	private static Course newCourse(String courseName, Locale locale) {
		Course course = new Course();
		CourseName name = new CourseName();
		name.setCourse(course);
		name.setLocale(locale);
		name.setName(courseName);
		course.getNames().add(name);
		return course;
	}
	
	@Test
	public void saveCourse_shouldRequireTheManagePrivilege() {
		Context.becomeUser(STUDENT);
		Course course = service.getCourseByUuid(COURSE);
		assertThrows(APIAuthenticationException.class, () -> service.saveCourse(course));
	}
	
	@Test
	public void saveCourse_shouldRejectARetireReasonLongerThanItsColumn() {
		Course course = service.getCourseByUuid(COURSE);
		course.setRetired(true);
		course.setRetireReason(StringUtils.repeat("x", 256));
		assertThrows(ValidationException.class, () -> service.saveCourse(course));
	}
	
	@Test
	public void saveCourseFeedback_shouldRequireACompletedEnrollment() {
		Context.becomeUser(STUDENT);
		CourseFeedback feedback = feedback("n0000000-0000-0000-0000-000000000005");
		assertThrows(TrainingRuleException.class, () -> service.saveCourseFeedback(feedback));
	}
	
	@Test
	public void saveCourseFeedback_shouldRejectAnotherUsersEnrollment() {
		Context.becomeUser(STUDENT);
		CourseFeedback feedback = feedback("n0000000-0000-0000-0000-000000000001");
		assertThrows(APIAuthenticationException.class, () -> service.saveCourseFeedback(feedback));
	}
	
	@Test
	public void validate_shouldAcceptAFeedbackCommentUpToItsLimitAndRejectALongerOne() {
		CourseFeedback feedback = feedback("n0000000-0000-0000-0000-000000000005");
		feedback.setComment(StringUtils.repeat("x", CourseFeedback.MAX_COMMENT_LENGTH));
		Errors errors = new BindException(feedback, "feedback");
		Context.getAdministrationService().validate(feedback, errors);
		assertFalse(errors.hasFieldErrors("comment"));
		
		feedback.setComment(StringUtils.repeat("x", CourseFeedback.MAX_COMMENT_LENGTH + 1));
		Context.getAdministrationService().validate(feedback, errors);
		assertTrue(errors.hasFieldErrors("comment"));
	}
	
	private CourseFeedback feedback(String enrollmentUuid) {
		Context.addProxyPrivilege(VIEW_ANALYTICS);
		CourseFeedback feedback = new CourseFeedback();
		feedback.setEnrollment(
		    Context.getService(TrainingEnrollmentService.class).getCourseEnrollmentByUuid(enrollmentUuid));
		Context.removeProxyPrivilege(VIEW_ANALYTICS);
		feedback.setClarityRating(5);
		feedback.setDifficultyRating(3);
		feedback.setUsefulnessRating(4);
		feedback.setOverallRating(4);
		return feedback;
	}
	
	@Test
	public void retireCourse_shouldRejectAReasonLongerThanItsColumn() {
		Course course = service.getCourseByUuid(COURSE);
		assertThrows(ValidationException.class, () -> service.retireCourse(course, StringUtils.repeat("x", 256)));
	}
	
	@Test
	public void saveCourseModule_shouldRejectAnExerciseTheCourseAlreadyHas() {
		CourseModule module = new CourseModule();
		module.setCourse(service.getCourseByUuid(COURSE));
		module.setModuleType(CourseModuleType.EXERCISE);
		module.setExercise(
		    Context.getService(TrainingExerciseService.class).getExerciseByUuid("e0000000-0000-0000-0000-000000000001"));
		module.setSortWeight(5);
		assertThrows(ValidationException.class, () -> service.saveCourseModule(module));
	}
	
	@Test
	public void saveCourseModule_shouldRejectAModuleWithoutTheRequiredFlag() {
		CourseModule module = service.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000002");
		module.setRequired(null);
		assertThrows(ValidationException.class, () -> service.saveCourseModule(module));
	}
	
	@Test
	public void saveCourseModule_shouldRejectAnExerciseModuleWithoutASortWeight() {
		CourseModule module = service.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000002");
		module.setSortWeight(null);
		assertThrows(ValidationException.class, () -> service.saveCourseModule(module));
	}
	
	@Test
	public void saveCourseModule_shouldLetAModuleKeepItsExercise() {
		makeEveryEnrollmentATryOut();
		CourseModule module = service.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000002");
		module.setSortWeight(5);
		service.saveCourseModule(module);
		service.voidCourseModule(module, "Removed");
	}
	
	@Test
	public void getCourseModulesByCourse_shouldShowTheModulesSavedAndVoidedAfterItWasRead() {
		makeEveryEnrollmentATryOut();
		Course course = service.getCourseByUuid(COURSE);
		assertEquals(Arrays.asList("m0000000-0000-0000-0000-000000000002", "m0000000-0000-0000-0000-000000000001",
		    "m0000000-0000-0000-0000-000000000004"), moduleUuids(course));
		
		CourseModule added = new CourseModule();
		added.setCourse(course);
		added.setModuleType(CourseModuleType.LESSON);
		added.setLesson(
		    Context.getService(TrainingLessonService.class).getLessonByUuid("l0000000-0000-0000-0000-000000000001"));
		added.setSortWeight(0);
		service.saveCourseModule(added);
		service.voidCourseModule(service.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000001"), "Removed");
		
		assertEquals(
		    Arrays.asList(added.getUuid(), "m0000000-0000-0000-0000-000000000002", "m0000000-0000-0000-0000-000000000004"),
		    moduleUuids(course));
	}
	
	private List<String> moduleUuids(Course course) {
		return service.getCourseModulesByCourse(course).stream().map(CourseModule::getUuid).collect(Collectors.toList());
	}
}
