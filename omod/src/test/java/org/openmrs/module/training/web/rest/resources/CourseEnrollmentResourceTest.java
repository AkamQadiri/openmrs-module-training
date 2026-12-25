/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.training.web.rest.resources;

import java.util.Collections;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openmrs.api.APIAuthenticationException;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.api.TrainingCourseService;
import org.openmrs.module.training.api.TrainingEnrollmentService;
import org.openmrs.module.training.api.util.TrainingPrivilegeConstants;
import org.openmrs.module.training.model.Course;
import org.openmrs.module.training.web.rest.BaseTrainingResourceTest;
import org.openmrs.module.webservices.rest.SimpleObject;
import org.openmrs.module.webservices.rest.web.response.ConversionException;
import org.openmrs.module.webservices.rest.web.response.IllegalRequestException;
import org.openmrs.module.webservices.rest.web.response.ObjectNotFoundException;
import org.openmrs.module.webservices.rest.web.response.ResourceDoesNotSupportOperationException;

public class CourseEnrollmentResourceTest extends BaseTrainingResourceTest {
	
	private static final String ENROLLMENT = "n0000000-0000-0000-0000-000000000005";
	
	@BeforeEach
	public void becomeStudent() {
		Context.becomeUser(STUDENT);
	}
	
	@Test
	public void create_shouldReturnTheExistingEnrollment() throws Exception {
		SimpleObject enrollment = post("enrollment", "{\"course\":\"c0000000-0000-0000-0000-000000000001\"}");
		assertEquals(ENROLLMENT, enrollment.get("uuid"));
	}
	
	@Test
	public void search_shouldFindTheStudentsEnrollmentInACourse() throws Exception {
		String userUuid = Context.getAuthenticatedUser().getUuid();
		List<Map<String, Object>> results = get(
		    "enrollment?user=" + userUuid + "&course=c0000000-0000-0000-0000-000000000001").get("results");
		assertEquals(1, results.size());
		assertEquals(ENROLLMENT, results.get(0).get("uuid"));
	}
	
	@Test
	public void get_shouldRejectAnotherUsersEnrollment() {
		assertThrows(APIAuthenticationException.class, () -> get("enrollment/n0000000-0000-0000-0000-000000000003"));
	}
	
	@Test
	public void createProgress_shouldStartTheModuleAndSetItAsLastAccessed() throws Exception {
		SimpleObject progress = post("enrollment/" + ENROLLMENT + "/progress",
		    "{\"courseModule\":\"m0000000-0000-0000-0000-000000000002\"}");
		assertEquals(false, progress.get("completed"));
		
		SimpleObject enrollment = get("enrollment/" + ENROLLMENT + "?v=full");
		Map<String, Object> lastAccessed = enrollment.get("lastAccessedModule");
		assertEquals("m0000000-0000-0000-0000-000000000002", lastAccessed.get("uuid"));
	}
	
	@Test
	public void attempt_shouldBeGradedWhenTheResponseIsSubmitted() throws Exception {
		String attemptPath = "enrollment/" + ENROLLMENT + "/attempt";
		SimpleObject attempt = post(attemptPath, "{\"exercise\":\"e0000000-0000-0000-0000-000000000001\"}");
		assertEquals("IN_PROGRESS", attempt.get("status"));
		
		SimpleObject graded = post(attemptPath + "/" + attempt.get("uuid"), "{\"response\":{\"answer\":true}}");
		assertEquals("COMPLETED", graded.get("status"));
		assertEquals(false, graded.get("correct"));
		assertEquals(true, graded.get("canRetry"));
	}
	
