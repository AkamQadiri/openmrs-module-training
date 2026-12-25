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
import java.time.LocalDate;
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
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.apache.commons.lang3.StringUtils;
import org.openmrs.BaseChangeableOpenmrsData;
import org.openmrs.Location;
import org.openmrs.Person;
import org.openmrs.PersonName;
import org.openmrs.Privilege;
import org.openmrs.Role;
import org.openmrs.User;
import org.openmrs.api.context.Context;
import org.openmrs.api.impl.BaseOpenmrsService;
import org.openmrs.module.training.api.AssignedEnrollmentCriteria;
import org.openmrs.module.training.api.CourseAssignment;
import org.openmrs.module.training.api.TrainingEnrollmentService;
import org.openmrs.module.training.api.TrainingRuleException;
import org.openmrs.module.training.api.dao.TrainingCourseDao;
import org.openmrs.module.training.api.dao.TrainingEnrollmentDao;
import org.openmrs.module.training.api.dao.TrainingExerciseDao;
import org.openmrs.module.training.api.util.TrainingDaemon;
import org.openmrs.module.training.api.util.TrainingPrivilegeConstants;
import org.openmrs.module.training.api.util.TrainingRoleConstants;
import org.openmrs.module.training.model.Certificate;
import org.openmrs.module.training.model.CertificateStatus;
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
import org.openmrs.util.OpenmrsConstants;
import org.openmrs.util.OpenmrsUtil;
import org.openmrs.util.RoleConstants;
import org.openmrs.validator.ValidateUtil;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Default implementation of {@link TrainingEnrollmentService}.
 */
@Transactional
public class TrainingEnrollmentServiceImpl extends BaseOpenmrsService implements TrainingEnrollmentService {
	
	private static final String RESET_REASON = "Reset by a course manager";
	
	private static final String RETAKE_REASON = "Started over to renew the certificate";
	
	/** Users whose enrollments one query looks up, few enough to list in it. */
	private static final int ASSIGNMENT_BATCH_SIZE = 500;
	
	/** Without 0, 1, I, L and O, which are easy to mistake for one another when a code is typed. */
	private static final String VERIFICATION_CODE_ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ";
	
	private static final int VERIFICATION_CODE_LENGTH = 10;
	
	private static final SecureRandom RANDOM = new SecureRandom();
	
	/** The genders that O3 offers: male, female, other and unknown. */
	private static final Set<String> STUDENT_GENDERS = new HashSet<>(Arrays.asList("M", "F", "O", "U"));
	
	private TrainingEnrollmentDao dao;
	
	private TrainingCourseDao courseDao;
	
	private TrainingExerciseDao exerciseDao;
	
	private TrainingDaemon daemon;
	
	/**
	 * Static, because starting or stopping another module builds a new instance of this service while
	 * requests may still run on the old one.
	 */
	private static final ReentrantLock STUDENT_CREATION = new ReentrantLock();
	
	public void setDaemon(TrainingDaemon daemon) {
		this.daemon = daemon;
	}
	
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
	public List<CourseEnrollment> getAssignedEnrollments(AssignedEnrollmentCriteria criteria, EnrollmentStatus status,
	        Integer startIndex, Integer limit) {
		return dao.getAssignedEnrollments(criteria, status, startIndex, limit);
	}
	
	@Override
	@Transactional(readOnly = true)
	public long getCountOfAssignedEnrollments(AssignedEnrollmentCriteria criteria, EnrollmentStatus status) {
		return dao.getCountOfAssignedEnrollments(criteria, status);
	}
	
