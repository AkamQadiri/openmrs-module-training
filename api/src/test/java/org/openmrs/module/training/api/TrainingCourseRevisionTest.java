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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.openmrs.module.training.api.TrainingCourseServiceTest.DAO_DATASET;
import static org.openmrs.module.training.api.TrainingCourseServiceTest.SERVICE_DATASET;
import static org.openmrs.module.training.api.TrainingCourseServiceTest.STUDENT;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openmrs.api.ValidationException;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.model.Course;
import org.openmrs.module.training.model.CourseCategory;
import org.openmrs.module.training.model.CourseEnrollment;
import org.openmrs.module.training.model.CourseModule;
import org.openmrs.test.jupiter.BaseModuleContextSensitiveTest;

public class TrainingCourseRevisionTest extends BaseModuleContextSensitiveTest {
	
	private TrainingCourseService service;
	
	private Course course;
	
	@BeforeEach
	public void setUp() {
		executeDataSet(DAO_DATASET);
		executeDataSet(SERVICE_DATASET);
		executeDataSet("org/openmrs/module/training/include/TrainingValidContentDataset.xml");
		service = Context.getService(TrainingCourseService.class);
		course = service.getCourseByUuid("c0000000-0000-0000-0000-000000000001");
	}
	
	private Course publish(Course revision) {
		revision.setPublished(true);
		return service.saveCourse(revision);
	}
	
	@Test
	public void createRevision_shouldCopyTheCourseIntoADraftWithItsOwnLessonsAndExercises() {
		Course revision = service.createRevision(course);
		
		assertEquals(2, revision.getRevision());
		assertEquals(course.getSeriesUuid(), revision.getSeriesUuid());
		assertFalse(revision.getPublished());
		assertEquals(course.getName(), revision.getName());
		List<CourseModule> modules = service.getCourseModulesByCourse(course);
		List<CourseModule> copies = service.getCourseModulesByCourse(revision);
		assertEquals(modules.size(), copies.size());
		assertTrue(Collections.disjoint(modules.stream().map(CourseModule::getExercise).collect(Collectors.toList()), copies
		        .stream().map(CourseModule::getExercise).filter(exercise -> exercise != null).collect(Collectors.toList())));
		assertEquals(Arrays.asList(course, revision), service.getRevisions(course));
		assertTrue(course.isOpen());
	}
	
	@Test
	public void createRevision_shouldRefuseARevisionOfACourseThatHasALaterOne() {
		service.createRevision(course);
		assertThrows(TrainingRuleException.class, () -> service.createRevision(course));
	}
	
	@Test
	public void saveCourse_shouldReplaceTheEarlierRevisionsForNewStudentsWhenPublished() {
		Course revision = publish(service.createRevision(course));
		Context.clearSession();
		course = service.getCourseByUuid(course.getUuid());
		
		assertFalse(course.isOpen());
		assertTrue(revision.isOpen());
		assertThrows(TrainingRuleException.class, () -> Context.getService(TrainingEnrollmentService.class)
		        .assignCourse(course, Collections.singletonList(Context.getUserService().getUser(501)), null));
		// The manager is enrolled in the first revision, so the catalog shows that one, as it does a student.
		assertEquals(Collections.singletonList(course), service.searchCourses("Introduction to", null, false, true));
		Context.becomeUser(STUDENT);
		assertEquals(Collections.singletonList(course), service.searchCourses("Introduction to", null, false, true));
		CourseEnrollment enrollment = Context.getService(TrainingEnrollmentService.class).enrollInCourse(revision);
		assertEquals(course, enrollment.getCourse());
	}
	
	@Test
	public void saveCourse_shouldRecordWhoReplacedTheEarlierRevision() {
		publish(service.createRevision(course));
		
		assertEquals(Context.getAuthenticatedUser(), reload(course).getChangedBy());
	}
	
	@Test
	public void saveCourse_shouldKeepTheEarlierRevisionOpenWhileThePublishedOneIsRetired() {
		Course revision = service.createRevision(course);
		revision.setRetired(true);
		revision.setRetireReason("Not needed yet");
		service.retireCourse(revision, "Not needed yet");
		publish(revision);
		Context.clearSession();
		assertTrue(service.getCourseByUuid(course.getUuid()).isOpen());
		
		revision = service.getCourseByUuid(revision.getUuid());
		revision.setRetired(false);
		revision.setRetireReason(null);
		service.unretireCourse(revision);
		Context.flushSession();
		Context.clearSession();
		assertFalse(service.getCourseByUuid(course.getUuid()).isOpen());
	}
	
	@Test
	public void purgeCourse_shouldOpenTheRevisionThatTheDeletedOneReplaced() {
		Course revision = publish(service.createRevision(course));
		Context.flushSession();
		Context.clearSession();
		
		service.purgeCourse(service.getCourseByUuid(revision.getUuid()));
		
		Context.flushSession();
		Context.clearSession();
		assertTrue(service.getCourseByUuid(course.getUuid()).isOpen());
	}
	