	@Test
	public void attempt_shouldShowTheCorrectAnswerOnlyOnceTheStudentCannotTryAgain() throws Exception {
		String attemptPath = "enrollment/" + ENROLLMENT + "/attempt";
		String retryable = post(attemptPath, "{\"exercise\":\"e0000000-0000-0000-0000-000000000001\"}").get("uuid");
		SimpleObject wrong = post(attemptPath + "/" + retryable, "{\"response\":{\"answer\":true}}");
		assertNull(wrong.get("correctAnswer"));
		assertNull(get(attemptPath + "/" + retryable + "?v=custom:(uuid,correctAnswer)").get("correctAnswer"));
		assertNull(get(attemptPath + "/" + retryable + "?v=full").get("correctAnswer"));
		
		String correct = post(attemptPath, "{\"exercise\":\"e0000000-0000-0000-0000-000000000001\"}").get("uuid");
		Map<String, Object> correctAnswer = post(attemptPath + "/" + correct, "{\"response\":{\"answer\":false}}")
		        .get("correctAnswer");
		assertEquals(false, correctAnswer.get("answer"));
		
		// The lesson between the two exercises.
		post("enrollment/" + ENROLLMENT + "/progress", "{\"courseModule\":\"m0000000-0000-0000-0000-000000000001\"}");
		String singleTry = post(attemptPath, "{\"exercise\":\"e0000000-0000-0000-0000-000000000003\"}").get("uuid");
		SimpleObject wrongWithoutRetry = post(attemptPath + "/" + singleTry, "{\"response\":{\"answer\":false}}");
		Map<String, Object> answer = wrongWithoutRetry.get("correctAnswer");
		assertEquals(true, answer.get("answer"));
		Map<String, Object> customAnswer = get(attemptPath + "/" + singleTry + "?v=custom:(correctAnswer)")
		        .get("correctAnswer");
		assertEquals(true, customAnswer.get("answer"));
	}
	
	@Test
	public void search_shouldPageTheEnrollmentsOfACourseAndFindStudentsByName() throws Exception {
		authenticate();
		String search = "enrollment?course=c0000000-0000-0000-0000-000000000001&v=custom:(uuid)&totalCount=true";
		
		SimpleObject firstPage = get(search + "&limit=2");
		assertEquals(2, ((List<?>) firstPage.get("results")).size());
		assertEquals(3, ((Number) firstPage.get("totalCount")).intValue());
		assertNotNull(firstPage.get("links"));
		List<Map<String, Object>> lastPage = get(search + "&limit=2&startIndex=2").get("results");
		assertEquals(1, lastPage.size());
		
		SimpleObject found = get(search + "&q=hippo");
		List<Map<String, Object>> results = found.get("results");
		assertEquals(1, results.size());
		assertEquals(ENROLLMENT, results.get(0).get("uuid"));
		assertEquals(1, ((Number) found.get("totalCount")).intValue());
	}
	
	@Test
	public void search_shouldFindTheAssignedEnrollmentsByStatusAndRejectAnUnknownStatus() throws Exception {
		authenticate();
		Context.getService(TrainingEnrollmentService.class).getCourseEnrollmentByUuid(ENROLLMENT)
		        .setAssignedBy(Context.getAuthenticatedUser());
		String search = "enrollment?assigned=true&v=custom:(uuid)&totalCount=true";
		
		SimpleObject assigned = get(search);
		List<Map<String, Object>> results = assigned.get("results");
		assertEquals(1, results.size());
		assertEquals(ENROLLMENT, results.get(0).get("uuid"));
		assertEquals(1, ((Number) assigned.get("totalCount")).intValue());
		assertEquals(0, ((List<?>) get(search + "&status=COMPLETED").get("results")).size());
		assertThrows(IllegalRequestException.class, () -> get(search + "&status=DONE"));
	}
	
	@Test
	public void search_shouldFilterTheAssignedEnrollmentsByRoleWithoutThePrivilegeToGetRoles() throws Exception {
		authenticate();
		Context.getService(TrainingEnrollmentService.class).getCourseEnrollmentByUuid(ENROLLMENT)
		        .setAssignedBy(Context.getAuthenticatedUser());
		Context.becomeUser(STUDENT);
		Context.addProxyPrivilege(TrainingPrivilegeConstants.VIEW_ANALYTICS);
		
		SimpleObject found = get("enrollment?assigned=true&role=d1000000-0000-0000-0000-000000000001&v=custom:(uuid)");
		
		Context.removeProxyPrivilege(TrainingPrivilegeConstants.VIEW_ANALYTICS);
		assertEquals(1, ((List<?>) found.get("results")).size());
	}
	
