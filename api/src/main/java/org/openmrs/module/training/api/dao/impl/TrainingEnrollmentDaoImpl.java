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

import java.util.Date;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import org.apache.commons.lang3.StringUtils;
import org.hibernate.FlushMode;
import org.hibernate.Query;
import org.openmrs.Role;
import org.openmrs.User;
import org.openmrs.api.db.hibernate.DbSession;
import org.openmrs.api.db.hibernate.DbSessionFactory;
import org.openmrs.module.training.api.dao.TrainingEnrollmentDao;
import org.openmrs.module.training.model.Course;
import org.openmrs.module.training.model.CourseEnrollment;
import org.openmrs.module.training.model.CourseModule;
import org.openmrs.module.training.model.EnrollmentStatus;
import org.openmrs.module.training.model.ModuleProgress;

/**
 * Hibernate implementation of {@link TrainingEnrollmentDao}.
 */
public class TrainingEnrollmentDaoImpl implements TrainingEnrollmentDao {
	
	/** Keep in step with {@link CourseEnrollment#isNotStarted()}. */
	private static final Map<EnrollmentStatus, String> STATUS_CONDITIONS = new EnumMap<>(EnrollmentStatus.class);
	
	static {
		STATUS_CONDITIONS.put(EnrollmentStatus.NOT_STARTED, " and e.dateCompleted is null and e.lastAccessedModule is null");
		STATUS_CONDITIONS.put(EnrollmentStatus.IN_PROGRESS,
		    " and e.dateCompleted is null and e.lastAccessedModule is not null");
		STATUS_CONDITIONS.put(EnrollmentStatus.COMPLETED, " and e.dateCompleted is not null");
		STATUS_CONDITIONS.put(EnrollmentStatus.OVERDUE, " and e.dateCompleted is null and e.dateDue < :now");
	}
	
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
	public List<CourseEnrollment> getCourseEnrollments(User user, Course course) {
		return getCourseEnrollments(user, course, null, null, null);
	}
	
	@Override
	@SuppressWarnings("unchecked")
	public List<CourseEnrollment> getCourseEnrollments(User user, Course course, String query, Integer startIndex,
	        Integer limit) {
		Query enrollments = createEnrollmentQuery("select e", user, course, query, null,
		    " order by e.dateEnrolled desc, e.id desc");
		if (startIndex != null) {
			enrollments.setFirstResult(startIndex);
		}
		if (limit != null) {
			enrollments.setMaxResults(limit);
		}
		return enrollments.list();
	}
	
	@Override
	public long getCountOfCourseEnrollments(User user, Course course, String query) {
		return ((Number) createEnrollmentQuery("select count(e)", user, course, query, null, "").uniqueResult()).longValue();
	}
	
	@Override
	@SuppressWarnings("unchecked")
	public List<CourseEnrollment> getAssignedEnrollments(Course course, Role role, EnrollmentStatus status, String query,
	        Integer startIndex, Integer limit) {
		Query enrollments = createEnrollmentQuery("select e", null, course, query, new AssignedFilter(role, status),
		    " order by case when e.dateDue is null then 1 else 0 end, e.dateDue, e.id");
		if (startIndex != null) {
			enrollments.setFirstResult(startIndex);
		}
		if (limit != null) {
			enrollments.setMaxResults(limit);
		}
		return enrollments.list();
	}
	
	@Override
	public long getCountOfAssignedEnrollments(Course course, Role role, EnrollmentStatus status, String query) {
		return ((Number) createEnrollmentQuery("select count(e)", null, course, query, new AssignedFilter(role, status), "")
		        .uniqueResult()).longValue();
	}
	
	/** Narrows a search to assigned enrollments, optionally of students with a role and in a status. */
	private static final class AssignedFilter {
		
		private final Role role;
		
		private final EnrollmentStatus status;
		
		private AssignedFilter(Role role, EnrollmentStatus status) {
			this.role = role;
			this.status = status;
		}
	}
	
