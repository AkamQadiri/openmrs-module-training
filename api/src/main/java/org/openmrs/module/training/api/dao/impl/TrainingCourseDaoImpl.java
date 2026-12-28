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
import java.util.Date;
import java.util.List;
import java.util.Locale;

import org.apache.commons.lang3.StringUtils;
import org.hibernate.FlushMode;
import org.hibernate.Query;
import org.hibernate.type.StandardBasicTypes;
import org.openmrs.User;
import org.openmrs.api.context.Context;
import org.openmrs.api.db.hibernate.DbSession;
import org.openmrs.api.db.hibernate.DbSessionFactory;
import org.openmrs.module.training.api.dao.TrainingCourseDao;
import org.openmrs.module.training.model.Course;
import org.openmrs.module.training.model.CourseCategory;
import org.openmrs.module.training.model.CourseEnrollment;
import org.openmrs.module.training.model.CourseFeedback;
import org.openmrs.module.training.model.CourseModule;
import org.openmrs.module.training.model.Exercise;
import org.openmrs.module.training.model.Lesson;

/**
 * Hibernate implementation of {@link TrainingCourseDao}.
 */
public class TrainingCourseDaoImpl implements TrainingCourseDao {
	
	private static final String IS_IN_EARLIER_REVISION = isInRevision("<");
	
	private static final String IS_IN_LATER_REVISION = isInRevision(">");
	
	private final DbSessionFactory sessionFactory;
	
	public TrainingCourseDaoImpl(DbSessionFactory sessionFactory) {
		this.sessionFactory = sessionFactory;
	}
	
	/**
	 * @return the condition that the user is enrolled in an earlier or later revision than the course
	 *         c, other than to try it out
	 */
	private static String isInRevision(String comparison) {
		return "exists (select r.id from CourseEnrollment r where r.user = :user and r.voided = false and r.test = false"
		        + " and r.course.seriesUuid = c.seriesUuid and r.course.revision " + comparison + " c.revision)";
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
	public List<Course> searchCourses(String query, CourseCategory category, boolean includeRetired, boolean publishedOnly,
	        User enrolledUser) {
		String trimmedQuery = StringUtils.trimToEmpty(query);
		boolean hasQuery = !trimmedQuery.isEmpty();
		StringBuilder hql = new StringBuilder("select distinct c from Course c");
		List<String> conditions = new ArrayList<>();
		
		if (hasQuery) {
			hql.append(" left join c.names cn left join c.descriptions cd");
			conditions.add("((lower(cn.name) like :pattern" + LikePattern.ESCAPE + " and cn.voided = false)"
			        + " or (lower(cd.description) like :pattern" + LikePattern.ESCAPE + " and cd.voided = false))");
		}
		if (category != null) {
			conditions.add(":category member of c.categories");
		}
		List<String> statusConditions = new ArrayList<>();
		if (!includeRetired) {
			statusConditions.add("c.retired = false and c.superseded = false");
		}
		if (publishedOnly) {
			statusConditions.add("c.published = true");
		}
		if (enrolledUser != null) {
			statusConditions.add("not " + IS_IN_EARLIER_REVISION);
		}
		if (!statusConditions.isEmpty()) {
			String status = String.join(" and ", statusConditions);
			conditions.add(enrolledUser == null ? status
			        : "((" + status + ") or (exists (select e.id from CourseEnrollment e"
			                + " where e.course = c and e.user = :user and e.voided = false) and not " + IS_IN_LATER_REVISION
			                + "))");
		}
		if (!conditions.isEmpty()) {
			hql.append(" where ").append(String.join(" and ", conditions));
		}
		hql.append(" order by c.dateCreated");
		
		Query courses = getSession().createQuery(hql.toString());
		if (hasQuery) {
			courses.setParameter("pattern", LikePattern.containing(trimmedQuery.toLowerCase(Locale.ROOT)));
		}
		if (category != null) {
			courses.setParameter("category", category);
		}
		if (enrolledUser != null) {
			courses.setParameter("user", enrolledUser);
		}
		return courses.list();
	}
	
	@Override
	public void lockCourse(Course course) {
		DbSession session = getSession();
		lockRows(session, course);
		flushAndRefresh(session, course);
	}
	
	private static void lockRows(DbSession session, Course course) {
		RowLocks.lockUsersAndAuthenticatedUser(session);
		RowLocks.lockCourse(session, course.getId());
	}
	
	@Override
	@SuppressWarnings("unchecked")
	public List<Course> getRevisions(String seriesUuid) {
		return getSession().createQuery("from Course where seriesUuid = :series order by revision")
		        .setParameter("series", seriesUuid).list();
	}
	
	@Override
	public Course getOpenRevision(String seriesUuid) {
		return (Course) getSession()
		        .createQuery(
		            "from Course where seriesUuid = :series and published = true and retired = false and superseded = false")
		        .setParameter("series", seriesUuid).uniqueResult();
	}
	
	/**
	 * Raises their versions and records the change too, so that a save of one made from before is
	 * refused, and says who changed it.
	 */
	@Override
	public void supersedeEarlierRevisions(Course course) {
		getSession()
		        .createQuery("update versioned Course set superseded = true, changedBy = :user, dateChanged = :now"
		                + " where seriesUuid = :series and revision < :revision and superseded = false")
		        .setParameter("series", course.getSeriesUuid()).setParameter("revision", course.getRevision())
		        .setParameter("user", Context.getAuthenticatedUser()).setParameter("now", new Date()).executeUpdate();
	}
	
	@Override
	public Integer lockCourseForSaveAndGetSavedPassMark(Course course) {
		DbSession session = getSession();
		lockRows(session, course);
		Integer savedPassMark = (Integer) session
		        .createSQLQuery("select pass_mark from training_course where course_id = :id")
		        .addScalar("pass_mark", StandardBasicTypes.INTEGER).setParameter("id", course.getId())
		        .setHibernateFlushMode(FlushMode.MANUAL).uniqueResult();
		RowLocks.recordChange(session, course);
		flushAndRefresh(session, course);
		return savedPassMark;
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
	
	@Override
	public CourseCategory getCourseCategoryByUuid(String uuid) {
		return (CourseCategory) getSession().createQuery("from CourseCategory where uuid = :uuid").setParameter("uuid", uuid)
		        .uniqueResult();
	}
	
	@Override
	@SuppressWarnings("unchecked")
	public List<CourseCategory> getCourseCategories() {
		return getSession().createQuery("from CourseCategory order by id").list();
	}
	
	@Override
	public CourseCategory saveCourseCategory(CourseCategory category) {
		getSession().saveOrUpdate(category);
		return category;
	}
	
	@Override
	@SuppressWarnings("unchecked")
	public void deleteCourseCategory(CourseCategory category) {
		List<Course> courses = getSession().createQuery("from Course c where :category member of c.categories")
		        .setParameter("category", category).list();
		courses.forEach(course -> course.getCategories().remove(category));
		getSession().delete(category);
	}
}
