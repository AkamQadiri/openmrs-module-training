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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.hibernate.FlushMode;
import org.hibernate.Query;
import org.openmrs.Location;
import org.openmrs.Role;
import org.openmrs.User;
import org.openmrs.api.db.hibernate.DbSession;
import org.openmrs.api.db.hibernate.DbSessionFactory;
import org.openmrs.module.training.api.AssignedEnrollmentCriteria;
import org.openmrs.module.training.api.dao.EnrollmentTotals;
import org.openmrs.module.training.api.dao.ModuleTotals;
import org.openmrs.module.training.api.dao.TrainingEnrollmentDao;
import org.openmrs.module.training.model.Course;
import org.openmrs.module.training.model.CourseCompletion;
import org.openmrs.module.training.model.CourseEnrollment;
import org.openmrs.module.training.model.CourseModule;
import org.openmrs.module.training.model.EnrollmentStatus;
import org.openmrs.module.training.model.ModuleProgress;
import org.openmrs.util.OpenmrsConstants;

/**
 * Hibernate implementation of {@link TrainingEnrollmentDao}.
 */
public class TrainingEnrollmentDaoImpl implements TrainingEnrollmentDao {
	
	/**
	 * Leaves out an enrollment whose student has moved on to a later revision of the course, such as to
	 * take it again before the certificate expires.
	 */
	private static final String IS_LATEST_REVISION = "not exists (select r.id from CourseEnrollment r where r.user = e.user"
	        + " and r.voided = false and r.test = false and r.course.seriesUuid = e.course.seriesUuid"
	        + " and r.course.revision > e.course.revision)";
	
	/**
	 * Goes after "from User u": the users whose default location, saved as an id or a uuid, is one of
	 * the :locations.
	 */
	private static final String JOIN_WHERE_DEFAULT_LOCATION = " join u.userProperties p where index(p) = '"
	        + OpenmrsConstants.USER_PROPERTY_DEFAULT_LOCATION + "' and p in (:locations)";
	
	/** Keep in step with {@link CourseEnrollment#isCompletedLate()}. */
	private static final String COMPLETED_LATE = "e.dateDue is not null and cast(e.dateCompleted as date) > e.dateDue";
	
	/** Keep in step with {@link CourseEnrollment#isNotStarted()}. */
	private static final Map<EnrollmentStatus, String> STATUS_CONDITIONS = new EnumMap<>(EnrollmentStatus.class);
	
	static {
		String notOverdue = " and (e.dateDue is null or e.dateDue >= :today)";
		STATUS_CONDITIONS.put(EnrollmentStatus.NOT_STARTED,
		    " and e.dateCompleted is null and e.lastAccessedModule is null" + notOverdue);
		STATUS_CONDITIONS.put(EnrollmentStatus.IN_PROGRESS,
		    " and e.dateCompleted is null and e.lastAccessedModule is not null" + notOverdue);
		STATUS_CONDITIONS.put(EnrollmentStatus.COMPLETED,
		    " and e.dateCompleted is not null and e.revoked = false and (e.passed is null or e.passed = true)");
		STATUS_CONDITIONS.put(EnrollmentStatus.NOT_PASSED,
		    " and e.dateCompleted is not null and (e.passed = false or e.revoked = true)");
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
		Map<String, Object> parameters = new HashMap<>();
		if (user != null) {
			hql.append(" and e.user = :user");
			parameters.put("user", user);
		} else {
			hql.append(" and e.test = false");
		}
		if (course != null && assigned != null) {
			hql.append(" and e.course.seriesUuid = :series");
			parameters.put("series", course.getSeriesUuid());
		} else if (course != null) {
			hql.append(" and e.course = :course");
			parameters.put("course", course);
		}
		if (assigned != null) {
			appendAssignedConditions(hql, parameters, assigned, status);
		}
		String[] words = LikePattern.words(query);
		for (int i = 0; i < words.length; i++) {
			String word = ":word" + i + LikePattern.ESCAPE;
			hql.append(" and (lower(e.user.username) like ").append(word)
			        .append(" or exists (select n from PersonName n where n.person = e.user.person and n.voided = false")
			        .append(" and (lower(n.givenName) like ").append(word).append(" or lower(n.middleName) like ")
			        .append(word).append(" or lower(n.familyName) like ").append(word).append(")))");
			parameters.put("word" + i, LikePattern.containing(words[i]));
		}
		if (hql.indexOf(":today") >= 0) {
			parameters.put("today", LocalDate.now());
		}
		Query enrollments = getSession().createQuery(hql.append(orderBy).toString());
		parameters.forEach((name, value) -> {
			if (value instanceof Collection) {
				enrollments.setParameterList(name, (Collection<?>) value);
			} else {
				enrollments.setParameter(name, value);
			}
		});
		return enrollments;
	}
	