	/**
	 * @param assigned narrows the search to assigned enrollments, or null for all enrollments
	 */
	private Query createEnrollmentQuery(String select, User user, Course course, String query, AssignedFilter assigned,
	        String orderBy) {
		StringBuilder hql = new StringBuilder(select).append(" from CourseEnrollment e where e.voided = false");
		if (user != null) {
			hql.append(" and e.user = :user");
		} else {
			hql.append(" and e.test = false");
		}
		if (course != null) {
			hql.append(" and e.course = :course");
		}
		if (assigned != null) {
			hql.append(" and e.assignedBy is not null and e.course.retired = false");
			if (assigned.role != null) {
				hql.append(" and :role member of e.user.roles");
			}
			if (assigned.status != null) {
				hql.append(STATUS_CONDITIONS.get(assigned.status));
			}
		}
		String[] words = StringUtils.split(StringUtils.defaultString(query).toLowerCase(Locale.ROOT));
		for (int i = 0; i < words.length; i++) {
			String word = ":word" + i + LikePattern.ESCAPE;
			hql.append(" and (lower(e.user.username) like ").append(word)
			        .append(" or exists (select n from PersonName n where n.person = e.user.person and n.voided = false")
			        .append(" and (lower(n.givenName) like ").append(word).append(" or lower(n.middleName) like ")
			        .append(word).append(" or lower(n.familyName) like ").append(word).append(")))");
		}
		Query enrollments = getSession().createQuery(hql.append(orderBy).toString());
		if (user != null) {
			enrollments.setParameter("user", user);
		}
		if (course != null) {
			enrollments.setParameter("course", course);
		}
		for (int i = 0; i < words.length; i++) {
			enrollments.setParameter("word" + i, LikePattern.containing(words[i]));
		}
		if (assigned != null && assigned.role != null) {
			enrollments.setParameter("role", assigned.role);
		}
		if (assigned != null && assigned.status == EnrollmentStatus.OVERDUE) {
			enrollments.setParameter("now", new Date());
		}
		return enrollments;
	}
	
	@Override
	public CourseEnrollment saveCourseEnrollment(CourseEnrollment enrollment) {
		getSession().saveOrUpdate(enrollment);
		return enrollment;
	}
	
	@Override
	public boolean hasCourseEnrollments(Course course) {
		return count("select count(*) from CourseEnrollment where course = :course and test = false", "course", course) > 0;
	}
	
	@Override
	@SuppressWarnings("unchecked")
	public void deleteTestEnrollments(Course course) {
		// Ids first, since MariaDB runs a delete with a subquery as a scan that locks every row of the table.
		// Locked before their attempts and progress, in the order used everywhere else.
		List<Number> lockedIds = getSession().createSQLQuery(
		    "select course_enrollment_id from training_course_enrollment where course_id = :course and test = :test for update")
		        .setParameter("course", course.getId()).setParameter("test", true).setHibernateFlushMode(FlushMode.MANUAL)
		        .list();
		List<Integer> ids = lockedIds.stream().map(Number::intValue).collect(Collectors.toList());
		if (ids.isEmpty()) {
			return;
		}
		getSession().createQuery("delete from ExerciseAttempt where enrollment.id in (:ids)").setParameterList("ids", ids)
		        .executeUpdate();
		getSession().createQuery("delete from ModuleProgress where enrollment.id in (:ids)").setParameterList("ids", ids)
		        .executeUpdate();
		getSession().createQuery("delete from CourseFeedback where enrollment.id in (:ids)").setParameterList("ids", ids)
		        .executeUpdate();
		getSession().createQuery("delete from CourseEnrollment where id in (:ids)").setParameterList("ids", ids)
		        .executeUpdate();
	}
	
	@Override
	public void lockCourseEnrollment(CourseEnrollment enrollment) {
		DbSession session = getSession();
		RowLocks.lockUsersAndAuthenticatedUser(session, enrollment.getUser());
		RowLocks.lockCourseEnrollment(session, enrollment.getId());
		// Refreshing discards changes that this transaction has not written yet.
		session.flush();
		session.refresh(enrollment);
	}
	
	@Override
	public void lockUsers(User... users) {
		RowLocks.lockUsersAndAuthenticatedUser(getSession(), users);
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
		return getSession()
		        .createQuery("from ModuleProgress p where p.voided = false and p.enrollment.voided = false"
		                + " and p.enrollment.test = false and p.enrollment.course = :course")
		        .setParameter("course", course).list();
	}
	
	@Override
	public ModuleProgress saveModuleProgress(ModuleProgress moduleProgress) {
		getSession().saveOrUpdate(moduleProgress);
		return moduleProgress;
	}
	
	@Override
	public void deleteModuleProgress(ModuleProgress moduleProgress) {
		getSession().delete(moduleProgress);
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