	@Test
	public void get_shouldRejectPropertyPathsThatReachTheAnswers() throws Exception {
		post("enrollment/" + ENROLLMENT + "/attempt", "{\"exercise\":\"e0000000-0000-0000-0000-000000000001\"}");
		
		assertThrows(ConversionException.class,
		    () -> get("enrollment/" + ENROLLMENT + "/attempt?v=custom:(uuid,exercise.validation)"));
		assertThrows(ConversionException.class,
		    () -> get("enrollment/" + ENROLLMENT + "/progress?v=custom:(uuid,courseModule.exercise.validation)"));
		assertThrows(ConversionException.class,
		    () -> get("enrollment/" + ENROLLMENT + "?v=custom:(uuid,lastAccessedModule.exercise.validation)"));
	}
	
	@Test
	public void create_shouldRejectAnUnpublishedCourseAsABadRequest() {
		assertThrows(IllegalRequestException.class,
		    () -> post("enrollment", "{\"course\":\"c0000000-0000-0000-0000-000000000002\"}"));
	}
	
	@Test
	public void create_shouldRejectAnUnknownCourseAsABadRequest() {
		assertThrows(IllegalRequestException.class,
		    () -> post("enrollment", "{\"course\":\"c0000000-0000-0000-0000-00000000dead\"}"));
	}
	
	@Test
	public void createProgress_shouldRejectAModuleWhosePredecessorIsNotCompletedAsABadRequest() {
		assertThrows(IllegalRequestException.class, () -> post("enrollment/" + ENROLLMENT + "/progress",
		    "{\"courseModule\":\"m0000000-0000-0000-0000-000000000001\"}"));
	}
	
	@Test
	public void createProgress_shouldRejectAnUnknownModuleAsABadRequest() {
		assertThrows(IllegalRequestException.class, () -> post("enrollment/" + ENROLLMENT + "/progress",
		    "{\"courseModule\":\"m0000000-0000-0000-0000-00000000dead\"}"));
	}
	
	@Test
	public void createProgress_shouldStartTheModuleWhenCompletedIsNull() throws Exception {
		SimpleObject progress = post("enrollment/" + ENROLLMENT + "/progress",
		    "{\"courseModule\":\"m0000000-0000-0000-0000-000000000002\",\"completed\":null}");
		assertEquals(false, progress.get("completed"));
	}
	
	@Test
	public void createAttempt_shouldRejectAnUnknownExerciseAsABadRequest() {
		assertThrows(IllegalRequestException.class,
		    () -> post("enrollment/" + ENROLLMENT + "/attempt", "{\"exercise\":\"e0000000-0000-0000-0000-00000000dead\"}"));
	}
	
	@Test
	public void submitAttempt_shouldRejectAMissingOrBlankResponseWithoutGradingIt() throws Exception {
		String attemptPath = "enrollment/" + ENROLLMENT + "/attempt/"
		        + post("enrollment/" + ENROLLMENT + "/attempt", "{\"exercise\":\"e0000000-0000-0000-0000-000000000001\"}")
		                .get("uuid");
		
		assertThrows(IllegalRequestException.class, () -> post(attemptPath, "{}"));
		assertThrows(IllegalRequestException.class, () -> post(attemptPath, "{\"response\":null}"));
		assertThrows(IllegalRequestException.class, () -> post(attemptPath, "{\"response\":\"  \"}"));
		assertEquals("IN_PROGRESS", get(attemptPath).get("status"));
	}
	
	@Test
	public void submitAttempt_shouldRejectAResponseThatDoesNotMatchTheSchemaAsABadRequest() throws Exception {
		String attemptPath = "enrollment/" + ENROLLMENT + "/attempt/"
		        + post("enrollment/" + ENROLLMENT + "/attempt", "{\"exercise\":\"e0000000-0000-0000-0000-000000000001\"}")
		                .get("uuid");
		assertThrows(IllegalRequestException.class, () -> post(attemptPath, "{\"response\":{\"answer\":\"yes\"}}"));
	}
	
	@Test
	public void createFeedback_shouldRejectFeedbackOnACourseThatIsNotCompletedAsABadRequest() {
		assertThrows(IllegalRequestException.class, () -> post("enrollment/" + ENROLLMENT + "/feedback",
		    "{\"clarityRating\":5,\"difficultyRating\":3,\"usefulnessRating\":4,\"overallRating\":4}"));
	}
	
