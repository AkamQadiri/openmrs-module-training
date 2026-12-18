/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.training.api.dao.impl;

import java.util.List;

import org.hibernate.LockMode;
import org.hibernate.LockOptions;
import org.hibernate.Query;
import org.openmrs.User;
import org.openmrs.api.db.hibernate.DbSession;
import org.openmrs.api.db.hibernate.DbSessionFactory;
import org.openmrs.module.training.api.dao.TrainingEnrollmentDao;
import org.openmrs.module.training.model.Course;
import org.openmrs.module.training.model.CourseEnrollment;
import org.openmrs.module.training.model.CourseModule;
import org.openmrs.module.training.model.ModuleProgress;

/**
 * Hibernate implementation of {@link TrainingEnrollmentDao}.
 */
public class TrainingEnrollmentDaoImpl implements TrainingEnrollmentDao {
	
	private final DbSessionFactory sessionFactory;
	
	public TrainingEnrollmentDaoImpl(DbSessionFactory sessionFactory) {
		this.sessionFactory = sessionFactory;
	}
	
	private DbSession getSession() {
		return sessionFactory.getCurrentSession();
	}
	
	@Override
	public CourseEnrollment getCourseEnrollmentByUuid(String uuid) {
		return (CourseEnrollment) getSession().createQuery("from CourseEnrollment where uuid = :uuid")
		        .setParameter("uuid", uuid).uniqueResult();
	}
	
	@Override
	@SuppressWarnings("unchecked")
	public List<CourseEnrollment> getCourseEnrollments(User user, Course course) {
		String hql = "from CourseEnrollment where voided = false" + (user != null ? " and user = :user" : "")
		        + (course != null ? " and course = :course" : "") + " order by dateEnrolled desc";
		Query query = getSession().createQuery(hql);
		if (user != null) {
			query.setParameter("user", user);
		}
		if (course != null) {
			query.setParameter("course", course);
		}
		return query.list();
	}
	
	@Override
	public CourseEnrollment saveCourseEnrollment(CourseEnrollment enrollment) {
		getSession().saveOrUpdate(enrollment);
		return enrollment;
	}
	
	@Override
	public boolean hasCourseEnrollments(Course course) {
		return count("select count(*) from CourseEnrollment where course = :course", "course", course) > 0;
	}
	
	@Override
	public void lockCourseEnrollment(CourseEnrollment enrollment) {
		DbSession session = getSession();
		// Refreshing discards changes that this transaction has not written yet.
		session.flush();
		session.refresh(enrollment, new LockOptions(LockMode.PESSIMISTIC_WRITE));
	}
	
	@Override
	public void lockUser(User user) {
		getSession().get(User.class, user.getUserId(), new LockOptions(LockMode.PESSIMISTIC_WRITE));
	}
	
	@Override
	public ModuleProgress getModuleProgressByUuid(String uuid) {
		return (ModuleProgress) getSession().createQuery("from ModuleProgress where uuid = :uuid").setParameter("uuid", uuid)
		        .uniqueResult();
	}
	
	@Override
	public ModuleProgress getModuleProgress(CourseEnrollment enrollment, CourseModule courseModule) {
		return (ModuleProgress) getSession()
		        .createQuery(
		            "from ModuleProgress where enrollment = :enrollment and courseModule = :courseModule and voided = false")
		        .setParameter("enrollment", enrollment).setParameter("courseModule", courseModule).uniqueResult();
	}
	
	@Override
	@SuppressWarnings("unchecked")
	public List<ModuleProgress> getModuleProgressByEnrollment(CourseEnrollment enrollment) {
		return getSession().createQuery("from ModuleProgress where enrollment = :enrollment and voided = false")
		        .setParameter("enrollment", enrollment).list();
	}
	
	@Override
	@SuppressWarnings("unchecked")
	public List<ModuleProgress> getModuleProgressInCourse(Course course) {
		return getSession().createQuery("from ModuleProgress p where p.voided = false and p.enrollment.voided = false"
		        + " and p.enrollment.course = :course").setParameter("course", course).list();
	}
	
	@Override
	public ModuleProgress saveModuleProgress(ModuleProgress moduleProgress) {
		getSession().saveOrUpdate(moduleProgress);
		return moduleProgress;
	}
	
	@Override
	public boolean isCourseModuleStarted(CourseModule courseModule) {
		return count("select count(*) from ModuleProgress where courseModule = :module", "module", courseModule) > 0
		        || count("select count(*) from CourseEnrollment where lastAccessedModule = :module", "module",
		            courseModule) > 0;
	}
	
	private long count(String hql, String parameter, Object value) {
		return ((Number) getSession().createQuery(hql).setParameter(parameter, value).uniqueResult()).longValue();
	}
}
