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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.openmrs.module.training.api.dao.TrainingCourseDaoTest.DATASET;
import static org.openmrs.module.training.api.dao.TrainingCourseDaoTest.ids;

import java.util.Date;

import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openmrs.User;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.model.Course;
import org.openmrs.module.training.model.CourseEnrollment;
import org.openmrs.module.training.model.CourseModule;
import org.openmrs.test.jupiter.BaseModuleContextSensitiveTest;
import org.springframework.beans.factory.annotation.Autowired;

public class TrainingEnrollmentDaoTest extends BaseModuleContextSensitiveTest {
	
	@Autowired
	private TrainingEnrollmentDao dao;
	
	@Autowired
	private TrainingCourseDao courseDao;
	
	@BeforeEach
	public void setUp() {
		executeDataSet(DATASET);
	}
	
	private User user(int id) {
		return Context.getUserService().getUser(id);
	}
	
	@Test
	public void getCourseEnrollmentByUuid_shouldReturnTheMatchingEnrollment() {
		assertEquals(3, dao.getCourseEnrollmentByUuid("n0000000-0000-0000-0000-000000000003").getId());
	}
	
	@Test
	public void getCourseEnrollments_shouldFilterByUserAndCourse() {
		Course course = courseDao.getCourseByUuid("c0000000-0000-0000-0000-000000000001");
		assertEquals(ids(3), ids(dao.getCourseEnrollments(user(501), course)));
	}
	
	@Test
	public void getCourseEnrollments_shouldIgnoreVoidedEnrollments() {
		Course course = courseDao.getCourseByUuid("c0000000-0000-0000-0000-000000000002");
		assertEquals(ids(), ids(dao.getCourseEnrollments(user(501), course)));
	}
	
	@Test
	public void saveCourseEnrollment_shouldRejectASecondEnrollmentOfAUserInACourse() {
		CourseEnrollment enrollment = new CourseEnrollment();
		enrollment.setUser(user(501));
		enrollment.setCourse(courseDao.getCourseByUuid("c0000000-0000-0000-0000-000000000001"));
		enrollment.setDateEnrolled(new Date());
		enrollment.setCreator(user(1));
		enrollment.setDateCreated(new Date());
		
		assertThrows(ConstraintViolationException.class, () -> {
			dao.saveCourseEnrollment(enrollment);
			Context.flushSession();
		});
	}
	
	@Test
	public void getCourseEnrollments_shouldReturnAllCoursesOfAUserNewestFirst() {
		assertEquals(ids(2, 1), ids(dao.getCourseEnrollments(user(1), null)));
	}
	
	@Test
	public void getCourseEnrollments_shouldReturnAllUsersOfACourseNewestFirst() {
		Course course = courseDao.getCourseByUuid("c0000000-0000-0000-0000-000000000001");
		assertEquals(ids(3, 1), ids(dao.getCourseEnrollments(null, course)));
	}
	
	@Test
	public void getCourseEnrollments_shouldReturnOnlyThePageAskedFor() {
		Course course = courseDao.getCourseByUuid("c0000000-0000-0000-0000-000000000001");
		assertEquals(ids(3), ids(dao.getCourseEnrollments(null, course, null, 0, 1)));
		assertEquals(ids(1), ids(dao.getCourseEnrollments(null, course, null, 1, 1)));
		assertEquals(ids(), ids(dao.getCourseEnrollments(null, course, null, 2, 1)));
		assertEquals(2, dao.getCountOfCourseEnrollments(null, course, null));
	}
	
	@Test
	public void getCourseEnrollments_shouldFindStudentsByPartOfTheirUsernameOrNameIgnoringCase() {
		Course course = courseDao.getCourseByUuid("c0000000-0000-0000-0000-000000000001");
		assertEquals(ids(1), ids(dao.getCourseEnrollments(null, course, "ADM", null, null)));
		assertEquals(ids(3), ids(dao.getCourseEnrollments(null, course, "otter", null, null)));
		assertEquals(ids(3), ids(dao.getCourseEnrollments(null, course, " bruno  OTTERB ", null, null)));
		assertEquals(ids(), ids(dao.getCourseEnrollments(null, course, "super bruno", null, null)));
		assertEquals(1, dao.getCountOfCourseEnrollments(null, course, "otter"));
	}
	
	@Test
	public void getCourseEnrollments_shouldMatchWildcardCharactersLiterally() {
		Course course = courseDao.getCourseByUuid("c0000000-0000-0000-0000-000000000001");
		user(501).setUsername("b_otter%\\!");
		Context.flushSession();
		
		assertEquals(ids(3), ids(dao.getCourseEnrollments(null, course, "_", null, null)));
		assertEquals(ids(3), ids(dao.getCourseEnrollments(null, course, "%", null, null)));
		assertEquals(ids(3), ids(dao.getCourseEnrollments(null, course, "\\", null, null)));
		assertEquals(ids(3), ids(dao.getCourseEnrollments(null, course, "!", null, null)));
		assertEquals(ids(3), ids(dao.getCourseEnrollments(null, course, "b_o", null, null)));
		assertEquals(ids(), ids(dao.getCourseEnrollments(null, course, "a_m", null, null)));
	}
	
	@Test
	public void getModuleProgressByUuid_shouldReturnTheMatchingProgress() {
		assertEquals(2, dao.getModuleProgressByUuid("p0000000-0000-0000-0000-000000000002").getId());
	}
	
	@Test
	public void getModuleProgress_shouldReturnTheProgressOfTheEnrollmentInTheModule() {
		CourseEnrollment enrollment = dao.getCourseEnrollmentByUuid("n0000000-0000-0000-0000-000000000001");
		CourseModule module = courseDao.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000002");
		assertEquals(2, dao.getModuleProgress(enrollment, module).getId());
	}
	
	@Test
	public void getModuleProgress_shouldIgnoreVoidedProgress() {
		CourseEnrollment enrollment = dao.getCourseEnrollmentByUuid("n0000000-0000-0000-0000-000000000001");
		CourseModule module = courseDao.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000003");
		assertNull(dao.getModuleProgress(enrollment, module));
	}
	
	@Test
	public void getModuleProgressByEnrollment_shouldExcludeVoidedProgress() {
		CourseEnrollment enrollment = dao.getCourseEnrollmentByUuid("n0000000-0000-0000-0000-000000000001");
		assertEquals(2, dao.getModuleProgressByEnrollment(enrollment).size());
	}
}