	@Test
	public void purgeCourse_shouldNotOpenAReplacedRevisionWhenADraftIsDeleted() {
		Course second = publish(service.createRevision(course));
		Course draft = service.createRevision(second);
		second.setPublished(false);
		service.saveCourse(second);
		Context.flushSession();
		Context.clearSession();
		
		service.purgeCourse(service.getCourseByUuid(draft.getUuid()));
		
		Context.flushSession();
		Context.clearSession();
		assertFalse(service.getCourseByUuid(course.getUuid()).isOpen());
	}
	
	@Test
	public void purgeCourse_shouldOpenTheReplacedRevisionThoughALaterDraftExists() {
		Course second = publish(service.createRevision(course));
		Course draft = service.createRevision(second);
		
		purge(second);
		
		assertTrue(reload(course).isOpen());
		assertFalse(reload(draft).getSuperseded());
	}
	
	@Test
	public void purgeCourse_shouldLetARetiredRevisionOpenOnceItIsRestored() {
		Course second = publish(service.createRevision(course));
		Course first = reload(course);
		first.setRetired(true);
		first.setRetireReason("Old");
		service.retireCourse(first, "Old");
		
		purge(second);
		
		first = reload(course);
		first.setRetired(false);
		first.setRetireReason(null);
		service.unretireCourse(first);
		assertTrue(reload(course).isOpen());
	}
	
	@Test
	public void purgeCourse_shouldNotTakeADraftForTheReplacedRevision() {
		Course draft = service.createRevision(course);
		draft.setRetired(true);
		draft.setRetireReason("Unused");
		service.retireCourse(draft, "Unused");
		Course third = publish(service.createRevision(course));
		
		purge(third);
		
		assertTrue(reload(course).isOpen());
	}
	
	@Test
	public void purgeCourse_shouldOpenOnlyTheLatestOfTheRevisionsPublishedBeforeTheDeletedOne() {
		Course second = service.createRevision(course);
		Course third = publish(service.createRevision(second));
		publish(reload(second));
		
		purge(third);
		
		assertFalse(reload(course).isOpen());
		assertTrue(reload(second).isOpen());
	}
	
	private void purge(Course revision) {
		service.purgeCourse(reload(revision));
	}
	
	/** Reads the course again, with what the database holds. */
	private Course reload(Course revision) {
		Context.flushSession();
		Context.clearSession();
		return service.getCourseByUuid(revision.getUuid());
	}
	
	@Test
	public void saveCourseModule_shouldRefuseToChangeTheModulesOfACourseThatStudentsTake() {
		CourseModule module = service.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000001");
		module.setRequired(false);
		assertThrows(TrainingRuleException.class, () -> service.saveCourseModule(module));
		assertThrows(TrainingRuleException.class, () -> service.voidCourseModule(module, "Removed"));
		course.setPassMark(80);
		assertThrows(TrainingRuleException.class, () -> service.saveCourse(course));
	}
	
	@Test
	public void saveCourse_shouldAcceptOtherChangesToACourseThatStudentsTake() {
		course.setValidMonths(24);
		course.setObjectives("{\"en\":\"Find a patient\"}");
		service.saveCourse(course);
		course.setObjectives("{\"fr\":\"Trouver un patient\"}");
		assertThrows(ValidationException.class, () -> service.saveCourse(course));
	}
	
	@Test
	public void searchCourses_shouldFindTheCoursesOfACategory() {
		CourseCategory nursing = saveCategory("Nursing");
		CourseCategory pharmacy = saveCategory("Pharmacy");
		course.getCategories().add(nursing);
		service.saveCourse(course);
		
		assertEquals(Arrays.asList(nursing, pharmacy), service.getCourseCategories());
		assertEquals(Collections.singletonList(course), service.searchCourses(null, nursing, false, false));
		assertEquals(Collections.emptyList(), service.searchCourses(null, pharmacy, false, false));
		Context.flushSession();
		Integer version = course.getVersion();
		service.deleteCourseCategory(nursing);
		Context.flushSession();
		// Which an author who has the course open saves with.
		assertEquals(version, course.getVersion());
		assertEquals(Collections.singletonList(pharmacy), service.getCourseCategories());
	}
	
	private CourseCategory saveCategory(String name) {
		CourseCategory category = new CourseCategory();
		category.setNames("{\"en\":\"" + name + "\"}");
		return service.saveCourseCategory(category);
	}
	
	@Test
	public void importCourse_shouldKeepTheObjectivesAudienceValidityAndCategories() throws Exception {
		CourseCategory nursing = saveCategory("Nursing");
		course.setValidMonths(24);
		course.setObjectives("{\"en\":\"Find a patient\"}");
		course.setAudience("{\"en\":\"Nurses\"}");
		course.setCategories(Collections.singleton(nursing));
		service.saveCourse(course);
		ByteArrayOutputStream archive = new ByteArrayOutputStream();
		service.exportCourse(course, archive);
		
		Course imported = service.importCourse(new ByteArrayInputStream(archive.toByteArray()), true);
		
		assertEquals(24, imported.getValidMonths());
		assertEquals("{\"en\":\"Find a patient\"}", imported.getObjectives());
		assertEquals("{\"en\":\"Nurses\"}", imported.getAudience());
		assertEquals(Collections.singleton(nursing), imported.getCategories());
		assertEquals(1, imported.getRevision());
	}
}
