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

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.openmrs.Role;
import org.openmrs.User;
import org.openmrs.api.context.Context;
import org.openmrs.api.impl.BaseOpenmrsService;
import org.openmrs.module.training.api.TrainingEnrollmentService;
import org.openmrs.module.training.api.TrainingRuleException;
import org.openmrs.module.training.api.dao.TrainingCourseDao;
import org.openmrs.module.training.api.dao.TrainingEnrollmentDao;
import org.openmrs.module.training.api.dao.TrainingExerciseDao;
import org.openmrs.module.training.api.util.TrainingPrivilegeConstants;
import org.openmrs.module.training.model.Course;
import org.openmrs.module.training.model.CourseEnrollment;
import org.openmrs.module.training.model.CourseModule;
import org.openmrs.module.training.model.EnrollmentStatus;
import org.openmrs.module.training.model.CourseModuleType;
import org.openmrs.module.training.model.ExerciseAttempt;
import org.openmrs.module.training.model.ExerciseAttemptStatus;
import org.openmrs.module.training.model.ModuleProgress;
import org.openmrs.util.PrivilegeConstants;
import org.openmrs.util.RoleConstants;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Default implementation of {@link TrainingEnrollmentService}.
 */
@Transactional
public class TrainingEnrollmentServiceImpl extends BaseOpenmrsService implements TrainingEnrollmentService {
	
	private static final String RESET_REASON = "Reset by a course manager";
	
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
	@Transactional(readOnly = true)
	public List<CourseEnrollment> getAssignedEnrollments(Course course, Role role, EnrollmentStatus status, String query,
	        Integer startIndex, Integer limit) {
		return dao.getAssignedEnrollments(course, role, status, query, startIndex, limit);
	}
	
	@Override
	@Transactional(readOnly = true)
	public long getCountOfAssignedEnrollments(Course course, Role role, EnrollmentStatus status, String query) {
		return dao.getCountOfAssignedEnrollments(course, role, status, query);
	}
	
	@Override
	public CourseEnrollment enrollInCourse(Course course) {
		// Without a course, the search below would find the user's enrollments in every course.
		if (course == null) {
			throw new TrainingRuleException("training.enrollment.course.required");
		}
		User user = Context.getAuthenticatedUser();
		dao.lockUsers(user);
		// Not locked, so that a class can enroll at once, but read again for whether it is open.
		courseDao.refreshCourse(course);
		List<CourseEnrollment> existing = dao.getCourseEnrollments(user, course);
		if (!existing.isEmpty()) {
			return existing.get(0);
		}
		boolean published = Boolean.TRUE.equals(course.getPublished());
		if (Boolean.TRUE.equals(course.getRetired())
		        || (!published && !Context.hasPrivilege(TrainingPrivilegeConstants.MANAGE_COURSES))) {
			throw new TrainingRuleException("training.enrollment.course.closed");
		}
		
		CourseEnrollment enrollment = newEnrollment(user, course);
		enrollment.setDateLastAccessed(enrollment.getDateEnrolled());
		enrollment.setTest(!published);
		return dao.saveCourseEnrollment(enrollment);
	}
	
	/**
	 * Runs at read committed, so that the reads after the locks see what other requests committed:
	 * {@link #assignCourseToRole} finds the role's users before it can lock them, and on MySQL that
	 * first read would otherwise fix what the whole transaction sees.
	 */
	@Override
	@Transactional(isolation = Isolation.READ_COMMITTED)
	public List<CourseEnrollment> assignCourse(Course course, Collection<User> users, Date dateDue) {
		User assigner = Context.getAuthenticatedUser();
		dao.lockUsers(users.toArray(new User[0]));
		// So that the course cannot be unpublished, retired or deleted meanwhile.
		courseDao.lockCourse(course);
		requireOpen(course);
		for (User user : users) {
			if (Boolean.TRUE.equals(user.getRetired()) || !canTakeCourses(user)) {
				throw new TrainingRuleException("training.assignment.user.cannotTakeCourses", user.getUsername());
			}
		}
		
		List<CourseEnrollment> enrollments = new ArrayList<>();
		for (User user : users.stream().distinct().sorted(Comparator.comparing(User::getUserId))
		        .collect(Collectors.toList())) {
			List<CourseEnrollment> existing = dao.getCourseEnrollments(user, course);
			CourseEnrollment enrollment;
			if (existing.isEmpty()) {
				enrollment = newEnrollment(user, course);
			} else {
				enrollment = existing.get(0);
				// Saving writes every column, so the student's progress must be read under the lock.
				dao.lockCourseEnrollment(enrollment);
			}
			// An assignment is real work, even for a manager who tried the course out before it was published.
			enrollment.setTest(false);
			enrollment.setAssignedBy(assigner);
			enrollment.setDateDue(dateDue);
			enrollments.add(dao.saveCourseEnrollment(enrollment));
		}
		return enrollments;
	}
	