	@Override
	@Transactional(readOnly = true)
	public Map<EnrollmentStatus, Long> getCountsOfAssignedEnrollmentsByStatus(AssignedEnrollmentCriteria criteria) {
		return dao.getCountsOfAssignedEnrollmentsByStatus(criteria);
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
		boolean published = Boolean.TRUE.equals(course.getPublished());
		CourseEnrollment enrollment = findEnrollment(
		    dao.getCourseEnrollmentsInSeries(course.getSeriesUuid(), Collections.singletonList(user)), course);
		// A manager who takes an earlier revision can still try out the draft of the next one.
		if (enrollment != null && (published || enrollment.getCourse().equals(course))) {
			if (Boolean.TRUE.equals(enrollment.getTest()) && course.isOpen()) {
				dao.lockCourseEnrollment(enrollment);
				startFromBeginning(enrollment, RESET_REASON);
				enrollment.setDateLastAccessed(enrollment.getDateEnrolled());
				enrollment = dao.saveCourseEnrollment(enrollment);
			}
			return enrollment;
		}
		boolean canTryOut = !published && Context.hasPrivilege(TrainingPrivilegeConstants.MANAGE_COURSES)
		        && !Boolean.TRUE.equals(course.getRetired());
		if (!course.isOpen() && !canTryOut) {
			throw new TrainingRuleException("training.enrollment.course.closed");
		}
		
		enrollment = newEnrollment(user, course);
		enrollment.setDateLastAccessed(enrollment.getDateEnrolled());
		enrollment.setTest(!published);
		return dao.saveCourseEnrollment(enrollment);
	}
	
	/**
	 * Finds where a student stands with the course: the enrollment in the latest revision they are
	 * enrolled in, or else a try-out of this revision.
	 * 
	 * @param enrollmentsInSeries the student's enrollments, those in the latest revision first
	 * @return the enrollment, or null if there is none
	 */
	private static CourseEnrollment findEnrollment(List<CourseEnrollment> enrollmentsInSeries, Course course) {
		Optional<CourseEnrollment> inThisRevision = enrollmentsInSeries.stream()
		        .filter(enrollment -> enrollment.getCourse().equals(course)).findFirst();
		if (!Boolean.TRUE.equals(course.getPublished()) && inThisRevision.isPresent()) {
			return inThisRevision.get();
		}
		return enrollmentsInSeries.stream().filter(enrollment -> !Boolean.TRUE.equals(enrollment.getTest())).findFirst()
		        .orElse(inThisRevision.orElse(null));
	}
	
	/**
	 * Runs at read committed, so that the reads after the locks see what other requests committed:
	 * {@link #assignCourseToRole} finds the role's users before it can lock them, and on MySQL that
	 * first read would otherwise fix what the whole transaction sees.
	 */
	@Override
	@Transactional(isolation = Isolation.READ_COMMITTED)
	public CourseAssignment assignCourse(Course course, Collection<User> users, LocalDate dateDue) {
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
		
		List<CourseEnrollment> assigned = new ArrayList<>();
		List<CourseEnrollment> alreadyAssigned = new ArrayList<>();
		for (int from = 0; from < sortedUsers.size(); from += ASSIGNMENT_BATCH_SIZE) {
			List<User> batch = sortedUsers.subList(from, Math.min(from + ASSIGNMENT_BATCH_SIZE, sortedUsers.size()));
			List<CourseEnrollment> existing = dao.getCourseEnrollmentsInSeries(course.getSeriesUuid(), batch);
			// Saving writes every column, so the students' progress must be read under the lock.
			dao.lockCourseEnrollments(existing);
			Map<Integer, List<CourseEnrollment>> existingByUser = existing.stream()
			        .collect(Collectors.groupingBy(e -> e.getUser().getUserId()));
			for (User user : batch) {
				List<CourseEnrollment> ofUser = existingByUser.getOrDefault(user.getUserId(), Collections.emptyList());
				CourseEnrollment enrollment = findEnrollment(ofUser, course);
				if (enrollment != null && enrollment.getAssignedBy() != null) {
					alreadyAssigned.add(enrollment);
					continue;
				}
				if (enrollment == null) {
					enrollment = newEnrollment(user, course);
				} else if (enrollment.needsRetake()) {
					enrollment = startRetake(enrollment.getUser(), ofUser, course);
				} else if (Boolean.TRUE.equals(enrollment.getTest())) {
					// An assignment is real work, even for a manager who tried the course out before it was published.
					startFromBeginning(enrollment, RESET_REASON);
				}
				enrollment.setAssignedBy(assigner);
				enrollment.setDateDue(dateDue);
				enrollment.setDateAssigned(dateAssigned);
				assigned.add(dao.saveCourseEnrollment(enrollment));
			}
		}
		return new CourseAssignment(assigned, alreadyAssigned);
	}
	
