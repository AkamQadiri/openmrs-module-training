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

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.apache.commons.lang3.StringUtils;
import org.hibernate.Query;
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
	public List<Lesson> searchLessons(String query, boolean includeRetired) {
		String trimmedQuery = StringUtils.trimToEmpty(query);
		List<String> conditions = new ArrayList<>();
		StringBuilder hql = new StringBuilder("select distinct l from Lesson l");
		if (!trimmedQuery.isEmpty()) {
			hql.append(" join l.names n");
			conditions.add("lower(n.name) like :pattern" + LikePattern.ESCAPE + " and n.voided = false");
		}
		if (!includeRetired) {
			conditions.add("l.retired = false");
		}
		if (!conditions.isEmpty()) {
			hql.append(" where ").append(String.join(" and ", conditions));
		}
		Query lessons = getSession().createQuery(hql.append(" order by l.dateCreated").toString());
		if (!trimmedQuery.isEmpty()) {
			lessons.setParameter("pattern", LikePattern.containing(trimmedQuery.toLowerCase(Locale.ROOT)));
		}
		return lessons.list();
	}
	
	@Override
	public Lesson saveLesson(Lesson lesson) {
		boolean isNew = lesson.getId() == null;
		getSession().saveOrUpdate(lesson);
		if (!isNew) {
			RowLocks.raiseVersion(getSession(), lesson);
		}
		return lesson;
	}
	
	@Override
	public void deleteLesson(Lesson lesson) {
		getSession().delete(lesson);
	}
}
