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
import org.hibernate.FlushMode;
import org.hibernate.Query;
import org.hibernate.type.StandardBasicTypes;
import org.openmrs.User;
import org.openmrs.api.db.hibernate.DbSession;
import org.openmrs.api.db.hibernate.DbSessionFactory;
import org.openmrs.module.training.api.dao.TrainingCourseDao;
import org.openmrs.module.training.model.Course;
import org.openmrs.module.training.model.CourseEnrollment;
import org.openmrs.module.training.model.CourseFeedback;
import org.openmrs.module.training.model.CourseModule;
import org.openmrs.module.training.model.Exercise;
import org.openmrs.module.training.model.Lesson;

/**
 * Hibernate implementation of {@link TrainingCourseDao}.
 */
public class TrainingCourseDaoImpl implements TrainingCourseDao {
	
	private final DbSessionFactory sessionFactory;
	
	public TrainingCourseDaoImpl(DbSessionFactory sessionFactory) {
		this.sessionFactory = sessionFactory;
	}
	
	private DbSession getSession() {
		return sessionFactory.getCurrentSession();
	}
	
	@Override
	public Course getCourseByUuid(String uuid) {
		return (Course) getSession().createQuery("from Course where uuid = :uuid").setParameter("uuid", uuid).uniqueResult();
	}
	
	@Override
	@SuppressWarnings("unchecked")
	public List<Course> searchCourses(String query, boolean includeRetired, boolean publishedOnly, User enrolledUser) {
		String trimmedQuery = StringUtils.trimToEmpty(query);
		boolean hasQuery = !trimmedQuery.isEmpty();
		StringBuilder hql = new StringBuilder("select distinct c from Course c");
		List<String> conditions = new ArrayList<>();
		
		if (hasQuery) {
			hql.append(" left join c.names cn left join c.descriptions cd");
			conditions.add("((lower(cn.name) like :pattern" + LikePattern.ESCAPE + " and cn.voided = false)"
			        + " or (lower(cd.description) like :pattern" + LikePattern.ESCAPE + " and cd.voided = false))");
		}
		List<String> statusConditions = new ArrayList<>();
		if (!includeRetired) {
			statusConditions.add("c.retired = false");
		}
		if (publishedOnly) {
			statusConditions.add("c.published = true");
		}
		if (!statusConditions.isEmpty()) {
			String status = String.join(" and ", statusConditions);
			conditions.add(enrolledUser == null ? status
			        : "((" + status + ") or exists (select e.id from CourseEnrollment e"
			                + " where e.course = c and e.user = :user and e.voided = false))");
		}
		if (!conditions.isEmpty()) {
			hql.append(" where ").append(String.join(" and ", conditions));
		}
		hql.append(" order by c.dateCreated");
		
		Query courses = getSession().createQuery(hql.toString());
		if (hasQuery) {
			courses.setParameter("pattern", LikePattern.containing(trimmedQuery.toLowerCase(Locale.ROOT)));
		}
		if (enrolledUser != null && !statusConditions.isEmpty()) {
			courses.setParameter("user", enrolledUser);
		}
		return courses.list();
	}
	
	@Override
	public void lockCourse(Course course) {
		lockCourse(course, false);
	}
	
	@Override
	public void lockCourseForSave(Course course) {
		DbSession session = getSession();
		lockRows(session, course, false);
		RowLocks.raiseVersion(session, course);
		flushAndRefresh(session, course);
	}
	
	@Override
	public void lockCourseAndOpenEnrollments(Course course) {
		lockCourse(course, true);
	}
	
	@Override
	public Boolean lockCourseAndGetSavedRequired(CourseModule courseModule) {
		DbSession session = getSession();
		lockRows(session, courseModule.getCourse(), true);
		Boolean savedRequired = courseModule.getId() == null ? null
		        : (Boolean) session
		                .createSQLQuery("select required from training_course_module where course_module_id = :id")
		                .addScalar("required", StandardBasicTypes.BOOLEAN).setParameter("id", courseModule.getId())
		                .setHibernateFlushMode(FlushMode.MANUAL).uniqueResult();
		flushAndRefresh(session, courseModule.getCourse());
		return savedRequired;
	}
	
