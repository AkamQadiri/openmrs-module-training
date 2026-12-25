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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.openmrs.module.training.api.TrainingCourseServiceTest.DAO_DATASET;
import static org.openmrs.module.training.api.TrainingCourseServiceTest.SERVICE_DATASET;
import static org.openmrs.module.training.api.TrainingCourseServiceTest.STUDENT;

import java.time.LocalDate;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openmrs.User;
import org.openmrs.api.APIAuthenticationException;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.model.Certificate;
import org.openmrs.module.training.model.CertificateStatus;
import org.openmrs.module.training.model.Course;
import org.openmrs.module.training.model.CourseCompletion;
import org.openmrs.module.training.model.CourseEnrollment;
import org.openmrs.module.training.model.CourseName;
import org.openmrs.module.training.model.EnrollmentStatus;
import org.openmrs.module.training.model.Exercise;
import org.openmrs.module.training.model.UserAnalytics;
import org.openmrs.module.training.model.UserAnalytics.CourseDetail;
import org.openmrs.test.jupiter.BaseModuleContextSensitiveTest;
import org.openmrs.util.OpenmrsConstants;

/**
 * Due dates, certificates that expire or are revoked, and taking a course again.
 */
public class TrainingRetakeTest extends BaseModuleContextSensitiveTest {
	
	private TrainingEnrollmentService service;
	
	private TrainingCourseService courseService;
	
	private Course course;
	
	private CourseEnrollment enrollment;
	
	private User student;
	
	/**
	 * The student has one exercise left in course 1.
	 */
	@BeforeEach
	public void setUp() {
		executeDataSet(DAO_DATASET);
		executeDataSet(SERVICE_DATASET);
		executeDataSet("org/openmrs/module/training/include/TrainingValidContentDataset.xml");
		executeDataSet("org/openmrs/module/training/include/TrainingCompletedPrerequisitesDataset.xml");
		service = Context.getService(TrainingEnrollmentService.class);
		courseService = Context.getService(TrainingCourseService.class);
		course = courseService.getCourseByUuid("c0000000-0000-0000-0000-000000000001");
		enrollment = service.getCourseEnrollmentByUuid("n0000000-0000-0000-0000-000000000005");
		student = enrollment.getUser();
	}
	
	private void completeCourse() {
		Context.becomeUser(STUDENT);
		TrainingExerciseService exerciseService = Context.getService(TrainingExerciseService.class);
		Exercise exercise = exerciseService.getExerciseByUuid("e0000000-0000-0000-0000-000000000003");
		exerciseService.submitExerciseAttempt(exerciseService.startExerciseAttempt(enrollment, exercise),
		    "{\"answer\":true}");
	}
	
	/**
	 * @return the certificate of the course that the student completed, which expires in the number of
	 *         days
	 */
	private CourseCompletion completeCourseExpiringIn(int days) {
		course.setValidMonths(12);
		completeCourse();
		enrollment.setDateExpires(LocalDate.now().plusDays(days));
		CourseCompletion completion = service.getCurrentCourseCompletion(enrollment);
		completion.setDateExpires(enrollment.getDateExpires());
		return completion;
	}
	
	private void becomeManager() {
		Context.logout();
		authenticate();
	}
	
	@Test
	public void changeDueDate_shouldMoveAndRemoveTheDueDateOfAnOpenAssignment() {
		service.assignCourse(course, Collections.singletonList(student), LocalDate.now().plusDays(3));
		
		service.changeDueDate(enrollment, LocalDate.now().plusDays(10));
		assertEquals(LocalDate.now().plusDays(10), enrollment.getDateDue());
		service.changeDueDate(enrollment, null);
		assertNull(enrollment.getDateDue());
	}
	
	@Test
	public void changeDueDate_shouldRefuseADateInThePastAndACourseThatIsNotAssigned() {
		assertThrows(TrainingRuleException.class, () -> service.changeDueDate(enrollment, LocalDate.now().plusDays(3)));
		service.assignCourse(course, Collections.singletonList(student), null);
		assertThrows(TrainingRuleException.class, () -> service.changeDueDate(enrollment, LocalDate.now().minusDays(1)));
	}
	
	@Test
	public void assignCourseToLocation_shouldAssignTheUsersOfTheLocationAndThoseBelowIt() {
		Context.getLocationService().getLocation(2).addChildLocation(Context.getLocationService().getLocation(3));
		student.setUserProperty(OpenmrsConstants.USER_PROPERTY_DEFAULT_LOCATION,
		    Context.getLocationService().getLocation(3).getUuid());
		
		assertEquals(0,
		    service.assignCourseToLocation(course, Context.getLocationService().getLocation(1), null).getAssigned().size());
		assertEquals(Collections.singletonList(enrollment),
		    service.assignCourseToLocation(course, Context.getLocationService().getLocation(2), null).getAssigned());
	}
	
	@Test
	public void completeModule_shouldLetTheCertificateExpireAfterTheMonthsItIsValid() {
		course.setValidMonths(12);
		completeCourse();
		
		assertEquals(LocalDate.now().plusMonths(12), enrollment.getDateExpires());
		assertEquals(LocalDate.now().plusMonths(12), service.getCurrentCourseCompletion(enrollment).getDateExpires());
		assertFalse(service.canRetake(enrollment));
		assertThrows(TrainingRuleException.class, () -> service.retakeCourse(enrollment));
	}
	
