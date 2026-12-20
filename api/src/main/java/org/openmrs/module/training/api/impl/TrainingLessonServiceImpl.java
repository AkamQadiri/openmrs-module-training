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

import java.util.List;

import org.openmrs.api.impl.BaseOpenmrsService;
import org.openmrs.module.training.api.TrainingLessonService;
import org.openmrs.module.training.api.TrainingRuleException;
import org.openmrs.module.training.api.dao.TrainingCourseDao;
import org.openmrs.module.training.api.dao.TrainingEnrollmentDao;
import org.openmrs.module.training.api.dao.TrainingLessonDao;
import org.openmrs.module.training.model.CourseModule;
import org.openmrs.module.training.model.Lesson;
import org.openmrs.validator.ValidateUtil;
import org.springframework.transaction.annotation.Transactional;

/**
 * Default implementation of {@link TrainingLessonService}.
 */
@Transactional
public class TrainingLessonServiceImpl extends BaseOpenmrsService implements TrainingLessonService {
	
	private TrainingLessonDao dao;
	
	private TrainingCourseDao courseDao;
	
	private TrainingEnrollmentDao enrollmentDao;
	
	public void setDao(TrainingLessonDao dao) {
		this.dao = dao;
	}
	
	public void setCourseDao(TrainingCourseDao courseDao) {
		this.courseDao = courseDao;
	}
	
	public void setEnrollmentDao(TrainingEnrollmentDao enrollmentDao) {
		this.enrollmentDao = enrollmentDao;
	}
	
	@Override
	@Transactional(readOnly = true)
	public Lesson getLessonByUuid(String uuid) {
		return dao.getLessonByUuid(uuid);
	}
	
	@Override
	@Transactional(readOnly = true)
	public List<Lesson> searchLessons(String query, boolean includeRetired) {
		return dao.searchLessons(query, includeRetired);
	}
	
	@Override
	public Lesson saveLesson(Lesson lesson) {
		return dao.saveLesson(lesson);
	}
	
	@Override
	public Lesson retireLesson(Lesson lesson, String reason) {
		ValidateUtil.validate(lesson);
		return dao.saveLesson(lesson);
	}
	
	@Override
	public Lesson unretireLesson(Lesson lesson) {
		return dao.saveLesson(lesson);
	}
	
	@Override
	public void purgeLesson(Lesson lesson) {
		List<CourseModule> modules = courseDao.getCourseModulesByLesson(lesson);
		for (CourseModule module : modules) {
			if (!module.getVoided() || enrollmentDao.isCourseModuleStarted(module)) {
				throw new TrainingRuleException("training.lesson.purge.inUse");
			}
		}
		modules.forEach(courseDao::deleteCourseModule);
		dao.deleteLesson(lesson);
	}
}