	private void lockCourse(Course course, boolean withOpenEnrollments) {
		DbSession session = getSession();
		lockRows(session, course, withOpenEnrollments);
		flushAndRefresh(session, course);
	}
	
	private static void lockRows(DbSession session, Course course, boolean withOpenEnrollments) {
		RowLocks.lockUsersAndAuthenticatedUser(session);
		RowLocks.lockCourse(session, course.getId());
		if (withOpenEnrollments) {
			RowLocks.lockOpenCourseEnrollments(session, course.getId());
		}
	}
	
	private static void flushAndRefresh(DbSession session, Course course) {
		// Refreshing discards changes that this transaction has not written yet.
		session.flush();
		session.refresh(course);
	}
	
	@Override
	public Course saveCourse(Course course) {
		getSession().saveOrUpdate(course);
		return course;
	}
	
	@Override
	public void deleteCourse(Course course) {
		for (Object module : getSession().createQuery("from CourseModule where course = :course")
		        .setParameter("course", course).list()) {
			getSession().delete(module);
		}
		getSession().delete(course);
	}
	
	@Override
	public CourseModule getCourseModuleByUuid(String uuid) {
		return (CourseModule) getSession().createQuery("from CourseModule where uuid = :uuid").setParameter("uuid", uuid)
		        .uniqueResult();
	}
	
	@Override
	@SuppressWarnings("unchecked")
	public List<CourseModule> getCourseModulesByCourse(Course course) {
		// Each module's lesson or exercise comes with it, which most callers read.
		return getSession()
		        .createQuery("select m from CourseModule m left join fetch m.lesson left join fetch m.exercise"
		                + " where m.course = :course and m.voided = false order by m.sortWeight, m.id")
		        .setParameter("course", course).list();
	}
	
	@Override
	public void refreshCourse(Course course) {
		getSession().refresh(course);
	}
	
	@Override
	public boolean hasCourseModules(Course course) {
		return !getSession().createSQLQuery(
		    "select course_module_id from training_course_module where course_id = :course and voided = :voided for update")
		        .setParameter("course", course.getId()).setParameter("voided", false).setHibernateFlushMode(FlushMode.MANUAL)
		        .list().isEmpty();
	}
	
	@Override
	public CourseModule saveCourseModule(CourseModule courseModule) {
		getSession().saveOrUpdate(courseModule);
		return courseModule;
	}
	
	@Override
	@SuppressWarnings("unchecked")
	public List<CourseModule> getCourseModulesByLesson(Lesson lesson) {
		return getSession().createQuery("from CourseModule where lesson = :lesson").setParameter("lesson", lesson).list();
	}
	
	@Override
	@SuppressWarnings("unchecked")
	public List<CourseModule> getCourseModulesByExercise(Exercise exercise) {
		return getSession().createQuery("from CourseModule where exercise = :exercise").setParameter("exercise", exercise)
		        .list();
	}
	
	@Override
	public void deleteCourseModule(CourseModule courseModule) {
		getSession().delete(courseModule);
	}
	
	@Override
	public CourseFeedback getCourseFeedbackByUuid(String uuid) {
		return (CourseFeedback) getSession().createQuery("from CourseFeedback where uuid = :uuid").setParameter("uuid", uuid)
		        .uniqueResult();
	}
	
	@Override
	public CourseFeedback getCourseFeedbackByEnrollment(CourseEnrollment enrollment) {
		return (CourseFeedback) getSession()
		        .createQuery("from CourseFeedback where enrollment = :enrollment and voided = false")
		        .setParameter("enrollment", enrollment).uniqueResult();
	}
	
	@Override
	@SuppressWarnings("unchecked")
	public List<CourseFeedback> getCourseFeedbacksByCourse(Course course) {
		return getSession()
		        .createQuery("from CourseFeedback f where f.enrollment.course = :course and f.voided = false"
		                + " and f.enrollment.test = false order by f.dateCreated desc")
		        .setParameter("course", course).list();
	}
	
	@Override
	public CourseFeedback saveCourseFeedback(CourseFeedback courseFeedback) {
		getSession().saveOrUpdate(courseFeedback);
		return courseFeedback;
	}
}
