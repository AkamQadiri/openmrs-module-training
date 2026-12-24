/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.training.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.openmrs.module.training.api.TrainingCourseServiceTest.DAO_DATASET;
import static org.openmrs.module.training.api.TrainingCourseServiceTest.SERVICE_DATASET;
import static org.openmrs.module.training.api.TrainingCourseServiceTest.STUDENT;
import static org.openmrs.module.training.api.util.TrainingPrivilegeConstants.MANAGE_COURSES;
import static org.openmrs.module.training.api.util.TrainingPrivilegeConstants.TAKE_COURSES;
import static org.openmrs.module.training.api.util.TrainingPrivilegeConstants.VIEW_ANALYTICS;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openmrs.Location;
import org.openmrs.Person;
import org.openmrs.PersonName;
import org.openmrs.Role;
import org.openmrs.User;
import org.openmrs.api.APIAuthenticationException;
import org.openmrs.api.PasswordException;
import org.openmrs.api.ValidationException;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.TrainingModuleActivator;
import org.openmrs.module.training.api.dao.TrainingEnrollmentDao;
import org.openmrs.module.training.api.impl.TrainingEnrollmentServiceImpl;
import org.openmrs.module.training.api.util.InThreadTrainingDaemon;
import org.openmrs.module.training.api.util.TrainingRoleConstants;
import org.openmrs.module.training.model.Course;
import org.openmrs.module.training.model.CourseCompletion;
import org.openmrs.module.training.model.CourseEnrollment;
import org.openmrs.module.training.model.CourseFeedback;
import org.openmrs.module.training.model.CourseModule;
import org.openmrs.module.training.model.CourseModuleType;
import org.openmrs.module.training.model.EnrollmentStatus;
import org.openmrs.module.training.model.Exercise;
import org.openmrs.module.training.model.ExerciseAttempt;
import org.openmrs.module.training.model.ModuleProgress;
import org.openmrs.test.jupiter.BaseModuleContextSensitiveTest;
import org.openmrs.util.OpenmrsConstants;
import org.openmrs.util.PrivilegeConstants;
import org.openmrs.util.RoleConstants;
import org.springframework.beans.factory.annotation.Autowired;

public class TrainingEnrollmentServiceTest extends BaseModuleContextSensitiveTest {
	
	/** Completes the student's two required modules before exercise 3, which allows one try. */
	private static final String COMPLETED_PREREQUISITES_DATASET = "org/openmrs/module/training/include/TrainingCompletedPrerequisitesDataset.xml";
	
	private TrainingEnrollmentService service;
	
	private TrainingCourseService courseService;
	
	@Autowired
	private TrainingEnrollmentDao enrollmentDao;
	
	private final InThreadTrainingDaemon daemon = new InThreadTrainingDaemon();
	
	@BeforeEach
	public void setUp() {
		executeDataSet(DAO_DATASET);
		executeDataSet(SERVICE_DATASET);
		service = Context.getService(TrainingEnrollmentService.class);
		InThreadTrainingDaemon.<TrainingEnrollmentServiceImpl> implementationOf(service).setDaemon(daemon);
		courseService = Context.getService(TrainingCourseService.class);
		Context.becomeUser(STUDENT);
	}
	
	@AfterEach
	public void restoreDaemon() {
		InThreadTrainingDaemon.<TrainingEnrollmentServiceImpl> implementationOf(service)
		        .setDaemon(InThreadTrainingDaemon.realDaemon());
	}
	
	@Test
	public void getCourseEnrollmentByUuid_shouldRejectAnotherUsersEnrollment() {
		assertThrows(APIAuthenticationException.class,
		    () -> service.getCourseEnrollmentByUuid("n0000000-0000-0000-0000-000000000003"));
	}
	
	@Test
	public void getCourseEnrollments_shouldRejectAllUsersWithoutTheAnalyticsPrivilege() {
		assertThrows(APIAuthenticationException.class, () -> service.getCourseEnrollments(null, null, null, null, null));
	}
	
	@Test
	public void getAssignedEnrollments_shouldRejectAUserWithoutTheAnalyticsPrivilege() {
		assertThrows(APIAuthenticationException.class,
		    () -> service.getAssignedEnrollments(assigned(null, null), null, null, null));
	}
	
	@Test
	public void assignCourse_shouldAcceptACourseDueTodayThatIsNotOverdueYet() {
		Context.addProxyPrivilege(MANAGE_COURSES);
		Context.addProxyPrivilege(VIEW_ANALYTICS);
		Course course = courseService.getCourseByUuid("c0000000-0000-0000-0000-000000000001");
		
		service.assignCourse(course, Collections.singletonList(Context.getAuthenticatedUser()), LocalDate.now());
		
		assertTrue(service.getAssignedEnrollments(assigned(course, null), EnrollmentStatus.OVERDUE, null, null).isEmpty());
	}
	
	@Test
	public void getAssignedEnrollments_shouldKeepTheAssignmentsOfARetiredCourse() {
		Context.addProxyPrivilege(VIEW_ANALYTICS);
		CourseEnrollment overdue = service.getCourseEnrollmentByUuid("n0000000-0000-0000-0000-000000000001");
		overdue.setAssignedBy(Context.getUserService().getUser(1));
		overdue.setDateDue(LocalDate.now().minusDays(1));
		// An old version of the course, retired after a new version replaced it, which students can still finish.
		overdue.getCourse().setRetired(true);
		
		assertEquals(Collections.singletonList(overdue),
		    service.getAssignedEnrollments(assigned(null, null), EnrollmentStatus.OVERDUE, null, null));
		assertEquals(1, service.getCountOfAssignedEnrollments(assigned(null, null), EnrollmentStatus.OVERDUE));
	}
	
	@Test
	public void getAssignedEnrollments_shouldFindTheAssignedEnrollmentsByRoleAndStatus() {
		Context.addProxyPrivilege(VIEW_ANALYTICS);
		User assigner = Context.getUserService().getUser(1);
		CourseEnrollment overdue = service.getCourseEnrollmentByUuid("n0000000-0000-0000-0000-000000000001");
		overdue.setAssignedBy(assigner);
		overdue.setDateDue(LocalDate.now().minusDays(1));
		CourseEnrollment completed = service.getCourseEnrollmentByUuid("n0000000-0000-0000-0000-000000000003");
		completed.setAssignedBy(assigner);
		completed.setDateCompleted(new Date());
		completed.setScore(80);
		completed.setPassMark(80);
		completed.setPassed(true);
		Role provider = Context.getUserService().getRole(RoleConstants.PROVIDER);
		completed.getUser().addRole(provider);
		
		// The one that is due comes first, and the enrollment nobody assigned is left out.
		assertEquals(Arrays.asList(overdue, completed),
		    service.getAssignedEnrollments(assigned(null, null), null, null, null));
		assertEquals(2, service.getCountOfAssignedEnrollments(assigned(null, null), null));
		assertEquals(Collections.singletonList(overdue),
		    service.getAssignedEnrollments(assigned(null, null), EnrollmentStatus.OVERDUE, null, null));
		// Each enrollment has one status, as the report's status column shows it.
		assertEquals(Collections.emptyList(),
		    service.getAssignedEnrollments(assigned(null, null), EnrollmentStatus.NOT_STARTED, null, null));
		assertEquals(Collections.emptyList(),
		    service.getAssignedEnrollments(assigned(null, null), EnrollmentStatus.IN_PROGRESS, null, null));
		assertEquals(Collections.singletonList(completed),
		    service.getAssignedEnrollments(assigned(null, null), EnrollmentStatus.COMPLETED, null, null));
		assertEquals(Collections.emptyList(),
		    service.getAssignedEnrollments(assigned(null, null), EnrollmentStatus.NOT_PASSED, null, null));
		completed.setScore(79);
		completed.setPassed(false);
		assertEquals(Collections.singletonList(completed),
		    service.getAssignedEnrollments(assigned(null, null), EnrollmentStatus.NOT_PASSED, null, null));
		assertEquals(Collections.emptyList(),
		    service.getAssignedEnrollments(assigned(null, null), EnrollmentStatus.COMPLETED, null, null));
		assertEquals(Collections.singletonList(completed),
		    service.getAssignedEnrollments(assigned(null, provider), null, null, null));
		assertEquals(1, service.getCountOfAssignedEnrollments(assigned(null, provider), null));
	}
	