	@Override
	@Transactional(isolation = Isolation.READ_COMMITTED)
	public CourseAssignment assignCourseToRole(Course course, Role role, LocalDate dateDue) {
		// Core also finds the users of the roles that inherit it, which the assigned training report leaves out.
		List<User> users = Context.getUserService().getUsers(null, Collections.singletonList(role), false);
		List<User> members = users.stream().filter(user -> user.getRoles().contains(role)).filter(this::canTakeCourses)
		        .collect(Collectors.toList());
		return assignCourse(course, members, dateDue);
	}
	
	@Override
	@Transactional(readOnly = true)
	public boolean canRetake(CourseEnrollment enrollment) {
		Course course = enrollment.needsRetake() ? courseDao.getOpenRevision(enrollment.getCourse().getSeriesUuid()) : null;
		return course != null && isCurrent(enrollment, getEnrollmentsInSeries(enrollment), course);
	}
	
	/**
	 * Whether the student has not already gone on to a later revision.
	 */
	private static boolean isCurrent(CourseEnrollment enrollment, List<CourseEnrollment> ofUser, Course course) {
		return enrollment.equals(findEnrollment(ofUser, course));
	}
	
	private List<CourseEnrollment> getEnrollmentsInSeries(CourseEnrollment enrollment) {
		return dao.getCourseEnrollmentsInSeries(enrollment.getCourse().getSeriesUuid(),
		    Collections.singletonList(enrollment.getUser()));
	}
	
	@Override
	@Transactional(isolation = Isolation.READ_COMMITTED)
	public CourseEnrollment retakeCourse(CourseEnrollment enrollment) {
		if (!Context.hasPrivilege(TrainingPrivilegeConstants.MANAGE_COURSES)) {
			EnrollmentAccess.requireOwner(enrollment);
		}
		dao.lockCourseEnrollment(enrollment);
		Course course = courseDao.getOpenRevision(enrollment.getCourse().getSeriesUuid());
		List<CourseEnrollment> ofUser = getEnrollmentsInSeries(enrollment);
		if (course == null || !enrollment.needsRetake() || !isCurrent(enrollment, ofUser, course)) {
			throw new TrainingRuleException("training.enrollment.retake.notOpen");
		}
		User assignedBy = enrollment.getAssignedBy();
		// A revoked certificate no longer covers the time until then.
		LocalDate dateDue = Boolean.TRUE.equals(enrollment.getRevoked()) ? null : enrollment.getDateExpires();
		CourseEnrollment retake = startRetake(enrollment.getUser(), ofUser, course);
		if (assignedBy != null) {
			retake.setAssignedBy(assignedBy);
			retake.setDateAssigned(new Date());
			retake.setDateDue(dateDue);
		}
		return dao.saveCourseEnrollment(retake);
	}
	
	/**
	 * Starts the course from the beginning in the given revision, in the student's enrollment in that
	 * one if there is one. Lock the enrollments first.
	 * 
	 * @param ofUser the student's enrollments in the revisions of the course
	 */
	private CourseEnrollment startRetake(User user, List<CourseEnrollment> ofUser, Course course) {
		Optional<CourseEnrollment> inThisRevision = ofUser.stream()
		        .filter(enrollment -> enrollment.getCourse().equals(course)).findFirst();
		inThisRevision.ifPresent(enrollment -> startFromBeginning(enrollment, RETAKE_REASON));
		return inThisRevision.orElseGet(() -> newEnrollment(user, course));
	}
	
	@Override
	@Transactional(readOnly = true)
	public List<CourseEnrollment> getAssignedEnrollmentsToRetake() {
		return dao.getAssignedEnrollmentsExpiringBy(LocalDate.now().plusDays(CourseEnrollment.RETAKE_DAYS)).stream()
		        .filter(enrollment -> canTakeCourses(enrollment.getUser())).collect(Collectors.toList());
	}
	
	/**
	 * A user's own roles leave out the Authenticated role, which a training server may give the
	 * privilege to. The role is read without core's privilege check, which a manager may not pass.
	 */
	private boolean canTakeCourses(User user) {
		return user.hasPrivilege(TrainingPrivilegeConstants.TAKE_COURSES)
		        || dao.getRole(RoleConstants.AUTHENTICATED).hasPrivilege(TrainingPrivilegeConstants.TAKE_COURSES);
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
				exerciseDao.saveExerciseAttempt(voidWith(RESET_REASON, attempt));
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
		clearProgress(enrollment, RESET_REASON);
		return dao.saveCourseEnrollment(enrollment);
	}
	