	@Test
	public void update_shouldTakeTheAssignmentOff() throws Exception {
		String studentUuid = Context.getAuthenticatedUser().getUuid();
		authenticate();
		post("assignment", "{\"course\":\"c0000000-0000-0000-0000-000000000001\",\"users\":[\"" + studentUuid
		        + "\"],\"dateDue\":\"2099-01-31\"}");
		assertEquals(true, get("enrollment/" + ENROLLMENT).get("assigned"));
		
		SimpleObject unassigned = post("enrollment/" + ENROLLMENT, "{\"assigned\":false}");
		assertEquals(false, unassigned.get("assigned"));
		assertNull(unassigned.get("dateDue"));
	}
	
	@Test
	public void update_shouldRequireTheManagePrivilege() {
		assertThrows(APIAuthenticationException.class, () -> post("enrollment/" + ENROLLMENT, "{\"assigned\":false}"));
	}
	
	@Test
	public void update_shouldResetTheEnrollmentAndDeleteProgressShouldResetTheModule() throws Exception {
		String attemptPath = "enrollment/" + ENROLLMENT + "/attempt";
		String attempt = post(attemptPath, "{\"exercise\":\"e0000000-0000-0000-0000-000000000001\"}").get("uuid");
		post(attemptPath + "/" + attempt, "{\"response\":{\"answer\":false}}");
		String progress = (String) get("enrollment/" + ENROLLMENT + "/progress").<List<Map<String, Object>>> get("results")
		        .get(0).get("uuid");
		authenticate();
		
		assertThrows(ObjectNotFoundException.class,
		    () -> delete("enrollment/n0000000-0000-0000-0000-000000000001/progress/" + progress));
		delete("enrollment/" + ENROLLMENT + "/progress/" + progress);
		assertTrue(get("enrollment/" + ENROLLMENT + "/progress").<List<?>> get("results").isEmpty());
		
		post("enrollment/" + ENROLLMENT, "{\"reset\":true}");
		SimpleObject enrollment = get("enrollment/" + ENROLLMENT + "?v=full");
		assertEquals(0, (int) enrollment.get("progressPercentage"));
		assertEquals(false, enrollment.get("voided"));
	}
	
	@Test
	public void get_shouldGiveTheScoreAndPassOnlyOnceTheCourseIsCompleted() throws Exception {
		authenticate();
		makeEveryEnrollmentATryOut();
		Context.becomeUser(STUDENT);
		String attemptPath = "enrollment/" + ENROLLMENT + "/attempt";
		String attempt = post(attemptPath, "{\"exercise\":\"e0000000-0000-0000-0000-000000000001\"}").get("uuid");
		post(attemptPath + "/" + attempt, "{\"response\":{\"answer\":false}}");
		authenticate();
		TrainingCourseService courseService = Context.getService(TrainingCourseService.class);
		Course course = courseService.getCourseByUuid("c0000000-0000-0000-0000-000000000001");
		course.setPassMark(50);
		courseService.saveCourse(course);
		
		SimpleObject enrollment = get("enrollment/" + ENROLLMENT + "?v=custom:(score,passMark,passed)");
		assertNull(enrollment.get("score"));
		assertNull(enrollment.get("passMark"));
		assertNull(enrollment.get("passed"));
	}
	
	@Test
	public void update_shouldMoveTheDueDateOfAnAssignment() throws Exception {
		authenticate();
		String enrollment = "enrollment/" + ENROLLMENT;
		assertThrows(IllegalRequestException.class, () -> post(enrollment, "{\"dateDue\":\"2099-01-31\"}"));
		post("assignment", "{\"course\":\"c0000000-0000-0000-0000-000000000001\",\"users\":[\""
		        + Context.getUserService().getUser(502).getUuid() + "\"]}");
		
		assertEquals("2099-01-31", post(enrollment, "{\"dateDue\":\"2099-01-31\"}").get("dateDue"));
		assertNull(post(enrollment, "{\"dateDue\":null}").get("dateDue"));
		SimpleObject assigned = get(enrollment);
		assertEquals(true, assigned.get("assigned"));
		assertNotNull(assigned.get("assignedBy"));
		assertThrows(IllegalRequestException.class, () -> post(enrollment, "{\"dateDue\":\"2020-01-31\"}"));
		assertThrows(IllegalRequestException.class, () -> post(enrollment, "{\"retake\":true}"));
	}
	