	@Test
	public void getCountsOfAssignedEnrollmentsByStatus_shouldCountEachStatusWithinTheFilters() {
		Context.addProxyPrivilege(VIEW_ANALYTICS);
		User assigner = Context.getUserService().getUser(1);
		CourseEnrollment overdue = service.getCourseEnrollmentByUuid("n0000000-0000-0000-0000-000000000001");
		overdue.setAssignedBy(assigner);
		overdue.setDateDue(LocalDate.now().minusDays(1));
		CourseEnrollment completed = service.getCourseEnrollmentByUuid("n0000000-0000-0000-0000-000000000003");
		completed.setAssignedBy(assigner);
		completed.setDateCompleted(new Date());
		Role provider = Context.getUserService().getRole(RoleConstants.PROVIDER);
		completed.getUser().addRole(provider);
		
		Map<EnrollmentStatus, Long> counts = service.getCountsOfAssignedEnrollmentsByStatus(assigned(null, null));
		
		assertEquals(1, counts.get(EnrollmentStatus.OVERDUE));
		assertEquals(1, counts.get(EnrollmentStatus.COMPLETED));
		assertEquals(0, counts.get(EnrollmentStatus.NOT_STARTED));
		assertEquals(0, counts.get(EnrollmentStatus.IN_PROGRESS));
		assertEquals(0, counts.get(EnrollmentStatus.NOT_PASSED));
		assertEquals(0,
		    service.getCountsOfAssignedEnrollmentsByStatus(assigned(null, provider)).get(EnrollmentStatus.OVERDUE));
	}
	
	@Test
	public void getAssignedEnrollments_shouldFindTheCoursesCompletedBetweenTwoDays() {
		Context.addProxyPrivilege(VIEW_ANALYTICS);
		CourseEnrollment completed = service.getCourseEnrollmentByUuid("n0000000-0000-0000-0000-000000000003");
		completed.setAssignedBy(Context.getUserService().getUser(1));
		completed.setDateCompleted(new Date());
		CourseEnrollment open = service.getCourseEnrollmentByUuid("n0000000-0000-0000-0000-000000000001");
		open.setAssignedBy(completed.getAssignedBy());
		AssignedEnrollmentCriteria criteria = assigned(null, null);
		
		criteria.setCompletedFrom(LocalDate.now());
		criteria.setCompletedTo(LocalDate.now());
		assertEquals(Collections.singletonList(completed), service.getAssignedEnrollments(criteria, null, null, null));
		criteria.setCompletedFrom(null);
		criteria.setCompletedTo(LocalDate.of(9999, 12, 31));
		assertEquals(Collections.singletonList(completed), service.getAssignedEnrollments(criteria, null, null, null));
		criteria.setCompletedTo(LocalDate.now().minusDays(1));
		criteria.setCompletedFrom(null);
		assertEquals(Collections.emptyList(), service.getAssignedEnrollments(criteria, null, null, null));
	}
	
	@Test
	public void getAssignableRoles_shouldListTheRolesWithoutThePrivilegeToManageRoles() {
		Context.addProxyPrivilege(VIEW_ANALYTICS);
		List<String> names = service.getAssignableRoles().stream().map(Role::getName).collect(Collectors.toList());
		Context.removeProxyPrivilege(VIEW_ANALYTICS);
		
		assertTrue(names.contains("Training Test Student"));
		assertFalse(names.contains(RoleConstants.AUTHENTICATED));
		assertFalse(names.contains(RoleConstants.ANONYMOUS));
		assertEquals(names.stream().sorted().collect(Collectors.toList()), names);
	}
	
	@Test
	public void getAssignableRoles_shouldRejectAStudent() {
		assertThrows(APIAuthenticationException.class, () -> service.getAssignableRoles());
	}
	
	@Test
	public void createStudent_shouldHaveTheDaemonSaveAStudentForAnInstructorWithoutThePrivilegesToAddPeopleOrUsers() {
		User instructor = becomeInstructor();
		Location location = Context.getLocationService().getLocation(1);
		
		User student = service.createStudent("nadia", "Shared123", "Nadia", "", "F", location);
		assertEquals(1, daemon.getRuns());
		
		assertEquals(Collections.singleton(TrainingRoleConstants.STUDENT),
		    student.getRoles().stream().map(Role::getName).collect(Collectors.toSet()));
		assertEquals(instructor, student.getCreator());
		assertEquals(instructor, student.getPerson().getPersonCreator());
		assertEquals(instructor, student.getPersonName().getCreator());
		assertEquals("Nadia", student.getPersonName().getGivenName());
		assertNull(student.getPersonName().getFamilyName());
		assertEquals("F", student.getPerson().getGender());
		assertEquals("true", student.getUserProperty(OpenmrsConstants.USER_PROPERTY_CHANGE_PASSWORD));
		assertEquals(location.getUuid(), student.getUserProperty(OpenmrsConstants.USER_PROPERTY_DEFAULT_LOCATION));
	}
	
	@Test
	public void createStudent_shouldRejectACallerWhoCannotManageCourses() {
		assertThrows(APIAuthenticationException.class,
		    () -> service.createStudent("nadia", "Shared123", "Nadia", null, "F", null));
	}
	
	@Test
	public void createStudent_shouldRejectACallerWithoutThePrivilegesOfTheStudentRole() {
		authenticate();
		new TrainingModuleActivator().started();
		Context.becomeUser(STUDENT);
		Context.addProxyPrivilege(MANAGE_COURSES);
		
		assertThrows(TrainingRuleException.class,
		    () -> service.createStudent("nadia", "Shared123", "Nadia", null, "F", null));
		assertEquals(0, daemon.getRuns());
	}
	
	@Test
	public void createStudent_shouldRejectInvalidDataBeforeTheDaemonSavesAnything() {
		becomeInstructor();
		Location retired = Context.getLocationService().getLocation(1);
		retired.setRetired(true);
		
		assertThrows(TrainingRuleException.class,
		    () -> service.createStudent("admin", "Shared123", "Nadia", null, "F", null));
		assertThrows(TrainingRuleException.class, () -> service.createStudent(" ", "Shared123", "Nadia", null, "F", null));
		assertThrows(TrainingRuleException.class, () -> service.createStudent("nadia", "", "Nadia", null, "F", null));
		assertThrows(TrainingRuleException.class,
		    () -> service.createStudent("nadia", "Shared123", "Nadia", null, null, null));
		assertThrows(TrainingRuleException.class,
		    () -> service.createStudent("nadia", "Shared123", "Nadia", null, "f", null));
		assertThrows(TrainingRuleException.class,
		    () -> service.createStudent("nadia", "Shared123", "Nadia", null, "F", retired));
		assertThrows(ValidationException.class,
		    () -> service.createStudent("na dia", "Shared123", "Nadia", null, "F", null));
		assertThrows(ValidationException.class, () -> service.createStudent("nadia", "Shared123", " ", null, "F", null));
		assertThrows(PasswordException.class, () -> service.createStudent("nadia", "short", "Nadia", null, "F", null));
		assertEquals(0, daemon.getRuns());
	}
	
