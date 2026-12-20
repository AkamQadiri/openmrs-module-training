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

import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.hibernate.FlushMode;
import org.openmrs.User;
import org.openmrs.api.context.Context;
import org.openmrs.api.db.hibernate.DbSession;

/**
 * Locks rows until the transaction ends, in one order: users, then courses, then enrollments.
 * Saving a row reads the rows it names through its foreign keys, such as its creator's, and a
 * different order could deadlock. The rows are locked without loading them and without writing the
 * session's pending changes first: on MySQL the first plain read fixes what the transaction sees,
 * and a read or write before the lock would hide what the request it waited for committed, or take
 * locks out of order.
 */
final class RowLocks {
	
	private RowLocks() {
	}
	
	/**
	 * Locks the users' rows and the authenticated user's, whose row the transaction's saves read as
	 * their creator or changer, in order of id.
	 */
	static void lockUsersAndAuthenticatedUser(DbSession session, User... users) {
		List<Integer> ids = Stream.concat(Stream.of(users), Stream.of(Context.getAuthenticatedUser()))
		        .filter(Objects::nonNull).map(User::getUserId).distinct().sorted().collect(Collectors.toList());
		lock(session, "select user_id from users where user_id in (:ids) order by user_id for update", ids);
	}
	
	static void lockCourse(DbSession session, Integer courseId) {
		lock(session, "select course_id from training_course where course_id in (:ids) for update",
		    Collections.singletonList(courseId));
	}
	
	static void lockCourseEnrollment(DbSession session, Integer enrollmentId) {
		lock(session,
		    "select course_enrollment_id from training_course_enrollment where course_enrollment_id in (:ids) for update",
		    Collections.singletonList(enrollmentId));
	}
	
	private static void lock(DbSession session, String sql, List<Integer> ids) {
		session.createSQLQuery(sql).setParameterList("ids", ids).setHibernateFlushMode(FlushMode.MANUAL).list();
	}
}
