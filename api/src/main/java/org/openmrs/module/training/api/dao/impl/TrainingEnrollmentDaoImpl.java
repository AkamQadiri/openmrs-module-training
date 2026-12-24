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

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import org.apache.commons.lang3.StringUtils;
import org.hibernate.FlushMode;
import org.hibernate.Query;
import org.hibernate.SQLQuery;
import org.openmrs.Role;
import org.openmrs.User;
import org.openmrs.api.db.hibernate.DbSession;
import org.openmrs.api.db.hibernate.DbSessionFactory;
import org.openmrs.module.training.api.AssignedEnrollmentCriteria;
import org.openmrs.module.training.api.dao.EnrollmentTotals;
import org.openmrs.module.training.api.dao.ProgressRecord;
import org.openmrs.module.training.api.dao.TrainingEnrollmentDao;
import org.openmrs.module.training.model.Course;
import org.openmrs.module.training.model.CourseCompletion;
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
		String notOverdue = " and (e.dateDue is null or e.dateDue >= :today)";
		STATUS_CONDITIONS.put(EnrollmentStatus.NOT_STARTED,
		    " and e.dateCompleted is null and e.lastAccessedModule is null" + notOverdue);
		STATUS_CONDITIONS.put(EnrollmentStatus.IN_PROGRESS,
		    " and e.dateCompleted is null and e.lastAccessedModule is not null" + notOverdue);
		STATUS_CONDITIONS.put(EnrollmentStatus.COMPLETED,
		    " and e.dateCompleted is not null and (e.passed is null or e.passed = true)");
		STATUS_CONDITIONS.put(EnrollmentStatus.NOT_PASSED, " and e.dateCompleted is not null and e.passed = false");
		STATUS_CONDITIONS.put(EnrollmentStatus.OVERDUE, " and e.dateCompleted is null and e.dateDue < :today");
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
		Query enrollments = createEnrollmentQuery("select e", user, course, query, null, null,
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
		return ((Number) createEnrollmentQuery("select count(e)", user, course, query, null, null, "").uniqueResult())
		        .longValue();
	}
	
	@Override
	@SuppressWarnings("unchecked")
	public List<CourseEnrollment> getAssignedEnrollments(AssignedEnrollmentCriteria criteria, EnrollmentStatus status,
	        Integer startIndex, Integer limit) {
		Query enrollments = createEnrollmentQuery("select e", null, criteria.getCourse(), criteria.getQuery(), criteria,
		    status, " order by case when e.dateDue is null then 1 else 0 end, e.dateDue, e.id");
		if (startIndex != null) {
			enrollments.setFirstResult(startIndex);
		}
		if (limit != null) {
			enrollments.setMaxResults(limit);
		}
		return enrollments.list();
	}
	
	@Override
	public long getCountOfAssignedEnrollments(AssignedEnrollmentCriteria criteria, EnrollmentStatus status) {
		return ((Number) createEnrollmentQuery("select count(e)", null, criteria.getCourse(), criteria.getQuery(), criteria,
		    status, "").uniqueResult()).longValue();
	}
	
	@Override
	public Map<EnrollmentStatus, Long> getCountsOfAssignedEnrollmentsByStatus(AssignedEnrollmentCriteria criteria) {
		StringBuilder select = new StringBuilder("select ");
		for (EnrollmentStatus status : EnrollmentStatus.values()) {
			select.append(status.ordinal() > 0 ? ", " : "").append("sum(case when e.id is not null")
			        .append(STATUS_CONDITIONS.get(status)).append(" then 1 else 0 end)");
		}
		Object[] sums = (Object[]) createEnrollmentQuery(select.toString(), null, criteria.getCourse(), criteria.getQuery(),
		    criteria, null, "").uniqueResult();
		Map<EnrollmentStatus, Long> counts = new EnumMap<>(EnrollmentStatus.class);
		for (EnrollmentStatus status : EnrollmentStatus.values()) {
			// A sum over no rows is null.
			Number sum = (Number) sums[status.ordinal()];
			counts.put(status, sum == null ? 0 : sum.longValue());
		}
		return counts;
	}
	
	/**
	 * @param assigned narrows the search to assigned enrollments that match it, or null for all
	 *            enrollments
	 * @param status where the student of an assigned enrollment stands, or null for all
	 */
	private Query createEnrollmentQuery(String select, User user, Course course, String query,
	        AssignedEnrollmentCriteria assigned, EnrollmentStatus status, String orderBy) {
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
			hql.append(" and e.assignedBy is not null");
			if (assigned.getRole() != null) {
				hql.append(" and :role member of e.user.roles");
			}
			if (status != null) {
				hql.append(STATUS_CONDITIONS.get(status));
			}
			if (assigned.getCompletedFrom() != null) {
				hql.append(" and e.dateCompleted >= :completedFrom");
			}
			if (hasUpperBound(assigned.getCompletedTo())) {
				hql.append(" and e.dateCompleted < :completedBefore");
			} else if (assigned.getCompletedTo() != null) {
				hql.append(" and e.dateCompleted is not null");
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
		if (assigned != null && assigned.getRole() != null) {
			enrollments.setParameter("role", assigned.getRole());
		}
		if (hql.indexOf(":today") >= 0) {
			enrollments.setParameter("today", LocalDate.now());
		}
		if (assigned != null && assigned.getCompletedFrom() != null) {
			enrollments.setParameter("completedFrom", startOf(assigned.getCompletedFrom()));
		}
		if (assigned != null && hasUpperBound(assigned.getCompletedTo())) {
			enrollments.setParameter("completedBefore", startOf(assigned.getCompletedTo().plusDays(1)));
		}
		return enrollments;
	}
	
	/**
	 * The day after the last day, which the query compares with, is past what databases store when the
	 * last day is the last of year 9999, before which everything was completed.
	 */
	private static boolean hasUpperBound(LocalDate completedTo) {
		return completedTo != null && completedTo.isBefore(LocalDate.of(9999, 12, 31));
	}
	
	private static Date startOf(LocalDate day) {
		return Date.from(day.atStartOfDay(ZoneId.systemDefault()).toInstant());
	}
	
	@Override
	@SuppressWarnings("unchecked")
	public List<Role> getRoles(Collection<String> excluded) {
		return getSession().createQuery("from Role r where r.role not in (:excluded) order by r.role")
		        .setParameterList("excluded", excluded).list();
	}
	
	@Override
	public Role getRole(String name) {
		return (Role) getSession().createQuery("from Role r where r.role = :name").setParameter("name", name).uniqueResult();
	}
	
	@Override
	public void updateProgressInCourse(Course course, List<CourseModule> countedModules) {
		DbSession session = getSession();
		// Writes the changes of this transaction first, which the statement would otherwise not see.
		session.flush();
		String progress = countedModules.isEmpty() ? "0"
		        : "(select floor(count(*) * 100 / :size) from training_module_progress p"
		                + " where p.course_enrollment_id = training_course_enrollment.course_enrollment_id"
		                + " and p.completed = true and p.voided = false and p.course_module_id in (:modules))";
		SQLQuery update = session.createSQLQuery("update training_course_enrollment set progress_percentage = " + progress
		        + " where course_id = :course and voided = false and date_completed is null");
		// Names the table it changes, which otherwise makes Hibernate clear its whole second-level cache.
		update.addSynchronizedEntityClass(CourseEnrollment.class).setParameter("course", course.getId());
		if (!countedModules.isEmpty()) {
			update.setParameter("size", countedModules.size()).setParameterList("modules",
			    countedModules.stream().map(CourseModule::getId).collect(Collectors.toList()));
		}
		update.executeUpdate();
	}
	
	@Override
	@SuppressWarnings("unchecked")
	public List<CourseEnrollment> getCourseEnrollmentsToComplete(Course course) {
		DbSession session = getSession();
		List<CourseEnrollment> enrollments = session
		        .createQuery("from CourseEnrollment e where e.course = :course and e.voided = false"
		                + " and e.dateCompleted is null and e.progressPercentage = 100")
		        .setParameter("course", course).list();
		// The update above leaves the enrollments that this session had already loaded as they were.
		enrollments.forEach(session::refresh);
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
		getSession().createQuery("delete from CourseCompletion where enrollment.id in (:ids)").setParameterList("ids", ids)
		        .executeUpdate();
		getSession().createQuery("delete from CourseEnrollment where id in (:ids)").setParameterList("ids", ids)
		        .executeUpdate();
	}
	
	@Override
	public void lockCourseEnrollment(CourseEnrollment enrollment) {
		lockCourseEnrollments(Collections.singletonList(enrollment));
	}
	
	@Override
	public void lockCourseEnrollments(List<CourseEnrollment> enrollments) {
		if (enrollments.isEmpty()) {
			return;
		}
		DbSession session = getSession();
		RowLocks.lockUsersAndAuthenticatedUser(session,
		    enrollments.stream().map(CourseEnrollment::getUser).toArray(User[]::new));
		RowLocks.lockCourseEnrollments(session,
		    enrollments.stream().map(CourseEnrollment::getId).collect(Collectors.toList()));
		// Refreshing discards changes that this transaction has not written yet.
		session.flush();
		enrollments.forEach(session::refresh);
	}
	
	@Override
	@SuppressWarnings("unchecked")
	public List<CourseEnrollment> getCourseEnrollments(Course course, Collection<User> users) {
		return getSession()
		        .createQuery("from CourseEnrollment e where e.voided = false and e.course = :course and e.user in (:users)")
		        .setParameter("course", course).setParameterList("users", users).list();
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
	public List<ModuleProgress> getOpenModuleProgressByModule(CourseModule courseModule) {
		return getSession()
		        .createQuery("from ModuleProgress p where p.courseModule = :courseModule and p.voided = false"
		                + " and p.enrollment.voided = false and p.enrollment.dateCompleted is null")
		        .setParameter("courseModule", courseModule).list();
	}
	
	@Override
	@SuppressWarnings("unchecked")
	public List<ProgressRecord> getProgressRecordsInCourse(Course course) {
		return getSession()
		        .createQuery("select new " + ProgressRecord.class.getName()
		                + "(e.id, p.courseModule.id, p.completed, p.dateStarted) from ModuleProgress p join p.enrollment e"
		                + " where p.voided = false and e.voided = false and e.test = false and e.course = :course")
		        .setParameter("course", course).list();
	}
	
	@Override
	public EnrollmentTotals getEnrollmentTotals(Course course, LocalDate today) {
		return (EnrollmentTotals) getSession().createQuery("select new " + EnrollmentTotals.class.getName() + "(count(e),"
		        + " sum(case when e.dateCompleted is not null and (e.passed is null or e.passed = true) then 1 else 0 end),"
		        + " sum(case when e.dateCompleted is not null and e.passed = false then 1 else 0 end),"
		        + " sum(case when e.dateCompleted is null and e.lastAccessedModule is null then 1 else 0 end),"
		        + " sum(case when e.assignedBy is not null then 1 else 0 end),"
		        + " sum(case when e.dateCompleted is null and e.dateDue < :today then 1 else 0 end),"
		        + " sum(case when e.passed = true then 1 else 0 end), avg(e.score))"
		        + " from CourseEnrollment e where e.voided = false and e.test = false and e.course = :course")
		        .setParameter("course", course).setParameter("today", today).uniqueResult();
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
	
	@Override
	public CourseCompletion saveCourseCompletion(CourseCompletion completion) {
		getSession().saveOrUpdate(completion);
		return completion;
	}
	
	@Override
	public CourseCompletion getCourseCompletionByUuid(String uuid) {
		return (CourseCompletion) getSession().createQuery("from CourseCompletion where uuid = :uuid")
		        .setParameter("uuid", uuid).uniqueResult();
	}
	
	@Override
	public CourseCompletion getCourseCompletionByVerificationCode(String verificationCode) {
		return (CourseCompletion) getSession()
		        .createQuery("from CourseCompletion c where c.verificationCode = :code and c.voided = false"
		                + " and c.enrollment.voided = false")
		        .setParameter("code", verificationCode).uniqueResult();
	}
	
	@Override
	@SuppressWarnings("unchecked")
	public List<CourseCompletion> getCourseCompletions(User user) {
		return getSession().createQuery("select c from CourseCompletion c join fetch c.enrollment e join fetch e.course"
		        + " where e.user = :user and c.voided = false and e.voided = false"
		        + " order by c.dateCompleted desc, c.id desc").setParameter("user", user).list();
	}
	
	@Override
	public CourseCompletion getLatestCourseCompletion(CourseEnrollment enrollment) {
		return (CourseCompletion) getSession()
		        .createQuery("from CourseCompletion where enrollment = :enrollment and voided = false"
		                + " order by dateCompleted desc, id desc")
		        .setParameter("enrollment", enrollment).setMaxResults(1).uniqueResult();
	}
}