	@Test
	public void createStudent_shouldRefuseAUsernameAnotherRequestTookWhileItWaitedForTheDaemon() {
		becomeInstructor();
		InThreadTrainingDaemon.<TrainingEnrollmentServiceImpl> implementationOf(service)
		        .setDaemon(new InThreadTrainingDaemon() {
			        
			        @Override
			        public <T> T runAndWait(Supplier<T> work) {
				        super.runAndWait(() -> {
					        Person person = new Person();
					        person.addName(new PersonName("Nadia", null, "Other"));
					        person.setGender("F");
					        Context.getPersonService().savePerson(person);
					        User other = new User(person);
					        other.setUsername("nadia");
					        return Context.getUserService().createUser(other, "Other1234");
				        });
				        return super.runAndWait(work);
			        }
		        });
		
		assertThrows(TrainingRuleException.class,
		    () -> service.createStudent("nadia", "Shared123", "Nadia", null, "F", null));
	}
	
	/**
	 * Signs in as a new user with the module's instructor role, which has no privilege to add people or
	 * users.
	 */
	private User becomeInstructor() {
		authenticate();
		new TrainingModuleActivator().started();
		Person person = new Person();
		person.addName(new PersonName("Ines", null, "Instructor"));
		person.setGender("F");
		Context.getPersonService().savePerson(person);
		User instructor = new User(person);
		instructor.setUsername("instructor");
		instructor.addRole(Context.getUserService().getRole(TrainingRoleConstants.INSTRUCTOR));
		Context.getUserService().createUser(instructor, "Instruct123");
		Context.becomeUser(instructor.getSystemId());
		assertTrue(Context.hasPrivilege(MANAGE_COURSES));
		assertFalse(Context.hasPrivilege(PrivilegeConstants.ADD_PERSONS));
		assertFalse(Context.hasPrivilege(PrivilegeConstants.ADD_USERS));
		return Context.getAuthenticatedUser();
	}
	
	@Test
	public void getCourseEnrollments_shouldReturnTheStudentsOwnEnrollments() {
		assertEquals(1, service.getCourseEnrollments(Context.getAuthenticatedUser(), null, null, null, null).size());
	}
	
	@Test
	public void startModule_shouldRejectAModuleWhoseRequiredPredecessorIsNotCompleted() {
		CourseEnrollment enrollment = studentEnrollment();
		CourseModule lesson = courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000001");
		assertThrows(TrainingRuleException.class, () -> service.startModule(enrollment, lesson));
	}
	
	@Test
	public void startModule_shouldRecordTheModuleAsLastAccessed() {
		CourseEnrollment enrollment = studentEnrollment();
		CourseModule exercise = courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000002");
		ModuleProgress progress = service.startModule(enrollment, exercise);
		assertEquals(exercise, progress.getCourseModule());
		assertEquals(exercise, enrollment.getLastAccessedModule());
	}
	
	@Test
	public void completeModule_shouldNotCompleteARequiredExerciseThatWasNotDone() {
		CourseEnrollment enrollment = studentEnrollment();
		CourseModule exercise = courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000002");
		assertThrows(TrainingRuleException.class, () -> service.completeModule(enrollment, exercise));
	}
	
	@Test
	public void completeModule_shouldRejectAnotherUsersEnrollment() {
		Context.addProxyPrivilege(VIEW_ANALYTICS);
		CourseEnrollment enrollment = service.getCourseEnrollmentByUuid("n0000000-0000-0000-0000-000000000003");
		Context.removeProxyPrivilege(VIEW_ANALYTICS);
		CourseModule lesson = courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000001");
		assertThrows(APIAuthenticationException.class, () -> service.completeModule(enrollment, lesson));
	}
	
	@Test
	public void startModule_shouldCompleteAnExerciseTheStudentCanNoLongerRetry() {
		CourseEnrollment enrollment = service
		        .enrollInCourse(courseService.getCourseByUuid("c0000000-0000-0000-0000-000000000001"));
		CourseModule exercise = courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000002");
		CourseModule lesson = courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000001");
		TrainingExerciseService exerciseService = Context.getService(TrainingExerciseService.class);
		service.startModule(enrollment, exercise);
		exerciseService.submitExerciseAttempt(exerciseService.startExerciseAttempt(enrollment, exercise.getExercise()),
		    "{\"answer\":true}");
		
		exercise.getExercise().setAllowRetry(false);
		service.startModule(enrollment, exercise);
		service.startModule(enrollment, lesson);
		
		assertTrue(service.getModuleProgress(enrollment).stream()
		        .anyMatch(p -> p.getCourseModule().equals(exercise) && p.getCompleted()));
	}
	
	@Test
	public void startModule_shouldCompleteTheLessonTheStudentMovesOnFrom() {
		CourseEnrollment enrollment = service
		        .enrollInCourse(courseService.getCourseByUuid("c0000000-0000-0000-0000-000000000001"));
		CourseModule exercise = courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000002");
		CourseModule lesson = courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000001");
		CourseModule nextExercise = courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000004");
		
		service.startModule(enrollment, exercise);
		assertThrows(TrainingRuleException.class, () -> service.startModule(enrollment, lesson));
		
		markExerciseOneDone(enrollment);
		service.startModule(enrollment, lesson);
		service.startModule(enrollment, nextExercise);
		
		assertTrue(service.getModuleProgress(enrollment).stream()
		        .anyMatch(p -> p.getCourseModule().equals(lesson) && p.getCompleted()));
		assertEquals(66, enrollment.getProgressPercentage());
	}
	
	@Test
	public void startModule_shouldCompleteTheLessonTheStudentLeftWhenSkippingAnOptionalModuleAfterIt() {
		CourseEnrollment enrollment = service
		        .enrollInCourse(courseService.getCourseByUuid("c0000000-0000-0000-0000-000000000001"));
		CourseModule lesson = courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000001");
		CourseModule optionalExercise = courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000002");
		CourseModule requiredExercise = courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000004");
		lesson.setSortWeight(0);
		optionalExercise.setSortWeight(1);
		optionalExercise.setRequired(false);
		
		service.startModule(enrollment, lesson);
		service.startModule(enrollment, requiredExercise);
		
		assertTrue(service.getModuleProgress(enrollment).stream()
		        .anyMatch(p -> p.getCourseModule().equals(lesson) && p.getCompleted()));
	}
	
	@Test
	public void completeModule_shouldRejectAModuleWhoseRequiredPredecessorIsNotCompleted() {
		CourseModule lesson = courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000001");
		assertThrows(TrainingRuleException.class, () -> service.completeModule(studentEnrollment(), lesson));
	}
	
