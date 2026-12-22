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

import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.apache.commons.lang3.StringUtils;
import org.openmrs.BaseChangeableOpenmrsData;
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
import org.openmrs.module.training.model.CourseCompletion;
import org.openmrs.module.training.model.CourseEnrollment;
import org.openmrs.module.training.model.CourseFeedback;
import org.openmrs.module.training.model.CourseModule;
import org.openmrs.module.training.model.CourseModuleType;
import org.openmrs.module.training.model.EnrollmentStatus;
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
	
	/** Users whose enrollments one query looks up, few enough to list in it. */
	private static final int ASSIGNMENT_BATCH_SIZE = 500;
	
	/** Without 0, 1, I, L and O, which are easy to mistake for one another when a code is typed. */
	private static final String VERIFICATION_CODE_ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ";
	
	private static final int VERIFICATION_CODE_LENGTH = 10;
	
	private static final SecureRandom RANDOM = new SecureRandom();
	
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
		requireDueDateAhead(dateDue);
		User assigner = Context.getAuthenticatedUser();
		Date dateAssigned = new Date();
		List<User> sortedUsers = users.stream().distinct().sorted(Comparator.comparing(User::getUserId))
		        .collect(Collectors.toList());
		dao.lockUsers(sortedUsers.toArray(new User[0]));
		// So that the course cannot be unpublished, retired or deleted meanwhile.
		courseDao.lockCourse(course);
		requireOpen(course);
		for (User user : sortedUsers) {
			if (Boolean.TRUE.equals(user.getRetired()) || !canTakeCourses(user)) {
				throw new TrainingRuleException("training.assignment.user.cannotTakeCourses", user.getUsername());
			}
		}
		
		List<CourseEnrollment> enrollments = new ArrayList<>();
		for (int from = 0; from < sortedUsers.size(); from += ASSIGNMENT_BATCH_SIZE) {
			List<User> batch = sortedUsers.subList(from, Math.min(from + ASSIGNMENT_BATCH_SIZE, sortedUsers.size()));
			List<CourseEnrollment> existing = dao.getCourseEnrollments(course, batch);
			// Saving writes every column, so the students' progress must be read under the lock.
			dao.lockCourseEnrollments(existing);
			Map<Integer, CourseEnrollment> existingByUser = existing.stream()
			        .collect(Collectors.toMap(e -> e.getUser().getUserId(), Function.identity(), (first, second) -> first));
			for (User user : batch) {
				CourseEnrollment enrollment = existingByUser.get(user.getUserId());
				if (enrollment == null) {
					enrollment = newEnrollment(user, course);
				}
				// An assignment is real work, even for a manager who tried the course out before it was published,
				// who takes it again if the try-out was completed.
				if (Boolean.TRUE.equals(enrollment.getTest()) && enrollment.getDateCompleted() != null) {
					clearProgress(enrollment);
				}
				enrollment.setTest(false);
				enrollment.setAssignedBy(assigner);
				enrollment.setDateDue(dateDue);
				enrollment.setDateAssigned(dateAssigned);
				enrollments.add(dao.saveCourseEnrollment(enrollment));
			}
		}
		return enrollments;
	}
	
	@Override
	@Transactional(isolation = Isolation.READ_COMMITTED)
	public List<CourseEnrollment> assignCourseToRole(Course course, Role role, Date dateDue) {
		requireOpen(course);
		// Core also finds the users of the roles that inherit it, which the assigned training report leaves out.
		List<User> users = Context.getUserService().getUsers(null, Collections.singletonList(role), false);
		List<User> members = users.stream().filter(user -> user.getRoles().contains(role)).filter(this::canTakeCourses)
		        .collect(Collectors.toList());
		return assignCourse(course, members, dateDue);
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
		enrollment.setDateAssigned(null);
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
			reopen(enrollment);
		}
		updateProgress(enrollment, modules);
	}
	
	@Override
	public CourseEnrollment resetEnrollment(CourseEnrollment enrollment) {
		dao.lockCourseEnrollment(enrollment);
		clearProgress(enrollment);
		return dao.saveCourseEnrollment(enrollment);
	}
	
	/**
	 * Deletes the progress, voids the attempts and the feedback, and reopens the course. Lock the
	 * enrollment first.
	 */
	private void clearProgress(CourseEnrollment enrollment) {
		for (ModuleProgress progress : dao.getModuleProgressByEnrollment(enrollment)) {
			dao.deleteModuleProgress(progress);
		}
		for (ExerciseAttempt attempt : exerciseDao.getExerciseAttempts(enrollment, null)) {
			exerciseDao.saveExerciseAttempt(voidForReset(attempt));
		}
		// So that the student can give feedback again once they complete the course again.
		CourseFeedback feedback = courseDao.getCourseFeedbackByEnrollment(enrollment);
		if (feedback != null) {
			courseDao.saveCourseFeedback(voidForReset(feedback));
		}
		enrollment.setProgressPercentage(0);
		reopen(enrollment);
		enrollment.setLastAccessedModule(null);
	}
	
	/**
	 * @throws TrainingRuleException if the course is not published or is retired
	 */
	private static void requireOpen(Course course) {
		if (!Boolean.TRUE.equals(course.getPublished()) || Boolean.TRUE.equals(course.getRetired())) {
			throw new TrainingRuleException("training.enrollment.course.closed");
		}
	}
	
	/** A due date that has passed would make the assignment overdue from the start. */
	private static void requireDueDateAhead(Date dateDue) {
		if (dateDue != null && dateDue.before(new Date())) {
			throw new TrainingRuleException("training.assignment.dateDue.past");
		}
	}
	
	private static CourseEnrollment newEnrollment(User user, Course course) {
		CourseEnrollment enrollment = new CourseEnrollment();
		enrollment.setUser(user);
		enrollment.setCourse(course);
		enrollment.setDateEnrolled(new Date());
		return enrollment;
	}
	
	private static <T extends BaseChangeableOpenmrsData> T voidForReset(T data) {
		data.setVoided(true);
		data.setVoidedBy(Context.getAuthenticatedUser());
		data.setDateVoided(new Date());
		data.setVoidReason(RESET_REASON);
		return data;
	}
	
	@Override
	@Transactional(readOnly = true)
	public List<Role> getAssignableRoles() {
		return dao.getRoles(Arrays.asList(RoleConstants.ANONYMOUS, RoleConstants.AUTHENTICATED));
	}
	
	/**
	 * Doesn't lock each enrollment first, as {@link #startModule} does: the update already holds them,
	 * and locking their users after them could deadlock with a student who locked their user first.
	 */
	@Override
	public void updateProgressInCourse(Course course) {
		List<CourseModule> modules = courseDao.getCourseModulesByCourse(course);
		dao.updateProgressInCourse(course, EnrollmentScore.countedModules(modules));
		for (CourseEnrollment enrollment : dao.getCourseEnrollmentsToComplete(course)) {
			complete(enrollment, modules);
			dao.saveCourseEnrollment(enrollment);
		}
	}
	
	@Override
	public void updateProgressAfterRequiredChanged(CourseModule courseModule) {
		if (courseModule.getModuleType() == CourseModuleType.EXERCISE && !Boolean.TRUE.equals(courseModule.getVoided())) {
			updateExerciseProgress(courseModule);
		}
		updateProgressInCourse(courseModule.getCourse());
	}
	
	/**
	 * Completes the exercise's module for the open enrollments for which it is now done, such as after
	 * it was made optional, and opens it again for those for which it no longer is.
	 */
	private void updateExerciseProgress(CourseModule courseModule) {
		Map<CourseEnrollment, List<ExerciseAttempt>> gradedAttempts = exerciseDao
		        .getGradedAttempts(courseModule.getExercise()).stream()
		        .collect(Collectors.groupingBy(ExerciseAttempt::getEnrollment));
		for (ModuleProgress progress : dao.getOpenModuleProgressByModule(courseModule)) {
			boolean done = isDone(courseModule,
			    gradedAttempts.getOrDefault(progress.getEnrollment(), Collections.emptyList()));
			if (done && !progress.getCompleted()) {
				markCompleted(progress.getEnrollment(), courseModule);
			} else if (!done && progress.getCompleted()) {
				progress.setCompleted(false);
				progress.setDateCompleted(null);
				dao.saveModuleProgress(progress);
			}
		}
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
		int index = indexOf(modules, courseModule);
		// A completed module stays completed, such as an exercise whose answer a regrade turned wrong since.
		ModuleProgress saved = dao.getModuleProgress(enrollment, courseModule);
		if (saved == null || !saved.getCompleted()) {
			requireRequiredModulesBeforeCompleted(enrollment, modules, index);
			if (courseModule.getModuleType() == CourseModuleType.EXERCISE && !exerciseIsDone(enrollment, courseModule)) {
				throw new TrainingRuleException(courseModule.getRequired() ? "training.courseModule.exercise.notDone"
				        : "training.courseModule.exercise.notAnswered");
			}
		}
		
		ModuleProgress progress = markCompleted(enrollment, courseModule);
		enrollment.setDateLastAccessed(new Date());
		updateProgress(enrollment, modules);
		return progress;
	}
	
	/**
	 * Leaving a lesson completes it; an exercise stays open until it is done.
	 */
	private void completePreviousModuleWhenLeft(CourseEnrollment enrollment, CourseModule previous) {
		ModuleProgress progress = dao.getModuleProgress(enrollment, previous);
		if (progress != null && !progress.getCompleted() && previous.getModuleType() == CourseModuleType.LESSON) {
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
		return isDone(courseModule, exerciseDao.getExerciseAttempts(enrollment, courseModule.getExercise()));
	}
	
	/**
	 * An exercise is done once the student answered it, so that moving past it does not count it as
	 * done or, in the score, as wrong. A required exercise is done only once an answer was correct or
	 * used up the only try.
	 * 
	 * @param attempts the student's attempts at the module's exercise
	 */
	private static boolean isDone(CourseModule courseModule, Collection<ExerciseAttempt> attempts) {
		boolean needsCorrectAnswer = courseModule.getRequired() && courseModule.getExercise().getAllowRetry();
		return attempts.stream().anyMatch(attempt -> attempt.getStatus() == ExerciseAttemptStatus.COMPLETED
		        && attempt.getCorrect() != null && (Boolean.TRUE.equals(attempt.getCorrect()) || !needsCorrectAnswer));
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
			complete(enrollment, modules);
		}
		dao.saveCourseEnrollment(enrollment);
	}
	
	/**
	 * Completes the course and keeps the student's result, which later changes to the course's
	 * exercises or pass mark then leave as it was, and adds a record of the completion unless the
	 * enrollment is a manager's test.
	 */
	private void complete(CourseEnrollment enrollment, List<CourseModule> modules) {
		EnrollmentScore score = EnrollmentScore.of(modules, exerciseDao.getExerciseAttempts(enrollment, null));
		Integer passMark = enrollment.getCourse().getPassMark();
		enrollment.setDateCompleted(new Date());
		enrollment.setScore(score.getPercent());
		enrollment.setExercisesCorrect(score.getCorrect());
		enrollment.setExercisesCounted(score.getTotal());
		enrollment.setPassMark(passMark);
		enrollment.setPassed(score.passes(passMark));
		markCountedExercises(enrollment, modules);
		if (!Boolean.TRUE.equals(enrollment.getTest())) {
			dao.saveCourseCompletion(newCompletion(enrollment));
		}
	}
	
	/**
	 * Records which exercises the result counts, which a regrade needs once the course has changed.
	 */
	private void markCountedExercises(CourseEnrollment enrollment, List<CourseModule> modules) {
		Set<CourseModule> countedExercises = new HashSet<>(EnrollmentScore.countedExerciseModules(modules));
		for (ModuleProgress progress : dao.getModuleProgressByEnrollment(enrollment)) {
			Boolean counted = countedExercises.contains(progress.getCourseModule());
			if (!counted.equals(progress.getCountedInScore())) {
				progress.setCountedInScore(counted);
				dao.saveModuleProgress(progress);
			}
		}
	}
	
	/**
	 * Leaves the completion records as they were, as the history of what the student achieved.
	 */
	private static void reopen(CourseEnrollment enrollment) {
		enrollment.setDateCompleted(null);
		enrollment.setScore(null);
		enrollment.setExercisesCorrect(null);
		enrollment.setExercisesCounted(null);
		enrollment.setPassMark(null);
		enrollment.setPassed(null);
	}
	
	private CourseCompletion newCompletion(CourseEnrollment enrollment) {
		CourseCompletion completion = new CourseCompletion();
		completion.setEnrollment(enrollment);
		completion.setDateCompleted(enrollment.getDateCompleted());
		completion.setScore(enrollment.getScore());
		completion.setPassMark(enrollment.getPassMark());
		completion.setPassed(enrollment.getPassed());
		completion.setVerificationCode(newVerificationCode());
		return completion;
	}
	
	/**
	 * Doesn't look for a code already taken: among 31^10 codes a repeat is too unlikely to retry for,
	 * and the unique column refuses one.
	 */
	private static String newVerificationCode() {
		StringBuilder code = new StringBuilder(VERIFICATION_CODE_LENGTH);
		for (int i = 0; i < VERIFICATION_CODE_LENGTH; i++) {
			code.append(VERIFICATION_CODE_ALPHABET.charAt(RANDOM.nextInt(VERIFICATION_CODE_ALPHABET.length())));
		}
		return code.toString();
	}
	
	@Override
	@Transactional(readOnly = true)
	public CourseCompletion getCourseCompletionByUuid(String uuid) {
		CourseCompletion completion = dao.getCourseCompletionByUuid(uuid);
		if (completion != null) {
			EnrollmentAccess.requireSelfOrCompletionReader(completion.getUser());
		}
		return completion;
	}
	
	@Override
	@Transactional(readOnly = true)
	public List<CourseCompletion> getCourseCompletions(User user) {
		EnrollmentAccess.requireSelfOrCompletionReader(user);
		return dao.getCourseCompletions(user);
	}
	
	@Override
	@Transactional(readOnly = true)
	public CourseCompletion getCourseCompletionByVerificationCode(String verificationCode) {
		CourseCompletion completion = dao
		        .getCourseCompletionByVerificationCode(StringUtils.trimToEmpty(verificationCode).toUpperCase(Locale.ROOT));
		EnrollmentAccess.requireSelfOrCompletionReader(completion != null ? completion.getUser() : null);
		return completion;
	}
	
	@Override
	@Transactional(readOnly = true)
	public CourseCompletion getCurrentCourseCompletion(CourseEnrollment enrollment) {
		EnrollmentAccess.requireSelfOrCompletionReader(enrollment.getUser());
		return enrollment.getDateCompleted() != null ? dao.getLatestCourseCompletion(enrollment) : null;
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