	/**
	 * Makes the enrollment as one enrolled now that was not opened yet. A manager's try-out of the
	 * draft becomes a real enrollment, as the course may have changed before it was published. Lock the
	 * enrollment first.
	 */
	private void startFromBeginning(CourseEnrollment enrollment, String reason) {
		clearProgress(enrollment, reason);
		enrollment.setTest(false);
		enrollment.setDateEnrolled(new Date());
		enrollment.setDateLastAccessed(null);
	}
	
	/**
	 * Deletes the progress, voids the attempts and the feedback, and reopens the course. Lock the
	 * enrollment first.
	 */
	private void clearProgress(CourseEnrollment enrollment, String reason) {
		for (ModuleProgress progress : dao.getModuleProgressByEnrollment(enrollment)) {
			dao.deleteModuleProgress(progress);
		}
		for (ExerciseAttempt attempt : exerciseDao.getExerciseAttempts(enrollment, null)) {
			exerciseDao.saveExerciseAttempt(voidWith(reason, attempt));
		}
		// So that the student can give feedback again once they complete the course again.
		CourseFeedback feedback = courseDao.getCourseFeedbackByEnrollment(enrollment);
		if (feedback != null) {
			courseDao.saveCourseFeedback(voidWith(reason, feedback));
		}
		enrollment.setProgressPercentage(0);
		reopen(enrollment);
		enrollment.setLastAccessedModule(null);
	}
	
	/**
	 * @throws TrainingRuleException if students cannot enroll in the course
	 */
	private static void requireOpen(Course course) {
		if (!course.isOpen()) {
			throw new TrainingRuleException("training.enrollment.course.closed");
		}
	}
	
