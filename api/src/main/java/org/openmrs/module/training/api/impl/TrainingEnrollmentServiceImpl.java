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

import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.openmrs.User;
import org.openmrs.api.context.Context;
import org.openmrs.api.impl.BaseOpenmrsService;
import org.openmrs.module.training.api.TrainingEnrollmentService;
import org.openmrs.module.training.api.TrainingRuleException;
import org.openmrs.module.training.api.dao.TrainingCourseDao;
import org.openmrs.module.training.api.dao.TrainingEnrollmentDao;
import org.openmrs.module.training.api.dao.TrainingExerciseDao;
import org.openmrs.module.training.model.Course;
import org.openmrs.module.training.model.CourseEnrollment;
import org.openmrs.module.training.model.CourseModule;
import org.openmrs.module.training.model.CourseModuleType;
import org.openmrs.module.training.model.ExerciseAttemptStatus;
import org.openmrs.module.training.model.ModuleProgress;
import org.springframework.transaction.annotation.Transactional;

/**
 * Default implementation of {@link TrainingEnrollmentService}.
 */
@Transactional
public class TrainingEnrollmentServiceImpl extends BaseOpenmrsService implements TrainingEnrollmentService {
	
	private TrainingEnrollmentDao dao;
	
	private TrainingCourseDao courseDao;
	
	private TrainingExerciseDao exerciseDao;
	
	public void setDao(TrainingEnrollmentDao dao) {
		this.dao = dao;
	}
	
	public void setCourseDao(TrainingCourseDao courseDao) {
		this.courseDao = courseDao;
	}
	
	public void setExerciseDao(TrainingExerciseDao exerciseDao) {
		this.exerciseDao = exerciseDao;
	}
	
	@Override
	@Transactional(readOnly = true)
	public CourseEnrollment getCourseEnrollmentByUuid(String uuid) {
		CourseEnrollment enrollment = dao.getCourseEnrollmentByUuid(uuid);
		if (enrollment != null) {
			EnrollmentAccess.requireSelfOrAnalyst(enrollment.getUser());
		}
		return enrollment;
	}
	
	@Override
	@Transactional(readOnly = true)
	public List<CourseEnrollment> getCourseEnrollments(User user, Course course, String query, Integer startIndex,
	        Integer limit) {
		EnrollmentAccess.requireSelfOrAnalyst(user);
		return dao.getCourseEnrollments(user, course, query, startIndex, limit);
	}
	
	@Override
	@Transactional(readOnly = true)
	public long getCountOfCourseEnrollments(User user, Course course, String query) {
		EnrollmentAccess.requireSelfOrAnalyst(user);
		return dao.getCountOfCourseEnrollments(user, course, query);
	}
	
	@Override
	public CourseEnrollment enrollInCourse(Course course) {
		// Without a course, the search below would find the user's enrollments in every course.
		if (course == null) {
			throw new TrainingRuleException("training.enrollment.course.required");
		}
		User user = Context.getAuthenticatedUser();
		dao.lockUser(user);
		List<CourseEnrollment> existing = dao.getCourseEnrollments(user, course);
		if (!existing.isEmpty()) {
			return existing.get(0);
		}
		if (!Boolean.TRUE.equals(course.getPublished()) || Boolean.TRUE.equals(course.getRetired())) {
			throw new TrainingRuleException("training.enrollment.course.closed");
		}
		
		CourseEnrollment enrollment = new CourseEnrollment();
		enrollment.setUser(user);
		enrollment.setCourse(course);
		enrollment.setDateEnrolled(new Date());
		enrollment.setDateLastAccessed(enrollment.getDateEnrolled());
		return dao.saveCourseEnrollment(enrollment);
	}
	
	@Override
	@Transactional(readOnly = true)
	public CourseModule getNextIncompleteModule(CourseEnrollment enrollment) {
		EnrollmentAccess.requireSelfOrAnalyst(enrollment.getUser());
		Set<CourseModule> completedModules = getCompletedModules(enrollment);
		return courseDao.getCourseModulesByCourse(enrollment.getCourse()).stream()
		        .filter(module -> !completedModules.contains(module)).findFirst().orElse(null);
	}
	
	@Override
	@Transactional(readOnly = true)
	public ModuleProgress getModuleProgressByUuid(String uuid) {
		ModuleProgress progress = dao.getModuleProgressByUuid(uuid);
		if (progress != null) {
			EnrollmentAccess.requireSelfOrAnalyst(progress.getEnrollment().getUser());
		}
		return progress;
	}
	
	@Override
	@Transactional(readOnly = true)
	public List<ModuleProgress> getModuleProgress(CourseEnrollment enrollment) {
		EnrollmentAccess.requireSelfOrAnalyst(enrollment.getUser());
		return dao.getModuleProgressByEnrollment(enrollment);
	}
	
	@Override
	public ModuleProgress startModule(CourseEnrollment enrollment, CourseModule courseModule) {
		EnrollmentAccess.requireOwner(enrollment);
		dao.lockCourseEnrollment(enrollment);
		List<CourseModule> modules = courseDao.getCourseModulesByCourse(enrollment.getCourse());
		int index = indexOf(modules, courseModule);
		
		if (index > 0) {
			completePreviousModuleWhenLeft(enrollment, modules.get(index - 1));
		}
		requireRequiredModulesBeforeCompleted(enrollment, modules, index);
		
		ModuleProgress progress = dao.getModuleProgress(enrollment, courseModule);
		if (progress == null) {
			progress = newProgress(enrollment, courseModule);
			dao.saveModuleProgress(progress);
		}
		// An exercise can be done without its module completing, such as when an instructor turned off retries after
		// a wrong answer; opening it then completes it, so the student can move on.
		if (!progress.getCompleted() && courseModule.getModuleType() == CourseModuleType.EXERCISE
		        && exerciseIsDone(enrollment, courseModule)) {
			progress = markCompleted(enrollment, courseModule);
		}
		
		enrollment.setLastAccessedModule(courseModule);
		updateProgress(enrollment, modules);
		return progress;
	}
	