	@Test
	public void completeModule_shouldNotLetTheCertificateOfAFailedCourseExpire() {
		course.setValidMonths(12);
		course.setPassMark(60);
		completeCourse();
		
		assertFalse(enrollment.getPassed());
		assertNull(enrollment.getDateExpires());
	}
	
	@Test
	public void retakeCourse_shouldStartTheSameRevisionOverAndKeepTheCertificate() {
		CourseCompletion completion = completeCourseExpiringIn(10);
		
		assertEquals(enrollment, service.retakeCourse(enrollment));
		
		assertNull(enrollment.getDateCompleted());
		assertEquals(0, enrollment.getProgressPercentage());
		assertNull(enrollment.getDateDue());
		assertEquals(CertificateStatus.VALID, completion.getStatus());
		assertTrue(service.getCourseCompletions(student).contains(completion));
	}
	
	@Test
	public void retakeCourse_shouldTakeTheStudentToTheLatestRevision() {
		completeCourseExpiringIn(10);
		becomeManager();
		enrollment.setAssignedBy(Context.getAuthenticatedUser());
		Course revision = courseService.createRevision(course);
		revision.setPublished(true);
		courseService.saveCourse(revision);
		
		assertEquals(Collections.singletonList(enrollment), service.getAssignedEnrollmentsToRetake());
		new RetakeTask().execute();
		
		CourseEnrollment retake = service
		        .getCourseEnrollments(service.getCourseEnrollmentByUuid(enrollment.getUuid()).getUser(),
		            courseService.getCourseByUuid(revision.getUuid()), null, null, null)
		        .get(0);
		assertNotEquals(enrollment.getUuid(), retake.getUuid());
		assertEquals(LocalDate.now().plusDays(10), retake.getDateDue());
		assertEquals("admin", retake.getAssignedBy().getUsername());
		assertTrue(service.getAssignedEnrollmentsToRetake().isEmpty());
		assertFalse(service.canRetake(service.getCourseEnrollmentByUuid(enrollment.getUuid())));
	}
	
	@Test
	public void retakeCourse_shouldNotSetADueDateByARevokedCertificate() {
		CourseCompletion completion = completeCourseExpiringIn(200);
		becomeManager();
		enrollment.setAssignedBy(Context.getAuthenticatedUser());
		service.revokeCertificate(completion, "Answered by someone else");
		
		assertNull(service.retakeCourse(enrollment).getDateDue());
	}
	
	@Test
	public void retakeCourse_shouldRejectAnotherUsersEnrollment() {
		CourseEnrollment other = service.getCourseEnrollmentByUuid("n0000000-0000-0000-0000-000000000001");
		Context.becomeUser(STUDENT);
		assertThrows(APIAuthenticationException.class, () -> service.retakeCourse(other));
	}
	
	@Test
	public void revokeCertificate_shouldCountTheStudentAsNotPassedUntilItIsRestored() {
		completeCourse();
		CourseCompletion completion = service.getCurrentCourseCompletion(enrollment);
		assertThrows(APIAuthenticationException.class, () -> service.revokeCertificate(completion, "Cheated"));
		becomeManager();
		assertThrows(TrainingRuleException.class, () -> service.revokeCertificate(completion, " "));
		
		service.revokeCertificate(completion, "Answered by someone else");
		
		assertEquals(CertificateStatus.REVOKED, completion.getStatus());
		assertEquals(CertificateStatus.REVOKED,
		    service.getCertificate(completion.getVerificationCode(), Locale.ENGLISH).getStatus());
		assertTrue(enrollment.getRevoked());
		enrollment.setAssignedBy(Context.getAuthenticatedUser());
		assertEquals(Collections.singletonList(enrollment), notPassed());
		UserAnalytics analytics = Context.getService(TrainingAnalyticsService.class).getUserAnalytics(student);
		assertEquals(1, analytics.getCoursesNotPassed());
		assertTrue(analytics.getCourseDetails().stream().anyMatch(CourseDetail::isCanRetake));
		
		service.restoreCertificate(completion);
		assertEquals(CertificateStatus.VALID, completion.getStatus());
		assertFalse(enrollment.getRevoked());
		assertTrue(notPassed().isEmpty());
	}
	
	private List<CourseEnrollment> notPassed() {
		return service.getAssignedEnrollments(new AssignedEnrollmentCriteria(), EnrollmentStatus.NOT_PASSED, null, null)
		        .stream().filter(enrollment::equals).collect(Collectors.toList());
	}
	
	@Test
	public void getCertificate_shouldTellAnyoneWithTheCodeWhoPassedWhat() {
		String code = completeCourseExpiringIn(-1).getVerificationCode();
		CourseName french = new CourseName();
		french.setName("Introduction à OpenMRS");
		french.setLocale(Locale.FRENCH);
		french.setCourse(course);
		french.setCreator(Context.getAuthenticatedUser());
		french.setDateCreated(new Date());
		course.getNames().add(french);
		Context.logout();
		
		Certificate certificate = service.getCertificate(code, Locale.FRANCE);
		
		assertEquals("Introduction à OpenMRS", certificate.getCourseName());
		assertEquals(CertificateStatus.EXPIRED, certificate.getStatus());
		assertNull(service.getCertificate("0000000000", Locale.ENGLISH));
	}
}