	/** A due date that has passed would make the assignment overdue from the start. */
	private static void requireDueDateAhead(LocalDate dateDue) {
		if (dateDue != null && dateDue.isBefore(LocalDate.now())) {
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
	
	private static <T extends BaseChangeableOpenmrsData> T voidWith(String reason, T data) {
		data.setVoided(true);
		data.setVoidedBy(Context.getAuthenticatedUser());
		data.setDateVoided(new Date());
		data.setVoidReason(reason);
		return data;
	}
	
	@Override
	@Transactional(readOnly = true)
	public List<Role> getAssignableRoles() {
		return dao.getRoles(Arrays.asList(RoleConstants.ANONYMOUS, RoleConstants.AUTHENTICATED));
	}
	
	/**
	 * Checks everything the caller can fix on the caller's thread, in a transaction that ends before
	 * the wait, and leaves only the saving to the daemon, which has core's privileges. Students are
	 * created one at a time, and the daemon checks the username again, as core finds a taken username
	 * only among committed users. The lock is this server's, which serializes them as OpenMRS runs on
	 * one server; a database lock could deadlock with core's saves of users and roles. Callers wait for
	 * it without a database connection.
	 */
	@Override
	@Transactional(propagation = Propagation.SUPPORTS)
	public User createStudent(String username, String password, String givenName, String familyName, String gender,
	        Location defaultLocation) {
		daemon.requireNoTransaction();
		String locationUuid = defaultLocation != null ? defaultLocation.getUuid() : null;
		TransactionTemplate checks = new TransactionTemplate(
		        Context.getRegisteredComponent("transactionManager", PlatformTransactionManager.class));
		checks.setReadOnly(true);
		String creatorUuid = checks.execute(status -> {
			if (StringUtils.isBlank(username)) {
				throw new TrainingRuleException("training.student.username.required");
			}
			if (StringUtils.isEmpty(password)) {
				throw new TrainingRuleException("User.creating.password.required");
			}
			if (!STUDENT_GENDERS.contains(gender)) {
				throw new TrainingRuleException("training.student.gender.invalid");
			}
			if (defaultLocation != null && Boolean.TRUE.equals(defaultLocation.getRetired())) {
				throw new TrainingRuleException("training.student.defaultLocation.retired", defaultLocation.getName());
			}
			requireStudentRolePrivileges(getStudentRole());
			User student = newStudent(username, givenName, familyName, gender, locationUuid);
			ValidateUtil.validate(student);
			OpenmrsUtil.validatePassword(username, password, null);
			requireFreeUsername(student);
			return Context.getAuthenticatedUser().getUuid();
		});
		STUDENT_CREATION.lock();
		try {
			return daemon.runAndWait(() -> {
				User user = newStudent(username, givenName, familyName, gender, locationUuid);
				requireFreeUsername(user);
				User creator = Context.getUserService().getUserByUuid(creatorUuid);
				user.addRole(getStudentRole());
				user.setCreator(creator);
				user.getPerson().setPersonCreator(creator);
				user.getPerson().getNames().forEach(name -> name.setCreator(creator));
				Context.getPersonService().savePerson(user.getPerson());
				return Context.getUserService().createUser(user, password);
			});
		}
		finally {
			STUDENT_CREATION.unlock();
		}
	}
	
	/**
	 * Core reports a taken username or system id as a database error.
	 */
	private static void requireFreeUsername(User user) {
		if (Context.getUserService().hasDuplicateUsername(user)) {
			throw new TrainingRuleException("training.student.username.taken", user.getUsername());
		}
	}
	
	private static Role getStudentRole() {
		Role role = Context.getUserService().getRole(TrainingRoleConstants.STUDENT);
		if (role == null) {
			throw new IllegalStateException(
			        "The " + TrainingRoleConstants.STUDENT + " role is missing; restarting the module creates it");
		}
		return role;
	}
	
	/**
	 * Core lets a user give a role only with all its privileges, so that nobody can make an account
	 * that can do more than they can. The daemon has every privilege, so the rule is applied here.
	 * 
	 * @throws TrainingRuleException if the caller lacks a privilege of the role or the roles it
	 *             inherits
	 */
	private static void requireStudentRolePrivileges(Role role) {
		String missing = Stream.concat(Stream.of(role), role.getAllParentRoles().stream())
		        .flatMap(each -> each.getPrivileges().stream()).map(Privilege::getPrivilege)
		        .filter(privilege -> !Context.hasPrivilege(privilege)).distinct().sorted().collect(Collectors.joining(", "));
		if (!missing.isEmpty()) {
			throw new TrainingRuleException("User.you.must.have.privileges", missing);
		}
	}
	
	private static User newStudent(String username, String givenName, String familyName, String gender,
	        String defaultLocationUuid) {
		Person person = new Person();
		person.addName(new PersonName(givenName, null, StringUtils.trimToNull(familyName)));
		person.setGender(gender);
		User user = new User(person);
		user.setUsername(username);
		user.setUserProperty(OpenmrsConstants.USER_PROPERTY_CHANGE_PASSWORD, "true");
		if (defaultLocationUuid != null) {
			user.setUserProperty(OpenmrsConstants.USER_PROPERTY_DEFAULT_LOCATION, defaultLocationUuid);
		}
		return user;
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
		
		completeLessonsLeftBefore(enrollment, modules.subList(0, index));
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
	 * Leaving a lesson completes it, also when the student skips optional modules after it; an exercise
	 * stays open until it is done.
	 */
	private void completeLessonsLeftBefore(CourseEnrollment enrollment, List<CourseModule> modulesBefore) {
		for (ModuleProgress progress : dao.getModuleProgressByEnrollment(enrollment)) {
			CourseModule module = progress.getCourseModule();
			if (!progress.getCompleted() && module.getModuleType() == CourseModuleType.LESSON
			        && modulesBefore.contains(module)) {
				complete(progress);
			}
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
	
	/**
	 * An exercise is done once the student answered it, so that moving past it does not count it as
	 * done or, in the score, as wrong. A required exercise is done only once an answer was correct or
	 * used up the only try.
	 */
	private boolean exerciseIsDone(CourseEnrollment enrollment, CourseModule courseModule) {
		boolean needsCorrectAnswer = courseModule.getRequired() && courseModule.getExercise().getAllowRetry();
		return exerciseDao.getExerciseAttempts(enrollment, courseModule.getExercise()).stream()
		        .anyMatch(attempt -> attempt.getStatus() == ExerciseAttemptStatus.COMPLETED && attempt.getCorrect() != null
		                && (Boolean.TRUE.equals(attempt.getCorrect()) || !needsCorrectAnswer));
	}
	
	private ModuleProgress markCompleted(CourseEnrollment enrollment, CourseModule courseModule) {
		ModuleProgress progress = dao.getModuleProgress(enrollment, courseModule);
		if (progress == null) {
			progress = newProgress(enrollment, courseModule);
		}
		if (!progress.getCompleted()) {
			complete(progress);
		}
		return progress;
	}
	
	private void complete(ModuleProgress progress) {
		progress.setCompleted(true);
		progress.setDateCompleted(new Date());
		dao.saveModuleProgress(progress);
	}
	
	/**
	 * Recomputes the progress from the completed modules, so that a manager's try-out follows changes
	 * to the draft. The course is completed once all of its required modules are, and stays completed;
	 * a course without required modules needs all of its modules.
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
		enrollment.setDateExpires(enrollment.calculateDateExpires());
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
		enrollment.setDateExpires(null);
		enrollment.setRevoked(false);
	}
	
	private CourseCompletion newCompletion(CourseEnrollment enrollment) {
		CourseCompletion completion = new CourseCompletion();
		completion.setEnrollment(enrollment);
		completion.setDateCompleted(enrollment.getDateCompleted());
		completion.setScore(enrollment.getScore());
		completion.setPassMark(enrollment.getPassMark());
		completion.setPassed(enrollment.getPassed());
		completion.setDateExpires(enrollment.getDateExpires());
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
		CourseCompletion completion = findCourseCompletion(verificationCode);
		EnrollmentAccess.requireSelfOrCompletionReader(completion != null ? completion.getUser() : null);
		return completion;
	}
	
	private CourseCompletion findCourseCompletion(String verificationCode) {
		// People copy a code with spaces or dashes, as in groups, which are not part of it.
		String code = StringUtils.defaultString(verificationCode).replaceAll("[\\s\\p{Z}\\p{Pd}\\p{Cf}]", "");
		return dao.getCourseCompletionByVerificationCode(code.toUpperCase(Locale.ROOT));
	}
	
	@Override
	@Transactional(readOnly = true)
	public Certificate getCertificate(String verificationCode, Locale locale) {
		CourseCompletion completion = findCourseCompletion(verificationCode);
		return completion == null || completion.getStatus() == CertificateStatus.NOT_PASSED ? null
		        : new Certificate(completion, locale);
	}
	
	@Override
	public CourseCompletion revokeCertificate(CourseCompletion completion, String reason) {
		if (StringUtils.isBlank(reason)) {
			throw new TrainingRuleException("training.certificate.revoke.reason.required");
		}
		dao.lockCourseEnrollment(completion.getEnrollment());
		dao.refreshCourseCompletion(completion);
		if (completion.getStatus() == CertificateStatus.NOT_PASSED || completion.getDateRevoked() != null) {
			throw new TrainingRuleException("training.certificate.revoke.none");
		}
		completion.setDateRevoked(new Date());
		completion.setRevokedBy(Context.getAuthenticatedUser());
		completion.setRevokeReason(reason.trim());
		ValidateUtil.validate(completion);
		return saveRevoked(completion, true);
	}
	
	@Override
	public CourseCompletion restoreCertificate(CourseCompletion completion) {
		dao.lockCourseEnrollment(completion.getEnrollment());
		dao.refreshCourseCompletion(completion);
		completion.setDateRevoked(null);
		completion.setRevokedBy(null);
		completion.setRevokeReason(null);
		return saveRevoked(completion, false);
	}
	
	/**
	 * Saves the certificate, and keeps the enrollment in step if this is its current completion.
	 */
	private CourseCompletion saveRevoked(CourseCompletion completion, boolean revoked) {
		CourseEnrollment enrollment = completion.getEnrollment();
		if (enrollment.getDateCompleted() != null && completion.equals(dao.getLatestCourseCompletion(enrollment))) {
			enrollment.setRevoked(revoked);
			dao.saveCourseEnrollment(enrollment);
		}
		return dao.saveCourseCompletion(completion);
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