	@Override
	public ModuleProgress completeModule(CourseEnrollment enrollment, CourseModule courseModule) {
		EnrollmentAccess.requireOwner(enrollment);
		dao.lockCourseEnrollment(enrollment);
		List<CourseModule> modules = courseDao.getCourseModulesByCourse(enrollment.getCourse());
		requireRequiredModulesBeforeCompleted(enrollment, modules, indexOf(modules, courseModule));
		if (courseModule.getModuleType() == CourseModuleType.EXERCISE && courseModule.getRequired()
		        && !exerciseIsDone(enrollment, courseModule)) {
			throw new TrainingRuleException("training.courseModule.exercise.notDone");
		}
		
		ModuleProgress progress = markCompleted(enrollment, courseModule);
		updateProgress(enrollment, modules);
		return progress;
	}
	
	/**
	 * Leaving a lesson or an optional exercise completes it; a required exercise stays open until it is
	 * done.
	 */
	private void completePreviousModuleWhenLeft(CourseEnrollment enrollment, CourseModule previous) {
		ModuleProgress progress = dao.getModuleProgress(enrollment, previous);
		boolean completesWhenLeft = previous.getModuleType() == CourseModuleType.LESSON || !previous.getRequired();
		if (progress != null && !progress.getCompleted() && completesWhenLeft) {
			markCompleted(enrollment, previous);
		}
	}
	
	/**
	 * @throws TrainingRuleException if a required module before the given index is not completed
	 */
	private void requireRequiredModulesBeforeCompleted(CourseEnrollment enrollment, List<CourseModule> modules, int index) {
		Set<CourseModule> completedModules = getCompletedModules(enrollment);
		if (!modules.subList(0, index).stream().filter(CourseModule::getRequired).allMatch(completedModules::contains)) {
			throw new TrainingRuleException("training.courseModule.prerequisites.notMet");
		}
	}
	
	private Set<CourseModule> getCompletedModules(CourseEnrollment enrollment) {
		return dao.getModuleProgressByEnrollment(enrollment).stream().filter(ModuleProgress::getCompleted)
		        .map(ModuleProgress::getCourseModule).collect(Collectors.toSet());
	}
	
	private boolean exerciseIsDone(CourseEnrollment enrollment, CourseModule courseModule) {
		boolean allowRetry = courseModule.getExercise().getAllowRetry();
		return exerciseDao.getExerciseAttempts(enrollment, courseModule.getExercise()).stream()
		        .anyMatch(attempt -> attempt.getStatus() == ExerciseAttemptStatus.COMPLETED
		                && (Boolean.TRUE.equals(attempt.getCorrect()) || !allowRetry));
	}
	
	private ModuleProgress markCompleted(CourseEnrollment enrollment, CourseModule courseModule) {
		ModuleProgress progress = dao.getModuleProgress(enrollment, courseModule);
		if (progress == null) {
			progress = newProgress(enrollment, courseModule);
		}
		if (!progress.getCompleted()) {
			progress.setCompleted(true);
			progress.setDateCompleted(new Date());
			progress.setTimeSpentSeconds(
			    (progress.getDateCompleted().getTime() - progress.getDateStarted().getTime()) / 1000);
			dao.saveModuleProgress(progress);
		}
		return progress;
	}
	
	/**
	 * Recomputes the progress from the completed modules, so that it follows modules that were added,
	 * removed or made optional since. The course is completed once all of its required modules are, and
	 * stays completed; a course without required modules needs all of its modules.
	 */
	private void updateProgress(CourseEnrollment enrollment, List<CourseModule> modules) {
		Set<CourseModule> completedModules = getCompletedModules(enrollment);
		List<CourseModule> requiredModules = modules.stream().filter(CourseModule::getRequired).collect(Collectors.toList());
		List<CourseModule> countedModules = requiredModules.isEmpty() ? modules : requiredModules;
		long completedCount = countedModules.stream().filter(completedModules::contains).count();
		
		enrollment
		        .setProgressPercentage(countedModules.isEmpty() ? 0 : (int) (completedCount * 100 / countedModules.size()));
		enrollment.setDateLastAccessed(new Date());
		if (!countedModules.isEmpty() && completedCount == countedModules.size() && enrollment.getDateCompleted() == null) {
			enrollment.setDateCompleted(new Date());
		}
		dao.saveCourseEnrollment(enrollment);
	}
	
	private static ModuleProgress newProgress(CourseEnrollment enrollment, CourseModule courseModule) {
		ModuleProgress progress = new ModuleProgress();
		progress.setEnrollment(enrollment);
		progress.setCourseModule(courseModule);
		progress.setDateStarted(new Date());
		return progress;
	}
	
	/**
	 * @throws TrainingRuleException if the module is not part of the enrollment's course
	 */
	private static int indexOf(List<CourseModule> modules, CourseModule courseModule) {
		int index = modules.indexOf(courseModule);
		if (index < 0) {
			throw new TrainingRuleException("training.courseModule.notInCourse");
		}
		return index;
	}
}