	@Test
	public void completeModule_shouldCompleteTheCourseWhenOnlyOptionalModulesAreLeft() {
		CourseEnrollment enrollment = studentEnrollment();
		courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000004").setRequired(false);
		markExerciseOneDone(enrollment);
		service.startModule(enrollment, courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000001"));
		assertEquals(50, enrollment.getProgressPercentage());
		
		service.startModule(enrollment, courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000004"));
		
		assertEquals(100, enrollment.getProgressPercentage());
		assertNotNull(enrollment.getDateCompleted());
	}
	
	@Test
	public void startModule_shouldRecomputeTheProgressWhenAModuleWasAddedToACompletedCourse() {
		executeDataSet("org/openmrs/module/training/include/TrainingCompletedPrerequisitesDataset.xml");
		CourseEnrollment enrollment = studentEnrollment();
		TrainingExerciseService exerciseService = Context.getService(TrainingExerciseService.class);
		exerciseService.submitExerciseAttempt(exerciseService.startExerciseAttempt(enrollment,
		    exerciseService.getExerciseByUuid("e0000000-0000-0000-0000-000000000003")), "{\"answer\":true}");
		assertEquals(100, enrollment.getProgressPercentage());
		
		Context.addProxyPrivilege(MANAGE_COURSES);
		CourseModule added = new CourseModule();
		added.setCourse(enrollment.getCourse());
		added.setModuleType(CourseModuleType.LESSON);
		added.setLesson(
		    Context.getService(TrainingLessonService.class).getLessonByUuid("l0000000-0000-0000-0000-000000000001"));
		added.setSortWeight(4);
		courseService.saveCourseModule(added);
		Context.removeProxyPrivilege(MANAGE_COURSES);
		
		service.startModule(enrollment, courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000001"));
		
		assertEquals(75, enrollment.getProgressPercentage());
		assertNotNull(enrollment.getDateCompleted());
	}
	
	@Test
	public void enrollInCourse_shouldRejectAnUnpublishedCourse() {
		Context.addProxyPrivilege(MANAGE_COURSES);
		Course course = courseService.getCourseByUuid("c0000000-0000-0000-0000-000000000002");
		Context.removeProxyPrivilege(MANAGE_COURSES);
		assertThrows(TrainingRuleException.class, () -> service.enrollInCourse(course));
	}
	
	@Test
	public void enrollInCourse_shouldRejectAMissingCourse() {
		assertThrows(TrainingRuleException.class, () -> service.enrollInCourse(null));
	}
	
	@Test
	public void enrollInCourse_shouldRejectARetiredCourse() {
		Course course = courseService.getCourseByUuid("c0000000-0000-0000-0000-000000000003");
		assertThrows(TrainingRuleException.class, () -> service.enrollInCourse(course));
	}
	
	@Test
	public void enrollInCourse_shouldReturnTheExistingEnrollmentInACourseThatWasUnpublished() {
		Course course = courseService.getCourseByUuid("c0000000-0000-0000-0000-000000000001");
		course.setPublished(false);
		assertEquals(studentEnrollment(), service.enrollInCourse(course));
	}
	
	@Test
	public void enrollInCourse_shouldGiveAManagerATestEnrollmentInAnUnpublishedCourseThatAnalyticsLeaveOut() {
		Context.addProxyPrivilege(MANAGE_COURSES);
		Context.addProxyPrivilege(VIEW_ANALYTICS);
		Course course = courseService.getCourseByUuid("c0000000-0000-0000-0000-000000000002");
		
		CourseEnrollment enrollment = service.enrollInCourse(course);
		
		assertTrue(enrollment.getTest());
		assertFalse(service.getCourseEnrollments(null, course, null, null, null).contains(enrollment));
	}
	
	@Test
	public void enrollInCourse_shouldStartAManagersTestRunAfreshOnceTheCourseIsPublished() {
		Context.addProxyPrivilege(MANAGE_COURSES);
		Course course = courseService.getCourseByUuid("c0000000-0000-0000-0000-000000000002");
		CourseEnrollment testRun = service.enrollInCourse(course);
		testRun.setProgressPercentage(40);
		Date tryOutStarted = new Date(0);
		testRun.setDateEnrolled(tryOutStarted);
		course.setPublished(true);
		Context.flushSession();
		
		CourseEnrollment enrollment = service.enrollInCourse(course);
		
		assertEquals(testRun, enrollment);
		assertFalse(enrollment.getTest());
		assertEquals(0, enrollment.getProgressPercentage());
		assertTrue(enrollment.getDateEnrolled().after(tryOutStarted));
	}
	
	@Test
	public void enrollInCourse_shouldKeepAManagersTestRunInACourseThatWasPublishedAndThenRetired() {
		Context.addProxyPrivilege(MANAGE_COURSES);
		Course course = courseService.getCourseByUuid("c0000000-0000-0000-0000-000000000002");
		CourseEnrollment testRun = service.enrollInCourse(course);
		testRun.setProgressPercentage(40);
		course.setPublished(true);
		course.setRetired(true);
		Context.flushSession();
		
		CourseEnrollment enrollment = service.enrollInCourse(course);
		
		assertTrue(enrollment.getTest());
		assertEquals(40, enrollment.getProgressPercentage());
	}
	
	@Test
	public void assignCourse_shouldAssignTheExistingEnrollmentWithTheDueDate() {
		Context.addProxyPrivilege(MANAGE_COURSES);
		User student = Context.getAuthenticatedUser();
		LocalDate dateDue = LocalDate.of(2099, 12, 31);
		
		List<CourseEnrollment> enrollments = service
		        .assignCourse(courseService.getCourseByUuid("c0000000-0000-0000-0000-000000000001"),
		            Collections.singletonList(student), dateDue)
		        .getAssigned();
		
		assertEquals(Collections.singletonList(studentEnrollment()), enrollments);
		assertEquals(student, enrollments.get(0).getAssignedBy());
		assertEquals(dateDue, enrollments.get(0).getDateDue());
	}
	
	@Test
	public void assignCourse_shouldLeaveAnAssignmentTheUserAlreadyHasAsItWas() {
		Context.addProxyPrivilege(MANAGE_COURSES);
		Course course = courseService.getCourseByUuid("c0000000-0000-0000-0000-000000000001");
		assertNull(studentEnrollment().getDateAssigned());
		Date before = new Date();
		LocalDate dateDue = LocalDate.of(2099, 1, 31);
		
		CourseEnrollment enrollment = service
		        .assignCourseToRole(course, Context.getUserService().getRole("Training Test Student"), dateDue).getAssigned()
		        .get(0);
		Date firstAssigned = enrollment.getDateAssigned();
		CourseAssignment again = service.assignCourse(course, Collections.singletonList(Context.getAuthenticatedUser()),
		    null);
		
		assertFalse(firstAssigned.before(before));
		assertTrue(again.getAssigned().isEmpty());
		assertEquals(Collections.singletonList(enrollment), again.getAlreadyAssigned());
		// The database keeps whole seconds.
		assertEquals(firstAssigned.getTime() / 1000, enrollment.getDateAssigned().getTime() / 1000);
		assertEquals(dateDue, enrollment.getDateDue());
		
		service.unassignCourse(enrollment);
		service.assignCourse(course, Collections.singletonList(Context.getAuthenticatedUser()), null);
		assertNotNull(enrollment.getDateAssigned());
		assertNull(enrollment.getDateDue());
	}
	
	@Test
	public void assignCourse_shouldLeaveAnAssignmentMadeBeforeTheDateAssignedWasKeptAsItWas() {
		Context.addProxyPrivilege(MANAGE_COURSES);
		CourseEnrollment enrollment = studentEnrollment();
		LocalDate dateDue = LocalDate.of(2099, 1, 31);
		enrollment.setAssignedBy(Context.getAuthenticatedUser());
		enrollment.setDateDue(dateDue);
		
		CourseAssignment again = service.assignCourse(enrollment.getCourse(),
		    Collections.singletonList(enrollment.getUser()), LocalDate.of(2099, 3, 1));
		
		assertTrue(again.getAssigned().isEmpty());
		assertEquals(Collections.singletonList(enrollment), again.getAlreadyAssigned());
		assertEquals(dateDue, enrollment.getDateDue());
		assertNull(enrollment.getDateAssigned());
	}
	
	@Test
	public void assignCourse_shouldResetACompletedTestEnrollment() {
		executeDataSet(COMPLETED_PREREQUISITES_DATASET);
		CourseEnrollment enrollment = studentEnrollment();
		enrollment.setTest(true);
		answerExerciseThree(enrollment);
		assertNotNull(enrollment.getDateCompleted());
		
		Context.addProxyPrivilege(MANAGE_COURSES);
		service.assignCourse(enrollment.getCourse(), Collections.singletonList(enrollment.getUser()), null);
		
		assertFalse(enrollment.getTest());
		assertNull(enrollment.getDateCompleted());
		assertEquals(0, enrollment.getProgressPercentage());
		assertTrue(service.getModuleProgress(enrollment).isEmpty());
		assertTrue(Context.getService(TrainingExerciseService.class).getExerciseAttempts(enrollment).isEmpty());
	}
	
	@Test
	public void assignCourse_shouldRejectAUserWhoCannotTakeCourses() {
		Context.addProxyPrivilege(MANAGE_COURSES);
		Course course = courseService.getCourseByUuid("c0000000-0000-0000-0000-000000000001");
		User noTrainingRole = Context.getUserService().getUser(501);
		noTrainingRole.setRetired(false);
		
		assertThrows(TrainingRuleException.class,
		    () -> service.assignCourse(course, Collections.singletonList(noTrainingRole), null));
	}
	
	@Test
	public void assignCourse_shouldAssignAUserWhoTakesCoursesThroughTheAuthenticatedRoleWithoutThePrivilegeToGetRoles() {
		Context.addProxyPrivilege(MANAGE_COURSES);
		Context.addProxyPrivilege(PrivilegeConstants.GET_ROLES);
		Context.addProxyPrivilege(PrivilegeConstants.MANAGE_ROLES);
		Context.addProxyPrivilege(PrivilegeConstants.GET_PRIVILEGES);
		Role authenticated = Context.getUserService().getRole(RoleConstants.AUTHENTICATED);
		authenticated.addPrivilege(Context.getUserService().getPrivilege(TAKE_COURSES));
		Course course = courseService.getCourseByUuid("c0000000-0000-0000-0000-000000000001");
		User withoutTrainingRole = Context.getUserService().getUser(501);
		withoutTrainingRole.setRetired(false);
		Context.removeProxyPrivilege(PrivilegeConstants.GET_ROLES);
		Context.removeProxyPrivilege(PrivilegeConstants.MANAGE_ROLES);
		Context.removeProxyPrivilege(PrivilegeConstants.GET_PRIVILEGES);
		
		assertEquals(1,
		    service.assignCourse(course, Collections.singletonList(withoutTrainingRole), null).getAssigned().size());
	}
	
	@Test
	public void assignCourse_shouldMakeATestEnrollmentRealFromTheStart() {
		Context.addProxyPrivilege(MANAGE_COURSES);
		CourseEnrollment enrollment = studentEnrollment();
		enrollment.setTest(true);
		enrollment.setProgressPercentage(40);
		Date tryOutStarted = new Date(0);
		enrollment.setDateEnrolled(tryOutStarted);
		
		service.assignCourse(enrollment.getCourse(), Collections.singletonList(enrollment.getUser()), null);
		
		assertFalse(enrollment.getTest());
		assertEquals(0, enrollment.getProgressPercentage());
		assertTrue(enrollment.getDateEnrolled().after(tryOutStarted));
	}
	
	@Test
	public void assignCourse_shouldRejectAnUnpublishedCourse() {
		Context.addProxyPrivilege(MANAGE_COURSES);
		Course course = courseService.getCourseByUuid("c0000000-0000-0000-0000-000000000002");
		
		assertThrows(TrainingRuleException.class,
		    () -> service.assignCourse(course, Collections.singletonList(Context.getAuthenticatedUser()), null));
	}
	
	@Test
	public void assignCourseToRole_shouldAssignTheUsersWhoHaveTheRole() {
		Context.addProxyPrivilege(MANAGE_COURSES);
		Context.addProxyPrivilege(PrivilegeConstants.GET_ROLES);
		
		List<CourseEnrollment> enrollments = service
		        .assignCourseToRole(courseService.getCourseByUuid("c0000000-0000-0000-0000-000000000001"),
		            Context.getUserService().getRole("Training Test Student"), null)
		        .getAssigned();
		
		assertEquals(Collections.singletonList(studentEnrollment()), enrollments);
		assertNotNull(enrollments.get(0).getAssignedBy());
	}
	
	@Test
	public void assignCourseToRole_shouldLeaveOutUsersWhoHaveTheRoleOnlyThroughARoleThatInheritsIt() {
		Context.addProxyPrivilege(MANAGE_COURSES);
		Context.addProxyPrivilege(PrivilegeConstants.GET_ROLES);
		Context.addProxyPrivilege(PrivilegeConstants.MANAGE_ROLES);
		Context.addProxyPrivilege(PrivilegeConstants.EDIT_USERS);
		Role student = Context.getUserService().getRole("Training Test Student");
		Role instructor = new Role("Training Test Instructor", "Inherits the student role");
		instructor.setInheritedRoles(Collections.singleton(student));
		Context.getUserService().saveRole(instructor);
		User inheritsStudent = Context.getUserService().getUser(501);
		inheritsStudent.setRetired(false);
		inheritsStudent.addRole(instructor);
		Context.flushSession();
		// So that the student role reads the role that now inherits it.
		Context.clearSession();
		
		List<CourseEnrollment> enrollments = service
		        .assignCourseToRole(courseService.getCourseByUuid("c0000000-0000-0000-0000-000000000001"),
		            Context.getUserService().getRole("Training Test Student"), null)
		        .getAssigned();
		
		assertEquals(Collections.singletonList(studentEnrollment()), enrollments);
	}
	
	@Test
	public void assignCourse_shouldRejectADueDateInThePast() {
		Context.addProxyPrivilege(MANAGE_COURSES);
		Context.addProxyPrivilege(PrivilegeConstants.GET_ROLES);
		Course course = courseService.getCourseByUuid("c0000000-0000-0000-0000-000000000001");
		LocalDate yesterday = LocalDate.now().minusDays(1);
		
		assertThrows(TrainingRuleException.class,
		    () -> service.assignCourse(course, Collections.singletonList(Context.getAuthenticatedUser()), yesterday));
		assertThrows(TrainingRuleException.class,
		    () -> service.assignCourseToRole(course, Context.getUserService().getRole("Training Test Student"), yesterday));
		assertNull(studentEnrollment().getAssignedBy());
	}
	
	@Test
	public void unassignCourse_shouldTakeTheAssignmentAndDueDateOff() {
		Context.addProxyPrivilege(MANAGE_COURSES);
		CourseEnrollment enrollment = service
		        .assignCourse(courseService.getCourseByUuid("c0000000-0000-0000-0000-000000000001"),
		            Collections.singletonList(Context.getAuthenticatedUser()), LocalDate.of(2099, 12, 31))
		        .getAssigned().get(0);
		
		service.unassignCourse(enrollment);
		
		assertNull(enrollment.getAssignedBy());
		assertNull(enrollment.getDateDue());
	}
	
	@Test
	public void submitExerciseAttempt_shouldKeepTheScoreAndPassMarkTheCourseWasCompletedWith() {
		executeDataSet("org/openmrs/module/training/include/TrainingCompletedPrerequisitesDataset.xml");
		CourseEnrollment enrollment = studentEnrollment();
		enrollment.getCourse().setPassMark(40);
		TrainingExerciseService exerciseService = Context.getService(TrainingExerciseService.class);
		exerciseService.submitExerciseAttempt(exerciseService.startExerciseAttempt(enrollment,
		    exerciseService.getExerciseByUuid("e0000000-0000-0000-0000-000000000003")), "{\"answer\":true}");
		enrollment.getCourse().setPassMark(60);
		
		// Exercise 1 was completed without a graded attempt.
		assertNotNull(enrollment.getDateCompleted());
		assertEquals(50, enrollment.getScore());
		assertEquals(40, enrollment.getPassMark());
		assertTrue(enrollment.getPassed());
	}
	
	@Test
	public void saveCourseModule_shouldUpdateTheProgressOfEnrollmentsNotCompleted() {
		CourseEnrollment enrollment = studentEnrollment();
		markExerciseOneDone(enrollment);
		assertEquals(33, enrollment.getProgressPercentage());
		
		Context.addProxyPrivilege(MANAGE_COURSES);
		CourseModule exercise = courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000004");
		exercise.setRequired(false);
		courseService.saveCourseModule(exercise);
		Context.removeProxyPrivilege(MANAGE_COURSES);
		Context.refreshEntity(enrollment);
		
		assertEquals(50, enrollment.getProgressPercentage());
		assertNull(enrollment.getDateCompleted());
	}
	
	@Test
	public void voidCourseModule_shouldCompleteTheEnrollmentsThatHaveEveryModuleLeft() {
		executeDataSet("org/openmrs/module/training/include/TrainingCompletedPrerequisitesDataset.xml");
		Context.addProxyPrivilege(MANAGE_COURSES);
		courseService.voidCourseModule(courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000004"),
		    "Removed");
		Context.removeProxyPrivilege(MANAGE_COURSES);
		
		CourseEnrollment enrollment = studentEnrollment();
		Context.refreshEntity(enrollment);
		assertEquals(100, enrollment.getProgressPercentage());
		assertNotNull(enrollment.getDateCompleted());
		assertEquals(0, enrollment.getScore());
	}
	
	@Test
	public void resetModule_shouldLetTheStudentDoTheExerciseAgain() {
		CourseEnrollment enrollment = studentEnrollment();
		CourseModule exercise = courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000002");
		markExerciseOneDone(enrollment);
		service.startModule(enrollment, courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000001"));
		assertEquals(33, enrollment.getProgressPercentage());
		
		Context.addProxyPrivilege(MANAGE_COURSES);
		service.resetModule(enrollment, exercise);
		Context.removeProxyPrivilege(MANAGE_COURSES);
		
		assertEquals(0, enrollment.getProgressPercentage());
		assertFalse(service.getModuleProgress(enrollment).stream().anyMatch(p -> p.getCourseModule().equals(exercise)));
		assertTrue(Context.getService(TrainingExerciseService.class).getExerciseAttempts(enrollment).isEmpty());
	}
	
	@Test
	public void resetModule_shouldClearTheResultOfACompletedCourse() {
		executeDataSet("org/openmrs/module/training/include/TrainingCompletedPrerequisitesDataset.xml");
		CourseEnrollment enrollment = studentEnrollment();
		enrollment.getCourse().setPassMark(40);
		TrainingExerciseService exerciseService = Context.getService(TrainingExerciseService.class);
		exerciseService.submitExerciseAttempt(exerciseService.startExerciseAttempt(enrollment,
		    exerciseService.getExerciseByUuid("e0000000-0000-0000-0000-000000000003")), "{\"answer\":true}");
		
		Context.addProxyPrivilege(MANAGE_COURSES);
		service.resetModule(enrollment, courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000004"));
		Context.removeProxyPrivilege(MANAGE_COURSES);
		
		assertNull(enrollment.getDateCompleted());
		assertNull(enrollment.getScore());
		assertNull(enrollment.getPassMark());
	}
	
	@Test
	public void resetEnrollment_shouldLetTheStudentStartTheCourseOver() {
		CourseEnrollment enrollment = studentEnrollment();
		markExerciseOneDone(enrollment);
		service.startModule(enrollment, courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000001"));
		
		Context.addProxyPrivilege(MANAGE_COURSES);
		service.resetEnrollment(enrollment);
		Context.removeProxyPrivilege(MANAGE_COURSES);
		
		assertEquals(0, enrollment.getProgressPercentage());
		assertNull(enrollment.getLastAccessedModule());
		assertTrue(service.getModuleProgress(enrollment).isEmpty());
		assertTrue(Context.getService(TrainingExerciseService.class).getExerciseAttempts(enrollment).isEmpty());
	}
	
	@Test
	public void resetEnrollment_shouldLetTheStudentGiveFeedbackAgain() {
		CourseEnrollment enrollment = studentEnrollment();
		enrollment.setDateCompleted(new Date());
		courseService.saveCourseFeedback(feedback(enrollment));
		Context.flushSession();
		
		Context.addProxyPrivilege(MANAGE_COURSES);
		service.resetEnrollment(enrollment);
		Context.removeProxyPrivilege(MANAGE_COURSES);
		assertNull(courseService.getCourseFeedbackByEnrollment(enrollment));
		
		enrollment.setDateCompleted(new Date());
		CourseFeedback feedback = feedback(enrollment);
		courseService.saveCourseFeedback(feedback);
		Context.flushSession();
		assertEquals(feedback, courseService.getCourseFeedbackByEnrollment(enrollment));
	}
	
	private static CourseFeedback feedback(CourseEnrollment enrollment) {
		CourseFeedback feedback = new CourseFeedback();
		feedback.setEnrollment(enrollment);
		feedback.setClarityRating(4);
		feedback.setDifficultyRating(2);
		feedback.setUsefulnessRating(4);
		feedback.setOverallRating(4);
		return feedback;
	}
	
	@Test
	public void unassignCourse_shouldKeepProgressAnotherRequestSavedMeanwhile() {
		CourseEnrollment enrollment = studentEnrollment();
		Context.addProxyPrivilege(MANAGE_COURSES);
		service.assignCourse(enrollment.getCourse(), Collections.singletonList(enrollment.getUser()), null);
		Context.flushSession();
		Context.addProxyPrivilege(PrivilegeConstants.SQL_LEVEL_ACCESS);
		// The student's progress, saved by another request after this one loaded the enrollment.
		Context.getAdministrationService().executeSQL(
		    "update training_course_enrollment set progress_percentage = 77 where course_enrollment_id = 5", false);
		
		service.unassignCourse(enrollment);
		Context.removeProxyPrivilege(MANAGE_COURSES);
		Context.flushSession();
		
		List<List<Object>> rows = Context.getAdministrationService().executeSQL(
		    "select progress_percentage from training_course_enrollment where course_enrollment_id = 5", true);
		assertEquals(77, ((Number) rows.get(0).get(0)).intValue());
	}
	
	@Test
	public void resetEnrollment_shouldRefuseAnAttemptStartedBeforeTheReset() {
		CourseEnrollment enrollment = studentEnrollment();
		TrainingExerciseService exerciseService = Context.getService(TrainingExerciseService.class);
		ExerciseAttempt attempt = exerciseService.startExerciseAttempt(enrollment,
		    exerciseService.getExerciseByUuid("e0000000-0000-0000-0000-000000000001"));
		
		Context.addProxyPrivilege(MANAGE_COURSES);
		service.resetEnrollment(enrollment);
		Context.removeProxyPrivilege(MANAGE_COURSES);
		
		TrainingRuleException refused = assertThrows(TrainingRuleException.class,
		    () -> exerciseService.submitExerciseAttempt(attempt, "{\"answer\":false}"));
		assertEquals(Context.getMessageSourceService().getMessage("training.exercise.attempt.notInProgress"),
		    refused.getMessage());
	}
	
	@Test
	public void startModule_shouldNotCompleteAnOptionalExerciseTheStudentMovesOnFromWithoutAnswering() {
		CourseEnrollment enrollment = studentEnrollment();
		CourseModule exercise = courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000002");
		exercise.setRequired(false);
		
		service.startModule(enrollment, exercise);
		service.startModule(enrollment, courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000001"));
		
		assertFalse(isCompleted(enrollment, exercise));
		TrainingRuleException refused = assertThrows(TrainingRuleException.class,
		    () -> service.completeModule(enrollment, exercise));
		assertEquals(Context.getMessageSourceService().getMessage("training.courseModule.exercise.notAnswered"),
		    refused.getMessage());
	}
	
	@Test
	public void submitExerciseAttempt_shouldCompleteAnOptionalExerciseAnsweredWrongly() {
		CourseEnrollment enrollment = studentEnrollment();
		CourseModule exercise = courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000002");
		exercise.setRequired(false);
		
		answerExerciseOne(enrollment, false);
		
		assertTrue(isCompleted(enrollment, exercise));
	}
	
	@Test
	public void completeModule_shouldNotCompleteACourseWithoutRequiredModulesBeforeEveryExerciseIsAnswered() {
		CourseEnrollment enrollment = studentEnrollment();
		CourseModule skipped = courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000002");
		CourseModule lesson = courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000001");
		courseService.getCourseModulesByCourse(enrollment.getCourse()).forEach(module -> module.setRequired(false));
		TrainingExerciseService exerciseService = Context.getService(TrainingExerciseService.class);
		
		service.startModule(enrollment, skipped);
		service.startModule(enrollment, lesson);
		exerciseService.submitExerciseAttempt(exerciseService.startExerciseAttempt(enrollment,
		    exerciseService.getExerciseByUuid("e0000000-0000-0000-0000-000000000003")), "{\"answer\":true}");
		
		assertEquals(66, enrollment.getProgressPercentage());
		assertNull(enrollment.getDateCompleted());
		
		answerExerciseOne(enrollment, true);
		
		assertNotNull(enrollment.getDateCompleted());
		assertEquals(100, enrollment.getScore());
	}
	
	@Test
	public void saveCourseModule_shouldCompleteAnOpenEnrollmentAndLeaveItsResultAndProgressOnceCompleted() {
		executeDataSet(COMPLETED_PREREQUISITES_DATASET);
		CourseEnrollment enrollment = studentEnrollment();
		CourseModule exerciseThree = courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000004");
		CourseModule exerciseOne = courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000002");
		Context.addProxyPrivilege(MANAGE_COURSES);
		exerciseThree.setRequired(false);
		courseService.saveCourseModule(exerciseThree);
		Context.flushSession();
		Context.refreshEntity(enrollment);
		Date dateCompleted = enrollment.getDateCompleted();
		assertNotNull(dateCompleted);
		Integer score = enrollment.getScore();
		CourseCompletion completion = service.getCurrentCourseCompletion(enrollment);
		
		// Exercise 1 is done without a graded attempt, which an open enrollment would no longer count.
		exerciseOne.setRequired(false);
		courseService.saveCourseModule(exerciseOne);
		exerciseThree.setRequired(true);
		courseService.saveCourseModule(exerciseThree);
		Context.removeProxyPrivilege(MANAGE_COURSES);
		Context.flushSession();
		Context.refreshEntity(enrollment);
		
		assertEquals(dateCompleted, enrollment.getDateCompleted());
		assertEquals(score, enrollment.getScore());
		assertEquals(100, enrollment.getProgressPercentage());
		assertTrue(isCompleted(enrollment, exerciseOne));
		assertEquals(completion, service.getCurrentCourseCompletion(enrollment));
		assertEquals(Collections.singletonList(completion), service.getCourseCompletions(enrollment.getUser()));
	}
	
	@Test
	public void saveCourseModule_shouldCountAnExerciseAnsweredWronglyAsDoneOnlyWhileItIsOptional() {
		CourseEnrollment enrollment = studentEnrollment();
		CourseModule exercise = courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000002");
		answerExerciseOne(enrollment, false);
		assertFalse(isCompleted(enrollment, exercise));
		
		Context.addProxyPrivilege(MANAGE_COURSES);
		exercise.setRequired(false);
		courseService.saveCourseModule(exercise);
		assertTrue(isCompleted(enrollment, exercise));
		
		exercise.setRequired(true);
		courseService.saveCourseModule(exercise);
		Context.removeProxyPrivilege(MANAGE_COURSES);
		assertFalse(isCompleted(enrollment, exercise));
	}
	
	@Test
	public void completeModule_shouldKeepACompletedExerciseWhoseAnswerARegradeTurnedWrong() {
		CourseEnrollment enrollment = studentEnrollment();
		CourseModule exerciseModule = courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000002");
		answerExerciseOne(enrollment, true);
		Context.addProxyPrivilege(MANAGE_COURSES);
		TrainingExerciseService exerciseService = Context.getService(TrainingExerciseService.class);
		Exercise exercise = exerciseService.getExerciseByUuid("e0000000-0000-0000-0000-000000000001");
		exercise.setValidation("{\"correctAnswer\":true}");
		assertEquals(1, exerciseService.regradeExercise(exercise).getChanged());
		Context.removeProxyPrivilege(MANAGE_COURSES);
		
		assertTrue(service.completeModule(enrollment, exerciseModule).getCompleted());
	}
	
	@Test
	public void saveCourseModule_shouldKeepACompletedExerciseWhoseAnswerARegradeTurnedWrongWhenTheModuleMoves() {
		CourseEnrollment enrollment = studentEnrollment();
		CourseModule exerciseModule = courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000002");
		answerExerciseOne(enrollment, true);
		Context.addProxyPrivilege(MANAGE_COURSES);
		TrainingExerciseService exerciseService = Context.getService(TrainingExerciseService.class);
		Exercise exercise = exerciseService.getExerciseByUuid("e0000000-0000-0000-0000-000000000001");
		exercise.setValidation("{\"correctAnswer\":true}");
		exerciseService.regradeExercise(exercise);
		
		exerciseModule.setSortWeight(exerciseModule.getSortWeight() + 1);
		courseService.saveCourseModule(exerciseModule);
		Context.removeProxyPrivilege(MANAGE_COURSES);
		
		assertTrue(isCompleted(enrollment, exerciseModule));
	}
	
	@Test
	public void completeModule_shouldNotAddACompletionRecordToATestEnrollment() {
		executeDataSet(COMPLETED_PREREQUISITES_DATASET);
		CourseEnrollment enrollment = studentEnrollment();
		enrollment.setTest(true);
		
		answerExerciseThree(enrollment);
		
		assertNotNull(enrollment.getDateCompleted());
		assertNull(service.getCurrentCourseCompletion(enrollment));
	}
	
	@Test
	public void getCourseCompletions_shouldLeaveOutTheRecordsOfVoidedEnrollments() {
		executeDataSet(COMPLETED_PREREQUISITES_DATASET);
		CourseEnrollment enrollment = studentEnrollment();
		answerExerciseThree(enrollment);
		CourseCompletion completion = service.getCurrentCourseCompletion(enrollment);
		
		enrollment.setVoided(true);
		enrollment.setVoidReason("Enrolled by mistake");
		Context.flushSession();
		
		assertTrue(service.getCourseCompletions(enrollment.getUser()).isEmpty());
		Context.addProxyPrivilege(VIEW_ANALYTICS);
		assertNull(service.getCourseCompletionByVerificationCode(completion.getVerificationCode()));
		Context.removeProxyPrivilege(VIEW_ANALYTICS);
	}
	
	@Test
	public void completeModule_shouldAddACompletionRecordThatAResetKeeps() {
		executeDataSet(COMPLETED_PREREQUISITES_DATASET);
		CourseEnrollment enrollment = studentEnrollment();
		enrollment.getCourse().setPassMark(40);
		answerExerciseThree(enrollment);
		CourseCompletion first = service.getCurrentCourseCompletion(enrollment);
		
		assertEquals(enrollment.getDateCompleted(), first.getDateCompleted());
		assertEquals(enrollment.getUser(), first.getUser());
		assertEquals(enrollment.getCourse(), first.getCourse());
		assertEquals(50, first.getScore());
		assertEquals(40, first.getPassMark());
		assertTrue(first.getPassed());
		assertTrue(first.getVerificationCode().matches("[23456789ABCDEFGHJKMNPQRSTUVWXYZ]{10}"),
		    first.getVerificationCode());
		
		Context.addProxyPrivilege(MANAGE_COURSES);
		service.resetEnrollment(enrollment);
		Context.removeProxyPrivilege(MANAGE_COURSES);
		assertNull(service.getCurrentCourseCompletion(enrollment));
		assertEquals(50, first.getScore());
		
		answerExerciseOne(enrollment, true);
		service.startModule(enrollment, courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000001"));
		answerExerciseThree(enrollment);
		CourseCompletion second = service.getCurrentCourseCompletion(enrollment);
		
		assertEquals(Arrays.asList(second, first), service.getCourseCompletions(enrollment.getUser()));
		assertEquals(100, second.getScore());
		assertFalse(second.getVerificationCode().equals(first.getVerificationCode()));
	}
	
	@Test
	public void getCourseCompletions_shouldLetOnlyAnalystsAndManagersReadOtherUsersRecords() {
		CourseCompletion other = completeEnrollmentThree();
		
		assertThrows(APIAuthenticationException.class, () -> service.getCourseCompletionByUuid(other.getUuid()));
		assertThrows(APIAuthenticationException.class, () -> service.getCourseCompletions(other.getUser()));
		assertThrows(APIAuthenticationException.class,
		    () -> service.getCourseCompletionByVerificationCode(other.getVerificationCode()));
		assertTrue(service.getCourseCompletions(Context.getAuthenticatedUser()).isEmpty());
		
		for (String privilege : new String[] { VIEW_ANALYTICS, MANAGE_COURSES }) {
			Context.addProxyPrivilege(privilege);
			assertEquals(other, service.getCourseCompletionByUuid(other.getUuid()));
			assertEquals(Collections.singletonList(other), service.getCourseCompletions(other.getUser()));
			assertEquals(other, service.getCourseCompletionByVerificationCode(other.getVerificationCode()));
			Context.removeProxyPrivilege(privilege);
		}
	}
	
	@Test
	public void getCourseCompletionByVerificationCode_shouldFindTheStudentsOwnCodeInAnyCaseWithSpacesOrDashes() {
		executeDataSet(COMPLETED_PREREQUISITES_DATASET);
		CourseEnrollment enrollment = studentEnrollment();
		answerExerciseThree(enrollment);
		CourseCompletion completion = service.getCurrentCourseCompletion(enrollment);
		
		assertEquals(completion, service.getCourseCompletionByVerificationCode(
		    " " + completion.getVerificationCode().toLowerCase(Locale.ROOT) + " "));
		String code = completion.getVerificationCode();
		assertEquals(completion, service.getCourseCompletionByVerificationCode(
		    code.substring(0, 4) + "-" + code.substring(4, 8) + " \u2013 " + code.substring(8)));
		assertEquals(completion,
		    service.getCourseCompletionByVerificationCode(code.substring(0, 5) + "\u00a0" + code.substring(5) + "\u2007"));
		// A student is refused rather than told that a code does not exist.
		assertThrows(APIAuthenticationException.class, () -> service.getCourseCompletionByVerificationCode("2222222222"));
		Context.addProxyPrivilege(VIEW_ANALYTICS);
		assertNull(service.getCourseCompletionByVerificationCode("2222222222"));
		assertNull(service.getCourseCompletionByVerificationCode("not a code"));
	}
	
	/** Completes the enrollment of user 501 in course 1 and adds its completion record. */
	private CourseCompletion completeEnrollmentThree() {
		Context.addProxyPrivilege(VIEW_ANALYTICS);
		CourseEnrollment other = service.getCourseEnrollmentByUuid("n0000000-0000-0000-0000-000000000003");
		Context.removeProxyPrivilege(VIEW_ANALYTICS);
		other.setDateCompleted(new Date());
		CourseCompletion completion = new CourseCompletion();
		completion.setEnrollment(other);
		completion.setDateCompleted(other.getDateCompleted());
		completion.setVerificationCode("3333333333");
		return enrollmentDao.saveCourseCompletion(completion);
	}
	
	private boolean isCompleted(CourseEnrollment enrollment, CourseModule module) {
		return service.getModuleProgress(enrollment).stream()
		        .anyMatch(progress -> progress.getCourseModule().equals(module) && progress.getCompleted());
	}
	
	private void answerExerciseOne(CourseEnrollment enrollment, boolean correctly) {
		TrainingExerciseService exerciseService = Context.getService(TrainingExerciseService.class);
		// Exercise 1's answer is false.
		exerciseService.submitExerciseAttempt(
		    exerciseService.startExerciseAttempt(enrollment,
		        exerciseService.getExerciseByUuid("e0000000-0000-0000-0000-000000000001")),
		    "{\"answer\":" + !correctly + "}");
	}
	
	private void answerExerciseThree(CourseEnrollment enrollment) {
		TrainingExerciseService exerciseService = Context.getService(TrainingExerciseService.class);
		exerciseService.submitExerciseAttempt(exerciseService.startExerciseAttempt(enrollment,
		    exerciseService.getExerciseByUuid("e0000000-0000-0000-0000-000000000003")), "{\"answer\":true}");
	}
	
	private void markExerciseOneDone(CourseEnrollment enrollment) {
		TrainingExerciseService exerciseService = Context.getService(TrainingExerciseService.class);
		exerciseService.submitExerciseAttempt(exerciseService.startExerciseAttempt(enrollment,
		    exerciseService.getExerciseByUuid("e0000000-0000-0000-0000-000000000001")), "{\"answer\":false}");
	}
	
	private CourseEnrollment studentEnrollment() {
		return service.getCourseEnrollmentByUuid("n0000000-0000-0000-0000-000000000005");
	}
	
	@Test
	public void startExerciseAttempt_shouldRejectAnExerciseWhoseRequiredModulesAreNotCompleted() {
		Exercise exercise = Context.getService(TrainingExerciseService.class)
		        .getExerciseByUuid("e0000000-0000-0000-0000-000000000003");
		assertThrows(TrainingRuleException.class,
		    () -> Context.getService(TrainingExerciseService.class).startExerciseAttempt(studentEnrollment(), exercise));
	}
	
	private static AssignedEnrollmentCriteria assigned(Course course, Role role) {
		AssignedEnrollmentCriteria criteria = new AssignedEnrollmentCriteria();
		criteria.setCourse(course);
		criteria.setRole(role);
		return criteria;
	}
}
