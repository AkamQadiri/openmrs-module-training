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
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openmrs.OpenmrsObject;
import org.openmrs.User;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.model.Course;
import org.openmrs.module.training.model.CourseEnrollment;
import org.openmrs.module.training.model.CourseFeedback;
import org.openmrs.test.jupiter.BaseModuleContextSensitiveTest;
import org.springframework.beans.factory.annotation.Autowired;

public class TrainingCourseDaoTest extends BaseModuleContextSensitiveTest {
	
	static final String DATASET = "org/openmrs/module/training/include/TrainingDaoTestDataset.xml";
	
	@Autowired
	private TrainingCourseDao dao;
	
	@Autowired
	private TrainingEnrollmentDao enrollmentDao;
	
	@BeforeEach
	public void setUp() {
		executeDataSet(DATASET);
	}
	
	static List<Integer> ids(List<? extends OpenmrsObject> objects) {
		return objects.stream().map(OpenmrsObject::getId).collect(Collectors.toList());
	}
	
	static List<Integer> ids(Integer... ids) {
		return Arrays.asList(ids);
	}
	
	@Test
	public void getCourseByUuid_shouldReturnTheMatchingCourse() {
		assertEquals(1, dao.getCourseByUuid("c0000000-0000-0000-0000-000000000001").getId());
	}
	
	@Test
	public void getCourseByUuid_shouldReturnNullWhenNoCourseMatches() {
		assertNull(dao.getCourseByUuid("no-such-uuid"));
	}
	
	@Test
	public void searchCourses_shouldReturnAllActiveCoursesForABlankQuery() {
		assertEquals(ids(2, 1), ids(dao.searchCourses(" ", null, false, false, null)));
	}
	
	@Test
	public void searchCourses_shouldMatchNamesIgnoringCase() {
		assertEquals(ids(2), ids(dao.searchCourses("DICTIONARY", null, false, false, null)));
	}
	
	@Test
	public void searchCourses_shouldIgnoreSpacesAroundTheQuery() {
		assertEquals(ids(2), ids(dao.searchCourses(" dictionary ", null, false, false, null)));
	}
	
	@Test
	public void searchCourses_shouldMatchDescriptions() {
		assertEquals(ids(1), ids(dao.searchCourses("basics", null, false, false, null)));
	}
	
	@Test
	public void searchCourses_shouldReturnEachCourseOnceWhenNameAndDescriptionBothMatch() {
		// "introduction" is in the name of course 1 and the description of course 2
		assertEquals(ids(2, 1), ids(dao.searchCourses("introduction", null, false, false, null)));
	}
	
	@Test
	public void searchCourses_shouldMatchWildcardCharactersLiterally() {
		assertEquals(ids(), ids(dao.searchCourses("_", null, true, false, null)));
		assertEquals(ids(), ids(dao.searchCourses("%", null, true, false, null)));
	}
	
	@Test
	public void searchCourses_shouldIgnoreVoidedNames() {
		assertEquals(ids(), ids(dao.searchCourses("pharmacy", null, false, false, null)));
	}
	
	@Test
	public void searchCourses_shouldIncludeRetiredCoursesWhenAsked() {
		assertEquals(ids(2, 1, 3), ids(dao.searchCourses("introduction", null, true, false, null)));
	}
	
	@Test
	public void searchCourses_shouldReturnOnlyPublishedCoursesWhenAsked() {
		assertEquals(ids(1), ids(dao.searchCourses(null, null, false, true, null)));
		assertEquals(ids(1, 3), ids(dao.searchCourses("introduction", null, true, true, null)));
	}
	
	@Test
	public void searchCourses_shouldAddTheCoursesTheUserIsEnrolledInToThePublishedOnes() {
		dao.getCourseByUuid("c0000000-0000-0000-0000-000000000001").setRetired(true);
		User enrolledInTheUnpublishedAndTheRetiredCourse = Context.getUserService().getUser(1);
		User withAVoidedEnrollmentInTheUnpublishedCourse = Context.getUserService().getUser(501);
		
		assertEquals(ids(), ids(dao.searchCourses(null, null, false, true, null)));
		assertEquals(ids(2, 1),
		    ids(dao.searchCourses(null, null, false, true, enrolledInTheUnpublishedAndTheRetiredCourse)));
		assertEquals(ids(1), ids(dao.searchCourses(null, null, false, true, withAVoidedEnrollmentInTheUnpublishedCourse)));
		assertEquals(ids(2),
		    ids(dao.searchCourses("dictionary", null, false, true, enrolledInTheUnpublishedAndTheRetiredCourse)));
	}
	
	@Test
	public void getCourseModuleByUuid_shouldReturnTheMatchingModule() {
		assertEquals(2, dao.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000002").getId());
	}
	
	@Test
	public void getCourseModulesByCourse_shouldExcludeVoidedModulesAndOrderBySortWeight() {
		Course course = dao.getCourseByUuid("c0000000-0000-0000-0000-000000000001");
		assertEquals(ids(2, 1), ids(dao.getCourseModulesByCourse(course)));
	}
	
	@Test
	public void getCourseFeedbackByEnrollment_shouldReturnTheFeedbackOfTheEnrollment() {
		CourseEnrollment enrollment = enrollmentDao.getCourseEnrollmentByUuid("n0000000-0000-0000-0000-000000000003");
		CourseFeedback feedback = dao.getCourseFeedbackByEnrollment(enrollment);
		assertEquals(2, feedback.getId());
	}
	
	@Test
	public void getCourseFeedbackByEnrollment_shouldIgnoreVoidedFeedback() {
		CourseEnrollment enrollment = enrollmentDao.getCourseEnrollmentByUuid("n0000000-0000-0000-0000-000000000002");
		assertNull(dao.getCourseFeedbackByEnrollment(enrollment));
	}
	
	@Test
	public void getCourseFeedbacksByCourse_shouldOrderNewestFirst() {
		Course course = dao.getCourseByUuid("c0000000-0000-0000-0000-000000000001");
		assertEquals(ids(2, 1), ids(dao.getCourseFeedbacksByCourse(course)));
	}
	
	@Test
	public void getCourseFeedbacksByCourse_shouldExcludeVoidedFeedback() {
		Course course = dao.getCourseByUuid("c0000000-0000-0000-0000-000000000002");
		assertEquals(ids(), ids(dao.getCourseFeedbacksByCourse(course)));
	}
}
