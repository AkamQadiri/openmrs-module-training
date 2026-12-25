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
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

import org.openmrs.User;
import org.openmrs.api.context.Context;
import org.openmrs.api.impl.BaseOpenmrsService;
import org.openmrs.module.training.api.TrainingCourseService;
import org.openmrs.module.training.api.TrainingRuleException;
import org.openmrs.module.training.api.dao.TrainingCourseDao;
import org.openmrs.module.training.api.dao.TrainingEnrollmentDao;
import org.openmrs.module.training.api.util.TrainingPrivilegeConstants;
import org.openmrs.module.training.api.validator.TrainingJsonSchemaValidator;
import org.openmrs.module.training.model.Course;
import org.openmrs.module.training.model.CourseCategory;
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
		return searchCourses(null, null, includeRetired, false);
	}
	
	@Override
	@Transactional(readOnly = true)
	public List<Course> searchCourses(String query, CourseCategory category, boolean includeRetired, boolean publishedOnly) {
		boolean seesEveryCourse = seesEveryCourse();
		boolean onlyCoursesToTake = publishedOnly || !seesEveryCourse;
		// A course the user is enrolled in stays theirs to finish after it is unpublished or retired.
		User enrolledUser = onlyCoursesToTake ? Context.getAuthenticatedUser() : null;
		return dao.searchCourses(query, category, includeRetired && seesEveryCourse, onlyCoursesToTake, enrolledUser);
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
			Integer savedPassMark = dao.lockCourseForSaveAndGetSavedPassMark(course);
			if (!Objects.equals(savedPassMark, course.getPassMark())) {
				requireNoStudents(course);
			}
		} else if (course.getSeriesUuid() == null) {
			course.setSeriesUuid(course.getUuid());
		}
		if (Boolean.TRUE.equals(course.getPublished())) {
			if (course.getId() == null || !dao.hasCourseModules(course)) {
				throw new TrainingRuleException("training.course.publish.noModules");
			}
			replaceEarlierRevisionsIfOpen(course);
		}
		return dao.saveCourse(course);
	}
	
	/**
	 * Closes the earlier revisions to new students once the course is open to them.
	 */
	private void replaceEarlierRevisionsIfOpen(Course course) {
		if (course.isOpen()) {
			course.setOpened(true);
			dao.supersedeEarlierRevisions(course);
		}
	}
	
	@Override
	@Transactional(readOnly = true)
	public boolean hasStudents(Course course) {
		return enrollmentDao.hasCourseEnrollments(course);
	}
	
	/**
	 * Students who enrolled finish the course as it was, so what they need to do does not change.
	 */
	private void requireNoStudents(Course course) {
		if (hasStudents(course)) {
			throw new TrainingRuleException("training.course.hasStudents");
		}
	}
	
	/**
	 * Reads what other requests committed, so that of two requests at once the second finds the first
	 * one's revision.
	 */
	@Override
	@Transactional(isolation = Isolation.READ_COMMITTED)
	public Course createRevision(Course course) {
		dao.lockCourse(course);
		List<Course> revisions = dao.getRevisions(course.getSeriesUuid());
		if (Boolean.TRUE.equals(course.getRetired()) || revisions.stream()
		        .anyMatch(other -> other.getRevision() > course.getRevision() && !Boolean.TRUE.equals(other.getRetired()))) {
			throw new TrainingRuleException("training.course.revision.notLatest");
		}
		return CourseArchive.revise(course, dao.getCourseModulesByCourse(course),
		    revisions.get(revisions.size() - 1).getRevision() + 1);
	}
	
	@Override
	@Transactional(readOnly = true)
	public List<Course> getRevisions(Course course) {
		return dao.getRevisions(course.getSeriesUuid());
	}
	
	@Override
	@Transactional(readOnly = true)
	public List<CourseCategory> getCourseCategories() {
		List<CourseCategory> categories = new ArrayList<>(dao.getCourseCategories());
		categories.sort(CourseCategory.byName());
		return categories;
	}
	
	@Override
	@Transactional(readOnly = true)
	public CourseCategory getCourseCategoryByUuid(String uuid) {
		return dao.getCourseCategoryByUuid(uuid);
	}
	
	@Override
	public CourseCategory saveCourseCategory(CourseCategory category) {
		return dao.saveCourseCategory(category);
	}
	
	@Override
	public void deleteCourseCategory(CourseCategory category) {
		dao.deleteCourseCategory(category);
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
		replaceEarlierRevisionsIfOpen(course);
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
		List<Course> others = dao.getRevisions(course.getSeriesUuid());
		others.remove(course);
		dao.deleteCourse(course);
		// The revision that the deleted one replaced, if any, takes its place again, and the drafts after it can too.
		int lastOpened = others.stream().filter(other -> Boolean.TRUE.equals(other.getOpened()))
		        .mapToInt(Course::getRevision).max().orElse(0);
		others.stream().filter(other -> other.getRevision() >= lastOpened).forEach(other -> other.setSuperseded(false));
		// A draft published while it was superseded opens only now.
		others.stream().filter(Course::isOpen).reduce((earlier, later) -> later)
		        .ifPresent(this::replaceEarlierRevisionsIfOpen);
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
	 * Reads what other requests committed, so that it sees the first student enroll.
	 */
	@Override
	@Transactional(isolation = Isolation.READ_COMMITTED)
	public CourseModule saveCourseModule(CourseModule courseModule) {
		Course course = courseModule.getCourse();
		dao.lockCourse(course);
		requireNoStudents(course);
		// The validator checked this before the lock, so two requests at once could both have passed it.
		if (courseModule.getExercise() != null && !Boolean.TRUE.equals(courseModule.getVoided())
		        && dao.getCourseModulesByCourse(course).stream().anyMatch(
		            other -> !other.equals(courseModule) && courseModule.getExercise().equals(other.getExercise()))) {
			throw new TrainingRuleException("training.courseModule.exercise.alreadyInCourse");
		}
		return dao.saveCourseModule(courseModule);
	}
	
	/**
	 * Reads what other requests committed, for the reason given at {@link #saveCourseModule}.
	 */
	@Override
	@Transactional(isolation = Isolation.READ_COMMITTED)
	public CourseModule voidCourseModule(CourseModule courseModule, String reason) {
		ValidateUtil.validate(courseModule);
		Course course = courseModule.getCourse();
		dao.lockCourse(course);
		requireNoStudents(course);
		if (Boolean.TRUE.equals(course.getPublished())
		        && dao.getCourseModulesByCourse(course).stream().allMatch(module -> module.equals(courseModule))) {
			throw new TrainingRuleException("training.course.publish.lastModule");
		}
		return dao.saveCourseModule(courseModule);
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