	private static void appendAssignedConditions(StringBuilder hql, Map<String, Object> parameters,
	        AssignedEnrollmentCriteria assigned, EnrollmentStatus status) {
		hql.append(" and e.assignedBy is not null and ").append(IS_LATEST_REVISION);
		if (assigned.getLocation() != null) {
			hql.append(" and e.user.userId in (select u.userId from User u").append(JOIN_WHERE_DEFAULT_LOCATION).append(")");
			parameters.put("locations", locationProperties(assigned.getLocation()));
		}
		if (assigned.isCompletedLate()) {
			hql.append(" and ").append(COMPLETED_LATE);
		}
		if (assigned.getRole() != null) {
			hql.append(" and :role member of e.user.roles");
			parameters.put("role", assigned.getRole());
		}
		if (status != null) {
			hql.append(STATUS_CONDITIONS.get(status));
		}
		if (assigned.getCompletedFrom() != null) {
			hql.append(" and e.dateCompleted >= :completedFrom");
			parameters.put("completedFrom", startOf(assigned.getCompletedFrom()));
		}
		if (hasUpperBound(assigned.getCompletedTo())) {
			hql.append(" and e.dateCompleted < :completedBefore");
			parameters.put("completedBefore", startOf(assigned.getCompletedTo().plusDays(1)));
		} else if (assigned.getCompletedTo() != null) {
			hql.append(" and e.dateCompleted is not null");
		}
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
		return (Role) getSession().get(Role.class, name);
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
	public List<CourseEnrollment> getCourseEnrollmentsInSeries(String seriesUuid, Collection<User> users) {
		return getSession()
		        .createQuery("from CourseEnrollment e where e.voided = false and e.course.seriesUuid = :series"
		                + " and e.user in (:users) order by e.course.revision desc")
		        .setParameter("series", seriesUuid).setParameterList("users", users).list();
	}
	
	@Override
	@SuppressWarnings("unchecked")
	public List<CourseEnrollment> getAssignedEnrollmentsExpiringBy(LocalDate day) {
		return getSession()
		        .createQuery("from CourseEnrollment e where e.voided = false and e.test = false and e.assignedBy is not null"
		                + " and e.dateCompleted is not null and e.revoked = false and e.dateExpires <= :day"
		                + " and e.user.retired = false and " + IS_LATEST_REVISION
		                + " and exists (select c.id from Course c where c.seriesUuid = e.course.seriesUuid"
		                + " and c.published = true and c.retired = false and c.superseded = false) order by e.id")
		        .setParameter("day", day).list();
	}
	
	@Override
	@SuppressWarnings("unchecked")
	public List<User> getUsersByDefaultLocation(Location location) {
		return getSession().createQuery("select u from User u" + JOIN_WHERE_DEFAULT_LOCATION + " and u.retired = false")
		        .setParameterList("locations", locationProperties(location)).list();
	}
	
	/**
	 * @return the ids, which core saves in a user's property, and the uuids, which O3 saves, of the
	 *         location and those below it
	 */
	private static List<String> locationProperties(Location location) {
		return Stream.concat(Stream.of(location), location.getDescendantLocations(true).stream())
		        .flatMap(each -> Stream.of(each.getUuid(), each.getLocationId().toString())).collect(Collectors.toList());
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
	public List<ModuleTotals> getModuleTotals(Course course) {
		return getSession().createQuery("select new " + ModuleTotals.class.getName()
		        + "(p.courseModule.id, count(p), sum(case when p.completed = true then 1 else 0 end))"
		        + " from ModuleProgress p join p.enrollment e"
		        + " where p.voided = false and e.voided = false and e.test = false and e.course = :course"
		        + " group by p.courseModule.id").setParameter("course", course).list();
	}
	
	@Override
	public EnrollmentTotals getEnrollmentTotals(Course course, LocalDate today) {
		return (EnrollmentTotals) getSession().createQuery("select new " + EnrollmentTotals.class.getName() + "(count(e),"
		        + " sum(case when e.dateCompleted is not null and e.revoked = false"
		        + " and (e.passed is null or e.passed = true) then 1 else 0 end),"
		        + " sum(case when e.dateCompleted is not null and (e.passed = false or e.revoked = true) then 1 else 0 end),"
		        + " sum(case when e.dateCompleted is null and e.lastAccessedModule is null then 1 else 0 end),"
		        + " sum(case when e.assignedBy is not null then 1 else 0 end),"
		        + " sum(case when e.dateCompleted is null and e.dateDue < :today then 1 else 0 end),"
		        + " sum(case when e.passed = true and e.revoked = false then 1 else 0 end), avg(e.score))"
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
	public void refreshCourseCompletion(CourseCompletion completion) {
		getSession().refresh(completion);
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
