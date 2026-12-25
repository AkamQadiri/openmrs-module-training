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
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import org.apache.commons.lang3.StringUtils;
import org.hibernate.FlushMode;
import org.hibernate.Query;
import org.hibernate.type.StandardBasicTypes;
import org.openmrs.Concept;
import org.openmrs.Form;
import org.openmrs.Patient;
import org.openmrs.User;
import org.openmrs.api.context.Context;
import org.openmrs.api.ConceptNameType;
import org.openmrs.api.db.hibernate.DbSession;
import org.openmrs.api.db.hibernate.DbSessionFactory;
import org.openmrs.module.training.api.dao.AttemptRecord;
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
		boolean isNew = exercise.getId() == null;
		getSession().saveOrUpdate(exercise);
		if (!isNew) {
			RowLocks.raiseVersion(getSession(), exercise);
		}
		return exercise;
	}
	
	@Override
	public void saveRegrade(Exercise exercise, User regradedBy, Date dateRegraded) {
		DbSession session = getSession();
		session.createQuery("update Exercise set regradedBy = :regradedBy, dateRegraded = :dateRegraded where id = :id")
		        .setParameter("regradedBy", regradedBy).setParameter("dateRegraded", dateRegraded)
		        .setParameter("id", exercise.getId()).executeUpdate();
		session.refresh(exercise);
	}
	
	@Override
	public void deleteExercise(Exercise exercise) {
		getSession().delete(exercise);
	}
	
	@Override
	public ExerciseType getSavedExerciseType(Exercise exercise) {
		if (exercise.getId() == null) {
			return null;
		}
		Object type = getSession().createSQLQuery("select exercise_type from training_exercise where exercise_id = :id")
		        .setParameter("id", exercise.getId()).setHibernateFlushMode(FlushMode.MANUAL).uniqueResult();
		return type == null ? null : ExerciseType.valueOf(type.toString());
	}
	
	@Override
	public String getSavedContent(Exercise exercise) {
		if (exercise.getId() == null) {
			return null;
		}
		return (String) getSession().createSQLQuery("select content from training_exercise where exercise_id = :id")
		        .addScalar("content", StandardBasicTypes.TEXT).setParameter("id", exercise.getId())
		        .setHibernateFlushMode(FlushMode.MANUAL).uniqueResult();
	}
	
	@Override
	public boolean hasExerciseAttempts(Exercise exercise) {
		return ((Number) getSession().createQuery("select count(*) from ExerciseAttempt where exercise = :exercise")
		        .setParameter("exercise", exercise).uniqueResult()).longValue() > 0;
	}
	
	@Override
	public void voidExerciseAttempts(Exercise exercise, String reason) {
		getSession()
		        .createQuery("update ExerciseAttempt set voided = true, voidedBy = :voidedBy, dateVoided = :dateVoided,"
		                + " voidReason = :reason where exercise = :exercise and voided = false")
		        .setParameter("voidedBy", Context.getAuthenticatedUser()).setParameter("dateVoided", new Date())
		        .setParameter("reason", reason).setParameter("exercise", exercise).executeUpdate();
	}
	
	@Override
	public Date getDateLastVoided(CourseEnrollment enrollment, Exercise exercise) {
		return (Date) getSession()
		        .createQuery("select max(dateVoided) from ExerciseAttempt where enrollment = :enrollment"
		                + " and exercise = :exercise and voided = true")
		        .setParameter("enrollment", enrollment).setParameter("exercise", exercise).uniqueResult();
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
	public List<ExerciseAttempt> getGradedAttempts(Exercise exercise) {
		return getSession().createQuery("select a from ExerciseAttempt a join a.enrollment e where a.exercise = :exercise"
		        + " and a.voided = false and a.correct is not null and e.voided = false order by e.id, a.attemptNumber")
		        .setParameter("exercise", exercise).list();
	}
	
	@Override
	@SuppressWarnings("unchecked")
	public List<AttemptRecord> getGradedAttemptRecordsInCourse(Course course) {
		return getSession().createQuery("select new " + AttemptRecord.class.getName()
		        + "(e.id, a.exercise.id, a.attemptNumber, a.correct, a.dateStarted, a.dateCompleted, a.response, a.evaluation)"
		        + " from ExerciseAttempt a join a.enrollment e where a.voided = false and a.correct is not null"
		        + " and e.voided = false and e.test = false and e.course = :course").setParameter("course", course).list();
	}
	
	@Override
	@SuppressWarnings("unchecked")
	public List<ExerciseAttempt> getStudentMetadataAttempts(String uuid, String query, Integer startIndex, Integer limit) {
		Query attempts = createStudentMetadataQuery("select a", uuid, query, " order by a.dateCompleted desc, a.id desc");
		if (startIndex != null) {
			attempts.setFirstResult(startIndex);
		}
		if (limit != null) {
			attempts.setMaxResults(limit);
		}
		return attempts.list();
	}
	
	@Override
	public long getCountOfStudentMetadataAttempts(String query) {
		return ((Number) createStudentMetadataQuery("select count(a)", null, query, "").uniqueResult()).longValue();
	}
	
	/**
	 * Finds, for each concept or form a student created, the latest graded attempt that names it as
	 * that student's work. A student created one if they are its creator and it is no older than their
	 * enrollment. That leaves out one the student only named, such as a clinical concept named in a
	 * wrong answer, which course managers must not be able to retire. An attempt at a concept creation
	 * exercise names a concept, and one at a form creation exercise a form, so that a form attempt
	 * naming the uuid of a concept someone else created does not count.
	 */
	private Query createStudentMetadataQuery(String select, String uuid, String query, String orderBy) {
		StringBuilder hql = new StringBuilder(select).append(" from ExerciseAttempt a join a.enrollment e")
		        .append(" where a.metadataUuid is not null")
		        .append(" and a.id = (select max(b.id) from ExerciseAttempt b join b.enrollment be")
		        .append(" where b.metadataUuid = a.metadataUuid and b.correct is not null")
		        .append(" and (b.exercise.exerciseType = :conceptCreation")
		        .append(" and exists (select c.id from Concept c where c.uuid = b.metadataUuid")
		        .append(" and c.creator = be.user and c.dateCreated >= be.dateEnrolled)")
		        .append(" or b.exercise.exerciseType = :formCreation")
		        .append(" and exists (select f.id from Form f where f.uuid = b.metadataUuid")
		        .append(" and f.creator = be.user and f.dateCreated >= be.dateEnrolled)))");
		if (uuid != null) {
			hql.append(" and a.metadataUuid = :uuid");
		}
		String[] words = LikePattern.words(query);
		for (int i = 0; i < words.length; i++) {
			String word = ":word" + i + LikePattern.ESCAPE;
			hql.append(" and (exists (select n.id from ConceptName n where n.concept.uuid = a.metadataUuid")
			        .append(" and n.voided = false and lower(n.name) like ").append(word).append(")")
			        .append(" or exists (select f.id from Form f where f.uuid = a.metadataUuid and lower(f.name) like ")
			        .append(word).append(")")
			        .append(" or exists (select p.id from PersonName p where p.person = e.user.person and p.voided = false")
			        .append(" and (lower(p.givenName) like ").append(word).append(" or lower(p.middleName) like ")
			        .append(word).append(" or lower(p.familyName) like ").append(word).append("))")
			        .append(" or exists (select x.id from ExerciseName x where x.exercise = a.exercise and x.voided = false")
			        .append(" and lower(x.name) like ").append(word).append(")")
			        .append(" or exists (select k.id from CourseName k where k.course = e.course and k.voided = false")
			        .append(" and lower(k.name) like ").append(word).append("))");
		}
		Query attempts = getSession().createQuery(hql.append(orderBy).toString())
		        .setParameter("conceptCreation", ExerciseType.CONCEPT_CREATION)
		        .setParameter("formCreation", ExerciseType.FORM_CREATION);
		if (uuid != null) {
			attempts.setParameter("uuid", uuid);
		}
		for (int i = 0; i < words.length; i++) {
			attempts.setParameter("word" + i, LikePattern.containing(words[i]));
		}
		return attempts;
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
	public void lockExercise(Exercise exercise) {
		DbSession session = getSession();
		RowLocks.lockExercise(session, exercise.getId());
		session.refresh(exercise);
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
	
	@Override
	@SuppressWarnings("unchecked")
	public List<Patient> getPatientsByCreator(User creator, Date since) {
		return getSession()
		        .createQuery("from Patient p where p.voided = false and p.creator = :creator and p.dateCreated >= :since"
		                + " order by p.dateCreated desc, p.patientId desc")
		        .setParameter("creator", creator).setParameter("since", since).list();
	}
}