	@Override
	@Transactional(isolation = Isolation.READ_COMMITTED)
	public List<CourseEnrollment> assignCourseToRole(Course course, Role role, Date dateDue) {
		requireOpen(course);
		List<User> users = Context.getUserService().getUsers(null, Collections.singletonList(role), false);
		return assignCourse(course, users.stream().filter(this::canTakeCourses).collect(Collectors.toList()), dateDue);
	}
	
	/**
	 * A user's own roles leave out the Authenticated role, which a training server may give the
	 * privilege to. Reading that role needs no privilege of the manager's own.
	 */
	private boolean canTakeCourses(User user) {
		if (user.hasPrivilege(TrainingPrivilegeConstants.TAKE_COURSES)) {
			return true;
		}
		try {
			Context.addProxyPrivilege(PrivilegeConstants.GET_ROLES);
			return Context.getUserService().getRole(RoleConstants.AUTHENTICATED)
			        .hasPrivilege(TrainingPrivilegeConstants.TAKE_COURSES);
		}
		finally {
			Context.removeProxyPrivilege(PrivilegeConstants.GET_ROLES);
		}
	}
	
	@Override
	public CourseEnrollment unassignCourse(CourseEnrollment enrollment) {
		dao.lockCourseEnrollment(enrollment);
		enrollment.setAssignedBy(null);
		enrollment.setDateDue(null);
		return dao.saveCourseEnrollment(enrollment);
	}
	
	@Override
	public void resetModule(CourseEnrollment enrollment, CourseModule courseModule) {
		dao.lockCourseEnrollment(enrollment);
		List<CourseModule> modules = courseDao.getCourseModulesByCourse(enrollment.getCourse());
		if (!modules.contains(courseModule)) {
			throw new TrainingRuleException("training.courseModule.notInCourse");
		}
		ModuleProgress progress = dao.getModuleProgress(enrollment, courseModule);
		if (progress != null) {
			dao.deleteModuleProgress(progress);
		}
		if (courseModule.getModuleType() == CourseModuleType.EXERCISE) {
			for (ExerciseAttempt attempt : exerciseDao.getExerciseAttempts(enrollment, courseModule.getExercise())) {
				exerciseDao.saveExerciseAttempt(voidForReset(attempt));
			}
		}
		if (EnrollmentScore.countedModules(modules).contains(courseModule)) {
			enrollment.setDateCompleted(null);
		}
		updateProgress(enrollment, modules);
	}
	
	@Override
	public CourseEnrollment resetEnrollment(CourseEnrollment enrollment) {
		dao.lockCourseEnrollment(enrollment);
		for (ModuleProgress progress : dao.getModuleProgressByEnrollment(enrollment)) {
			dao.deleteModuleProgress(progress);
		}
		for (ExerciseAttempt attempt : exerciseDao.getExerciseAttempts(enrollment, null)) {
			exerciseDao.saveExerciseAttempt(voidForReset(attempt));
		}
		enrollment.setProgressPercentage(0);
		enrollment.setDateCompleted(null);
		enrollment.setLastAccessedModule(null);
		return dao.saveCourseEnrollment(enrollment);
	}
	
	@Override
	@Transactional(readOnly = true)
	public Integer getScore(CourseEnrollment enrollment) {
		EnrollmentAccess.requireSelfOrAnalyst(enrollment.getUser());
		return EnrollmentScore.of(courseDao.getCourseModulesByCourse(enrollment.getCourse()),
		    exerciseDao.getExerciseAttempts(enrollment, null));
	}
	
	@Override
	@Transactional(readOnly = true)
	public Boolean isPassed(CourseEnrollment enrollment) {
		Integer passMark = enrollment.getCourse().getPassMark();
		if (passMark == null || enrollment.getDateCompleted() == null) {
			return null;
		}
		return EnrollmentScore.passed(getScore(enrollment), passMark);
	}
	
	/**
	 * @throws TrainingRuleException if the course is not published or is retired
	 */
	private static void requireOpen(Course course) {
		if (!Boolean.TRUE.equals(course.getPublished()) || Boolean.TRUE.equals(course.getRetired())) {
			throw new TrainingRuleException("training.enrollment.course.closed");
		}
	}
	
	private static CourseEnrollment newEnrollment(User user, Course course) {
		CourseEnrollment enrollment = new CourseEnrollment();
		enrollment.setUser(user);
		enrollment.setCourse(course);
		enrollment.setDateEnrolled(new Date());
		return enrollment;
	}
	
	private static ExerciseAttempt voidForReset(ExerciseAttempt attempt) {
		attempt.setVoided(true);
		attempt.setVoidedBy(Context.getAuthenticatedUser());
		attempt.setDateVoided(new Date());
		attempt.setVoidReason(RESET_REASON);
		return attempt;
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
		enrollment.setDateLastAccessed(new Date());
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
		enrollment.setDateLastAccessed(new Date());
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
		List<CourseModule> countedModules = EnrollmentScore.countedModules(modules);
		long completedCount = countedModules.stream().filter(completedModules::contains).count();
		
		enrollment
		        .setProgressPercentage(countedModules.isEmpty() ? 0 : (int) (completedCount * 100 / countedModules.size()));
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
