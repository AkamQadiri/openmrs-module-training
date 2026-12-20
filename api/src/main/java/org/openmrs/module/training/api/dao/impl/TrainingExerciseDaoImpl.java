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
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import org.apache.commons.lang3.StringUtils;
import org.hibernate.Query;
import org.openmrs.Concept;
import org.openmrs.Form;
import org.openmrs.User;
import org.openmrs.api.ConceptNameType;
import org.openmrs.api.db.hibernate.DbSession;
import org.openmrs.api.db.hibernate.DbSessionFactory;
import org.openmrs.module.training.api.dao.TrainingExerciseDao;
import org.openmrs.module.training.model.Course;
import org.openmrs.module.training.model.CourseEnrollment;
import org.openmrs.module.training.model.Exercise;
import org.openmrs.module.training.model.ExerciseAttempt;
import org.openmrs.module.training.model.ExerciseType;

/**
 * Hibernate implementation of {@link TrainingExerciseDao}.
 */
public class TrainingExerciseDaoImpl implements TrainingExerciseDao {
	
	private final DbSessionFactory sessionFactory;
	
	public TrainingExerciseDaoImpl(DbSessionFactory sessionFactory) {
		this.sessionFactory = sessionFactory;
	}
	
	private DbSession getSession() {
		return sessionFactory.getCurrentSession();
	}
	
	@Override
	public Exercise getExerciseByUuid(String uuid) {
		return (Exercise) getSession().createQuery("from Exercise where uuid = :uuid").setParameter("uuid", uuid)
		        .uniqueResult();
	}
	
	@Override
	@SuppressWarnings("unchecked")
	public List<Exercise> searchExercises(String query, boolean includeRetired) {
		String trimmedQuery = StringUtils.trimToEmpty(query);
		List<String> conditions = new ArrayList<>();
		StringBuilder hql = new StringBuilder("select distinct e from Exercise e");
		if (!trimmedQuery.isEmpty()) {
			hql.append(" join e.names n");
			conditions.add("lower(n.name) like :pattern" + LikePattern.ESCAPE + " and n.voided = false");
		}
		if (!includeRetired) {
			conditions.add("e.retired = false");
		}
		if (!conditions.isEmpty()) {
			hql.append(" where ").append(String.join(" and ", conditions));
		}
		Query exercises = getSession().createQuery(hql.append(" order by e.dateCreated").toString());
		if (!trimmedQuery.isEmpty()) {
			exercises.setParameter("pattern", LikePattern.containing(trimmedQuery.toLowerCase(Locale.ROOT)));
		}
		return exercises.list();
	}
	
	@Override
	public boolean isExerciseAnswered(Exercise exercise) {
		return getSession()
		        .createQuery("select a.id from ExerciseAttempt a where a.exercise = :exercise and a.voided = false"
		                + " and a.correct is not null and a.enrollment.test = false and a.enrollment.voided = false")
		        .setParameter("exercise", exercise).setMaxResults(1).uniqueResult() != null;
	}
	
	@Override
	public Exercise saveExercise(Exercise exercise) {
		getSession().saveOrUpdate(exercise);
		return exercise;
	}
	
	@Override
	public void deleteExercise(Exercise exercise) {
		getSession().delete(exercise);
	}
	
	@Override
	public boolean hasExerciseAttempts(Exercise exercise) {
		return ((Number) getSession().createQuery("select count(*) from ExerciseAttempt where exercise = :exercise")
		        .setParameter("exercise", exercise).uniqueResult()).longValue() > 0;
	}
	
	@Override
	public ExerciseAttempt getExerciseAttemptByUuid(String uuid) {
		return (ExerciseAttempt) getSession().createQuery("from ExerciseAttempt where uuid = :uuid")
		        .setParameter("uuid", uuid).uniqueResult();
	}
	
	@Override
	@SuppressWarnings("unchecked")
	public List<ExerciseAttempt> getExerciseAttempts(CourseEnrollment enrollment, Exercise exercise) {
		String hql = "from ExerciseAttempt where voided = false and enrollment = :enrollment"
		        + (exercise != null ? " and exercise = :exercise" : "") + " order by dateStarted desc, attemptNumber desc";
		Query query = getSession().createQuery(hql).setParameter("enrollment", enrollment);
		if (exercise != null) {
			query.setParameter("exercise", exercise);
		}
		return query.list();
	}
	
	@Override
	@SuppressWarnings("unchecked")
	public List<ExerciseAttempt> getExerciseAttemptsInCourse(Course course) {
		return getSession()
		        .createQuery("from ExerciseAttempt a where a.voided = false and a.enrollment.voided = false"
		                + " and a.enrollment.test = false and a.enrollment.course = :course")
		        .setParameter("course", course).list();
	}
	
	@Override
	@SuppressWarnings("unchecked")
	public List<ExerciseAttempt> getGradedCreationAttempts(String namedUuid) {
		Query query = getSession()
		        .createQuery("from ExerciseAttempt a where a.exercise.exerciseType in (:types) and a.correct is not null"
		                + (namedUuid != null ? " and a.response like :pattern" : "") + " order by a.dateCompleted desc")
		        .setParameterList("types", Arrays.asList(ExerciseType.CONCEPT_CREATION, ExerciseType.FORM_CREATION));
		if (namedUuid != null) {
			query.setParameter("pattern", "%" + namedUuid + "%");
		}
		return query.list();
	}
	
	@Override
	@SuppressWarnings("unchecked")
	public List<Concept> getConceptsByUuids(Collection<String> uuids) {
		if (uuids.isEmpty()) {
			return Collections.emptyList();
		}
		return getSession().createQuery("from Concept c where c.uuid in (:uuids)").setParameterList("uuids", uuids).list();
	}
	
	@Override
	@SuppressWarnings("unchecked")
	public List<Form> getFormsByUuids(Collection<String> uuids) {
		if (uuids.isEmpty()) {
			return Collections.emptyList();
		}
		return getSession().createQuery("from Form f where f.uuid in (:uuids)").setParameterList("uuids", uuids).list();
	}
	
	@Override
	public void refreshExerciseAttempt(ExerciseAttempt attempt) {
		getSession().refresh(attempt);
	}
	
	@Override
	public int getHighestAttemptNumber(CourseEnrollment enrollment, Exercise exercise) {
		Integer highest = (Integer) getSession()
		        .createQuery("select max(attemptNumber) from ExerciseAttempt where enrollment = :enrollment"
		                + " and exercise = :exercise")
		        .setParameter("enrollment", enrollment).setParameter("exercise", exercise).uniqueResult();
		return highest != null ? highest : 0;
	}
	
	@Override
	public ExerciseAttempt saveExerciseAttempt(ExerciseAttempt attempt) {
		getSession().saveOrUpdate(attempt);
		return attempt;
	}
	
	@Override
	@SuppressWarnings("unchecked")
	public List<Concept> getConceptsByCreatorAndFullySpecifiedName(User creator, String name) {
		return getSession()
		        .createQuery("select distinct n.concept from ConceptName n where n.name = :name"
		                + " and n.conceptNameType = :type and n.voided = false and n.concept.creator = :creator"
		                + " and n.concept.retired = false")
		        .setParameter("name", name).setParameter("type", ConceptNameType.FULLY_SPECIFIED)
		        .setParameter("creator", creator).list();
	}
	
	@Override
	@SuppressWarnings("unchecked")
	public List<Form> getFormsByCreatorAndName(User creator, String name) {
		return getSession().createQuery("from Form where name = :name and creator = :creator and retired = false")
		        .setParameter("name", name).setParameter("creator", creator).list();
	}
}
