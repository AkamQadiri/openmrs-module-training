/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.training.api.impl;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

import org.openmrs.User;
import org.openmrs.api.context.Context;
import org.openmrs.api.impl.BaseOpenmrsService;
import org.openmrs.module.training.api.TrainingCourseService;
import org.openmrs.module.training.api.TrainingEnrollmentService;
import org.openmrs.module.training.api.TrainingRuleException;
import org.openmrs.module.training.api.dao.TrainingCourseDao;
import org.openmrs.module.training.api.dao.TrainingEnrollmentDao;
import org.openmrs.module.training.api.util.TrainingPrivilegeConstants;
import org.openmrs.module.training.api.validator.TrainingJsonSchemaValidator;
import org.openmrs.module.training.model.Course;
import org.openmrs.module.training.model.CourseEnrollment;
import org.openmrs.module.training.model.CourseFeedback;
import org.openmrs.module.training.model.CourseModule;
import org.openmrs.validator.ValidateUtil;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Default implementation of {@link TrainingCourseService}.
 */
@Transactional
public class TrainingCourseServiceImpl extends BaseOpenmrsService implements TrainingCourseService {
	
	private TrainingCourseDao dao;
	
	private TrainingEnrollmentDao enrollmentDao;
	
	private TrainingJsonSchemaValidator jsonSchemaValidator;
	
	public void setDao(TrainingCourseDao dao) {
		this.dao = dao;
	}
	
	public void setEnrollmentDao(TrainingEnrollmentDao enrollmentDao) {
		this.enrollmentDao = enrollmentDao;
	}
	
	public void setJsonSchemaValidator(TrainingJsonSchemaValidator jsonSchemaValidator) {
		this.jsonSchemaValidator = jsonSchemaValidator;
	}
	
	@Override
	@Transactional(readOnly = true)
	public Course getCourseByUuid(String uuid) {
		Course course = dao.getCourseByUuid(uuid);
		return course != null && canSee(course) ? course : null;
	}
	
	@Override
	@Transactional(readOnly = true)
	public List<Course> getAllCourses(boolean includeRetired) {
		return searchCourses(null, includeRetired, false);
	}
	
	@Override
	@Transactional(readOnly = true)
	public List<Course> searchCourses(String query, boolean includeRetired, boolean publishedOnly) {
		boolean seesEveryCourse = seesEveryCourse();
		boolean onlyCoursesToTake = publishedOnly || !seesEveryCourse;
		// A course the user is enrolled in stays theirs to finish after it is unpublished or retired.
		User enrolledUser = onlyCoursesToTake ? Context.getAuthenticatedUser() : null;
		return dao.searchCourses(query, includeRetired && seesEveryCourse, onlyCoursesToTake, enrolledUser);
	}
	
	/**
	 * Students see only courses they can take; managers and analysts also see drafts and retired
	 * courses.
	 */
	private boolean seesEveryCourse() {
		return Context.hasPrivilege(TrainingPrivilegeConstants.MANAGE_COURSES)
		        || Context.hasPrivilege(TrainingPrivilegeConstants.VIEW_ANALYTICS);
	}
	
	/**
	 * A student keeps access to an unpublished course they enrolled in, so that their enrollment still
	 * shows its course.
	 */
	private boolean canSee(Course course) {
		if (Boolean.TRUE.equals(course.getPublished()) || seesEveryCourse()) {
			return true;
		}
		// Without a user, the enrollment search would look at everyone's enrollments.
		User user = Context.getAuthenticatedUser();
		return user != null && !enrollmentDao.getCourseEnrollments(user, course).isEmpty();
	}
	
	@Override
	public Course saveCourse(Course course) {
		if (course.getId() != null) {
			dao.lockCourseForSave(course);
		}
		if (Boolean.TRUE.equals(course.getPublished()) && (course.getId() == null || !dao.hasCourseModules(course))) {
			throw new TrainingRuleException("training.course.publish.noModules");
		}
		return dao.saveCourse(course);
	}
	
	@Override
	public Course retireCourse(Course course, String reason) {
		ValidateUtil.validate(course);
		dao.lockCourse(course);
		return dao.saveCourse(course);
	}
	
	@Override
	public Course unretireCourse(Course course) {
		dao.lockCourse(course);
		return dao.saveCourse(course);
	}
	
	@Override
	public void purgeCourse(Course course) {
		// So that nobody tries the course out while its test enrollments are deleted.
		dao.lockCourse(course);
		if (enrollmentDao.hasCourseEnrollments(course)) {
			throw new TrainingRuleException("training.course.purge.hasEnrollments");
		}
		enrollmentDao.deleteTestEnrollments(course);
		dao.deleteCourse(course);
	}
	
	@Override
	public Course duplicateCourse(Course course) {
		// Before the copy's first insert, which reads the user's row: saving the modules locks that row later.
		enrollmentDao.lockUsers();
		return CourseArchive.copy(course, dao.getCourseModulesByCourse(course));
	}
	
	@Override
	@Transactional(readOnly = true)
	public void exportCourse(Course course, OutputStream out) throws IOException {
		CourseArchive.write(course, dao.getCourseModulesByCourse(course), out);
	}
	
