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

import org.openmrs.api.db.hibernate.DbSession;
import org.openmrs.api.db.hibernate.DbSessionFactory;
import org.openmrs.module.training.api.dao.TrainingLessonDao;
import org.openmrs.module.training.model.Lesson;

/**
 * Hibernate implementation of {@link TrainingLessonDao}.
 */
public class TrainingLessonDaoImpl implements TrainingLessonDao {
	
	private final DbSessionFactory sessionFactory;
	
	public TrainingLessonDaoImpl(DbSessionFactory sessionFactory) {
		this.sessionFactory = sessionFactory;
	}
	
	private DbSession getSession() {
		return sessionFactory.getCurrentSession();
	}
	
	@Override
	public Lesson getLessonByUuid(String uuid) {
		return (Lesson) getSession().createQuery("from Lesson where uuid = :uuid").setParameter("uuid", uuid).uniqueResult();
	}
	
	@Override
	@SuppressWarnings("unchecked")
	public List<Lesson> getAllLessons(boolean includeRetired) {
		String hql = "from Lesson" + (includeRetired ? "" : " where retired = false") + " order by dateCreated";
		return getSession().createQuery(hql).list();
	}
	
	@Override
	public Lesson saveLesson(Lesson lesson) {
		getSession().saveOrUpdate(lesson);
		return lesson;
	}
	
	@Override
	public void deleteLesson(Lesson lesson) {
		getSession().delete(lesson);
	}
}