	@Test
	public void attempt_shouldKeepADraftAndGiveTheMessageOfTheOptionChosen() throws Exception {
		executeDataSet("org/openmrs/module/training/include/TrainingCompletedPrerequisitesDataset.xml");
		authenticate();
		String exercise = "exercise/e0000000-0000-0000-0000-000000000003";
		post(exercise,
		    "{\"names\":{\"en\":\"Vitals\"},\"exerciseType\":\"MULTIPLE_CHOICE\",\"content\":{\"question\":"
		            + "{\"en\":\"Which is a vital sign?\"},\"options\":[{\"id\":\"a\",\"text\":{\"en\":\"Name\"}},"
		            + "{\"id\":\"b\",\"text\":{\"en\":\"Pulse\"}}]},\"validation\":{\"correctAnswers\":[\"b\"]},"
		            + "\"feedback\":{\"options\":{\"a\":{\"en\":\"A name is an attribute.\"}}}}");
		Context.becomeUser(STUDENT);
		String attemptPath = "enrollment/" + ENROLLMENT + "/attempt";
		String attempt = attemptPath + "/"
		        + post(attemptPath, "{\"exercise\":\"e0000000-0000-0000-0000-000000000003\"}").get("uuid");
		
		assertEquals("IN_PROGRESS", post(attempt, "{\"draft\":{\"selectedOptions\":[\"a\"]}}").get("status"));
		SimpleObject draft = get(attempt + "?v=full");
		assertEquals(Collections.singletonMap("selectedOptions", Collections.singletonList("a")), draft.get("response"));
		assertNull(draft.get("optionFeedback"));
		assertNull(draft.get("evaluationErrors"));
		assertThrows(IllegalRequestException.class, () -> post(attempt, "{\"draft\":{},\"response\":{}}"));
		
		SimpleObject graded = post(attempt, "{\"response\":{\"selectedOptions\":[\"a\"]}}");
		assertEquals(Collections.singletonMap("a", "A name is an attribute."), graded.get("optionFeedback"));
		assertEquals(Collections.emptyList(), graded.get("evaluationErrors"));
		assertNull(graded.get("questions"));
	}
	
	@Test
	public void update_shouldRejectAnythingButOneOfItsChanges() {
		authenticate();
		String enrollment = "enrollment/n0000000-0000-0000-0000-000000000001";
		assertThrows(IllegalRequestException.class,
		    () -> post(enrollment, "{\"course\":\"c0000000-0000-0000-0000-000000000002\"}"));
		assertThrows(IllegalRequestException.class,
		    () -> post(enrollment, "{\"dateDue\":\"2099-01-31T00:00:00.000+0000\"}"));
		assertThrows(IllegalRequestException.class, () -> post(enrollment, "{\"dateDue\":null,\"assigned\":false}"));
		assertThrows(IllegalRequestException.class, () -> post(enrollment, "{\"reset\":true,\"assigned\":false}"));
		assertThrows(ResourceDoesNotSupportOperationException.class, () -> delete("enrollment/" + ENROLLMENT));
	}
	
	@Test
	public void update_shouldNotBeSupportedForProgressOrFeedback() {
		authenticate();
		String enrollment = "enrollment/n0000000-0000-0000-0000-000000000001";
		assertThrows(ResourceDoesNotSupportOperationException.class,
		    () -> post(enrollment + "/progress/p0000000-0000-0000-0000-000000000002", "{\"completed\":true}"));
		assertThrows(ResourceDoesNotSupportOperationException.class,
		    () -> post(enrollment + "/feedback/f0000000-0000-0000-0000-000000000001", "{\"overallRating\":1}"));
	}
	
	@Test
	public void subresources_shouldNotFindTheRecordsOfAnEnrollmentThatDoesNotExist() {
		for (String subresource : new String[] { "progress", "attempt", "feedback" }) {
			assertThrows(ObjectNotFoundException.class, () -> get("enrollment/missing/" + subresource));
		}
	}
}