	@Override
	public Course importCourse(InputStream in, boolean asCopy) {
		// Before the first insert, for the reason given at duplicateCourse.
		enrollmentDao.lockUsers();
		try {
			return CourseArchive.read(in, jsonSchemaValidator, asCopy);
		}
		catch (IOException e) {
			// Mostly a ZIP file that is broken or not a ZIP file at all. The cause keeps the details for the log.
			TrainingRuleException unreadable = new TrainingRuleException("training.course.archive.unreadable");
			unreadable.initCause(e);
			throw unreadable;
		}
	}
	
	@Override
	@Transactional(readOnly = true)
	public CourseModule getCourseModuleByUuid(String uuid) {
		CourseModule module = dao.getCourseModuleByUuid(uuid);
		return module != null && canSee(module.getCourse()) ? module : null;
	}
	
	@Override
	@Transactional(readOnly = true)
	public List<CourseModule> getCourseModulesByCourse(Course course) {
		// Saving or voiding a module refreshes its course, which reloads this collection.
		return course.getModules().stream().filter(module -> !Boolean.TRUE.equals(module.getVoided()))
		        // A module being validated may have no weight yet; the validator refuses it.
		        .sorted(Comparator.comparing(CourseModule::getSortWeight, Comparator.nullsLast(Comparator.naturalOrder()))
		                .thenComparing(CourseModule::getId))
		        .collect(Collectors.toList());
	}
	
	@Override
	@Transactional(readOnly = true)
	public List<String> getCourseLanguages(Course course) {
		return CourseLanguages.of(course, getCourseModulesByCourse(course));
	}
	
	@Override
	@Transactional(readOnly = true)
	public Integer getEstimatedMinutes(Course course) {
		List<Integer> estimates = getCourseModulesByCourse(course).stream()
		        .map(module -> module.getLesson() != null ? module.getLesson().getEstimatedMinutes()
		                : module.getExercise().getEstimatedMinutes())
		        .filter(Objects::nonNull).collect(Collectors.toList());
		return estimates.isEmpty() ? null : estimates.stream().mapToInt(Integer::intValue).sum();
	}
	
	/**
	 * Reads what other requests committed, as the progress update does, so that an enrollment it
	 * completes gets its score from the same attempts.
	 */
	@Override
	@Transactional(isolation = Isolation.READ_COMMITTED)
	public CourseModule saveCourseModule(CourseModule courseModule) {
		Course course = courseModule.getCourse();
		Boolean savedRequired = dao.lockCourseAndGetSavedRequired(courseModule);
		// The validator checked this before the lock, so two requests at once could both have passed it.
		if (courseModule.getExercise() != null && !Boolean.TRUE.equals(courseModule.getVoided())
		        && dao.getCourseModulesByCourse(course).stream().anyMatch(
		            other -> !other.equals(courseModule) && courseModule.getExercise().equals(other.getExercise()))) {
			throw new TrainingRuleException("training.courseModule.exercise.alreadyInCourse");
		}
		dao.saveCourseModule(courseModule);
		// Only a change to the flag reopens an exercise, such as one whose answer a regrade turned wrong.
		if (savedRequired != null && !savedRequired.equals(courseModule.getRequired())) {
			Context.getService(TrainingEnrollmentService.class).updateProgressAfterRequiredChanged(courseModule);
		} else {
			Context.getService(TrainingEnrollmentService.class).updateProgressInCourse(course);
		}
		return courseModule;
	}
	
	/**
	 * Reads what other requests committed, for the reason given at {@link #saveCourseModule}.
	 */
	@Override
	@Transactional(isolation = Isolation.READ_COMMITTED)
	public CourseModule voidCourseModule(CourseModule courseModule, String reason) {
		ValidateUtil.validate(courseModule);
		Course course = courseModule.getCourse();
		dao.lockCourseAndOpenEnrollments(course);
		if (Boolean.TRUE.equals(course.getPublished())
		        && dao.getCourseModulesByCourse(course).stream().allMatch(module -> module.equals(courseModule))) {
			throw new TrainingRuleException("training.course.publish.lastModule");
		}
		dao.saveCourseModule(courseModule);
		Context.getService(TrainingEnrollmentService.class).updateProgressInCourse(course);
		return courseModule;
	}
	
	@Override
	@Transactional(readOnly = true)
	public CourseFeedback getCourseFeedbackByUuid(String uuid) {
		CourseFeedback feedback = dao.getCourseFeedbackByUuid(uuid);
		if (feedback != null) {
			EnrollmentAccess.requireSelfOrAnalyst(feedback.getEnrollment().getUser());
		}
		return feedback;
	}
	
	@Override
	@Transactional(readOnly = true)
	public CourseFeedback getCourseFeedbackByEnrollment(CourseEnrollment enrollment) {
		EnrollmentAccess.requireSelfOrAnalyst(enrollment.getUser());
		return dao.getCourseFeedbackByEnrollment(enrollment);
	}
	
	@Override
	public CourseFeedback saveCourseFeedback(CourseFeedback courseFeedback) {
		CourseEnrollment enrollment = courseFeedback.getEnrollment();
		EnrollmentAccess.requireOwner(enrollment);
		enrollmentDao.lockCourseEnrollment(enrollment);
		
		if (enrollment.getDateCompleted() == null) {
			throw new TrainingRuleException("training.course.mustCompleteBeforeFeedback");
		}
		CourseFeedback existing = dao.getCourseFeedbackByEnrollment(enrollment);
		if (existing != null && !existing.equals(courseFeedback)) {
			throw new TrainingRuleException("training.course.feedback.alreadySubmitted");
		}
		return dao.saveCourseFeedback(courseFeedback);
	}
}
