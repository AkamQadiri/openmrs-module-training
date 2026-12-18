/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.training.api.impl;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;

import org.openmrs.api.context.Context;
import org.openmrs.api.impl.BaseOpenmrsService;
import org.openmrs.module.training.api.TrainingCourseService;
import org.openmrs.module.training.api.TrainingRuleException;
import org.openmrs.module.training.api.dao.TrainingCourseDao;
import org.openmrs.module.training.api.dao.TrainingEnrollmentDao;
import org.openmrs.module.training.api.util.TrainingPrivilegeConstants;
import org.openmrs.module.training.api.validator.TrainingJsonSchemaValidator;
import org.openmrs.module.training.model.Course;
import org.openmrs.module.training.model.CourseEnrollment;
import org.openmrs.module.training.model.CourseFeedback;
import org.openmrs.module.training.model.CourseModule;
import org.openmrs.validator.ValidateUtil;
import org.springframework.transaction.annotation.Transactional;

/**
 * Default implementation of {@link TrainingCourseService}.
 */
@Transactional
public class TrainingCourseServiceImpl extends BaseOpenmrsService implements TrainingCourseService {
	
	private TrainingCourseDao dao;
	
	private TrainingEnrollmentDao enrollmentDao;
	
	private TrainingJsonSchemaValidator jsonSchemaValidator;
	
	public void setDao(TrainingCourseDao dao) {
		this.dao = dao;
	}
	
	public void setEnrollmentDao(TrainingEnrollmentDao enrollmentDao) {
		this.enrollmentDao = enrollmentDao;
	}
	
	public void setJsonSchemaValidator(TrainingJsonSchemaValidator jsonSchemaValidator) {
		this.jsonSchemaValidator = jsonSchemaValidator;
	}
	
	@Override
	@Transactional(readOnly = true)
	public Course getCourseByUuid(String uuid) {
		return dao.getCourseByUuid(uuid);
	}
	
	@Override
	@Transactional(readOnly = true)
	public List<Course> getAllCourses(boolean includeRetired) {
		return searchCourses(null, includeRetired, false);
	}
	
	@Override
	@Transactional(readOnly = true)
	public List<Course> searchCourses(String query, boolean includeRetired, boolean publishedOnly) {
		boolean seesEveryCourse = seesEveryCourse();
		return dao.searchCourses(query, includeRetired && seesEveryCourse, publishedOnly || !seesEveryCourse);
	}
	
	/**
	 * Students see only courses they can take; managers and analysts also see drafts and retired
	 * courses.
	 */
	private boolean seesEveryCourse() {
		return Context.hasPrivilege(TrainingPrivilegeConstants.MANAGE_COURSES)
		        || Context.hasPrivilege(TrainingPrivilegeConstants.VIEW_ANALYTICS);
	}
	
	@Override
	public Course saveCourse(Course course) {
		if (course.getId() != null) {
			course.setVersion(course.getVersion() + 1);
		}
		return dao.saveCourse(course);
	}
	
	@Override
	public Course retireCourse(Course course, String reason) {
		ValidateUtil.validate(course);
		return dao.saveCourse(course);
	}
	
	@Override
	public Course unretireCourse(Course course) {
		return dao.saveCourse(course);
	}
	
	@Override
	public void purgeCourse(Course course) {
		if (enrollmentDao.hasCourseEnrollments(course)) {
			throw new TrainingRuleException("training.course.purge.hasEnrollments");
		}
		dao.deleteCourse(course);
	}
	
	@Override
	@Transactional(readOnly = true)
	public void exportCourse(Course course, OutputStream out) throws IOException {
		CourseArchive.write(course, dao.getCourseModulesByCourse(course), out);
	}
	
	@Override
	public Course importCourse(InputStream in) {
		try {
			return CourseArchive.read(in, jsonSchemaValidator);
		}
		catch (IOException e) {
			// Mostly a ZIP file that is broken or not a ZIP file at all.
			throw new TrainingRuleException("training.course.archive.invalid",
			        e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage());
		}
	}
	
	@Override
	@Transactional(readOnly = true)
	public CourseModule getCourseModuleByUuid(String uuid) {
		return dao.getCourseModuleByUuid(uuid);
	}
	
	@Override
	@Transactional(readOnly = true)
	public List<CourseModule> getCourseModulesByCourse(Course course) {
		return dao.getCourseModulesByCourse(course);
	}
	
	@Override
	public CourseModule saveCourseModule(CourseModule courseModule) {
		return dao.saveCourseModule(courseModule);
	}
	
	@Override
	public CourseModule voidCourseModule(CourseModule courseModule, String reason) {
		ValidateUtil.validate(courseModule);
		return dao.saveCourseModule(courseModule);
	}
	
	@Override
	@Transactional(readOnly = true)
	public CourseFeedback getCourseFeedbackByUuid(String uuid) {
		CourseFeedback feedback = dao.getCourseFeedbackByUuid(uuid);
		if (feedback != null) {
			EnrollmentAccess.requireSelfOrAnalyst(feedback.getEnrollment().getUser());
		}
		return feedback;
	}
	
	@Override
	@Transactional(readOnly = true)
	public CourseFeedback getCourseFeedbackByEnrollment(CourseEnrollment enrollment) {
		EnrollmentAccess.requireSelfOrAnalyst(enrollment.getUser());
		return dao.getCourseFeedbackByEnrollment(enrollment);
	}
	
	@Override
	public CourseFeedback saveCourseFeedback(CourseFeedback courseFeedback) {
		CourseEnrollment enrollment = courseFeedback.getEnrollment();
		EnrollmentAccess.requireOwner(enrollment);
		enrollmentDao.lockCourseEnrollment(enrollment);
		
		if (enrollment.getDateCompleted() == null) {
			throw new TrainingRuleException("training.course.mustCompleteBeforeFeedback");
		}
		CourseFeedback existing = dao.getCourseFeedbackByEnrollment(enrollment);
		if (existing != null && !existing.equals(courseFeedback)) {
			throw new TrainingRuleException("training.course.feedback.alreadySubmitted");
		}
		return dao.saveCourseFeedback(courseFeedback);
	}
}
