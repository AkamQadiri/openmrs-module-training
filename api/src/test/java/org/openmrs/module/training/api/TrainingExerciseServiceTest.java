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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.openmrs.module.training.api.TrainingCourseServiceTest.DAO_DATASET;
import static org.openmrs.module.training.api.TrainingCourseServiceTest.SERVICE_DATASET;
import static org.openmrs.module.training.api.TrainingCourseServiceTest.STUDENT;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openmrs.Concept;
import org.openmrs.ConceptName;
import org.openmrs.User;
import org.openmrs.api.APIAuthenticationException;
import org.openmrs.api.ConceptNameType;
import org.openmrs.api.ConceptService;
import org.openmrs.api.ValidationException;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.api.dao.TrainingExerciseDao;
import org.openmrs.module.training.api.util.TrainingJsonUtil;
import org.openmrs.module.training.api.util.TrainingPrivilegeConstants;
import org.openmrs.module.training.model.CourseEnrollment;
import org.openmrs.module.training.model.CourseModule;
import org.openmrs.module.training.model.CourseModuleType;
import org.openmrs.module.training.model.Exercise;
import org.openmrs.module.training.model.ExerciseAttempt;
import org.openmrs.module.training.model.ExerciseAttemptStatus;
import org.openmrs.module.training.model.ExerciseName;
import org.openmrs.module.training.model.ExerciseSubmissionResult;
import org.openmrs.module.training.model.ExerciseType;
import org.openmrs.module.training.model.StudentMetadata;
import org.openmrs.test.jupiter.BaseModuleContextSensitiveTest;
import org.openmrs.util.PrivilegeConstants;
import org.springframework.beans.factory.annotation.Autowired;

import com.fasterxml.jackson.databind.JsonNode;

public class TrainingExerciseServiceTest extends BaseModuleContextSensitiveTest {
	
	private TrainingExerciseService service;
	
	private static final String TRUE_FALSE_CONTENT = "{\"statement\":{\"en\":\"OpenMRS is open source.\"}}";
	
	private static final String ORDERING_CONTENT = "{\"instructions\":{\"en\":\"Order the steps.\"},\"items\":["
	        + "{\"id\":\"1\",\"text\":{\"en\":\"First\"}},{\"id\":\"2\",\"text\":{\"en\":\"Second\"}}]}";
	
	private CourseEnrollment enrollment;
	
	@Autowired
	private TrainingExerciseDao exerciseDao;
	
	@BeforeEach
	public void setUp() {
		executeDataSet(DAO_DATASET);
		executeDataSet(SERVICE_DATASET);
		executeDataSet("org/openmrs/module/training/include/TrainingCompletedPrerequisitesDataset.xml");
		service = Context.getService(TrainingExerciseService.class);
		Context.becomeUser(STUDENT);
		enrollment = Context.getService(TrainingEnrollmentService.class)
		        .getCourseEnrollmentByUuid("n0000000-0000-0000-0000-000000000005");
	}
	
	@Test
	public void submitExerciseAttempt_shouldCompleteTheModuleOfAnExerciseWithOneTryEvenWhenWrong() {
		ExerciseAttempt attempt = service.startExerciseAttempt(enrollment, singleTryExercise());
		ExerciseSubmissionResult result = service.submitExerciseAttempt(attempt, "{\"answer\":false}");
		
		assertFalse(result.getEvaluationResult().isCorrect());
		assertTrue(Context.getService(TrainingEnrollmentService.class).getModuleProgress(enrollment).stream()
		        .anyMatch(p -> singleTryExercise().equals(p.getCourseModule().getExercise()) && p.getCompleted()));
		assertEquals(100, enrollment.getProgressPercentage());
	}
	
	@Test
	public void startExerciseAttempt_shouldRejectASecondTryWhenRetriesAreNotAllowed() {
		service.submitExerciseAttempt(service.startExerciseAttempt(enrollment, singleTryExercise()), "{\"answer\":true}");
		assertThrows(TrainingRuleException.class, () -> service.startExerciseAttempt(enrollment, singleTryExercise()));
	}
	
	@Test
	public void startExerciseAttempt_shouldReturnTheAttemptThatIsStillInProgress() {
		ExerciseAttempt attempt = service.startExerciseAttempt(enrollment, singleTryExercise());
		assertEquals(attempt, service.startExerciseAttempt(enrollment, singleTryExercise()));
	}
	
	@Test
	public void startExerciseAttempt_shouldRejectAnExerciseOutsideTheCourse() {
		Exercise otherExercise = service.getExerciseByUuid("e0000000-0000-0000-0000-000000000002");
		assertThrows(TrainingRuleException.class, () -> service.startExerciseAttempt(enrollment, otherExercise));
	}
	
	@Test
	public void submitExerciseAttempt_shouldRejectAResponseThatDoesNotMatchTheSchema() {
		ExerciseAttempt attempt = service.startExerciseAttempt(enrollment, singleTryExercise());
		assertThrows(ValidationException.class, () -> service.submitExerciseAttempt(attempt, "{\"answer\":\"yes\"}"));
	}
	
	@Test
	public void submitExerciseAttempt_shouldRejectAnAttemptThatIsAlreadyCompleted() {
		ExerciseAttempt attempt = service.startExerciseAttempt(enrollment, singleTryExercise());
		service.submitExerciseAttempt(attempt, "{\"answer\":true}");
		assertThrows(TrainingRuleException.class, () -> service.submitExerciseAttempt(attempt, "{\"answer\":true}"));
	}
	
	@Test
	public void startExerciseAttempt_shouldNumberTheAttemptAfterVoidedOnes() {
		Context.logout();
		authenticate();
		CourseEnrollment adminEnrollment = Context.getService(TrainingEnrollmentService.class)
		        .getCourseEnrollmentByUuid("n0000000-0000-0000-0000-000000000001");
		ExerciseAttempt open = service.getExerciseAttemptByUuid("a0000000-0000-0000-0000-000000000002");
		service.submitExerciseAttempt(open, "{\"answer\":true}");
		
		ExerciseAttempt attempt = service.startExerciseAttempt(adminEnrollment, open.getExercise());
		Context.flushSession();
		
		assertEquals(4, attempt.getAttemptNumber());
	}
	
	@Test
	public void submitExerciseAttempt_shouldRejectABlankResponseWithoutGradingTheAttempt() {
		ExerciseAttempt attempt = service.startExerciseAttempt(enrollment, singleTryExercise());
		
		assertThrows(TrainingRuleException.class, () -> service.submitExerciseAttempt(attempt, null));
		assertThrows(TrainingRuleException.class, () -> service.submitExerciseAttempt(attempt, "  "));
		assertEquals(ExerciseAttemptStatus.IN_PROGRESS, attempt.getStatus());
	}
	
	@Test
	public void submitExerciseAttempt_shouldRejectAResponseLargerThan64KilobytesWithoutGradingIt() {
		ExerciseAttempt attempt = service.startExerciseAttempt(enrollment, singleTryExercise());
		String padded = "{\"answer\":true" + StringUtils.repeat(" ", 64 * 1024) + "}";
		
		assertThrows(TrainingRuleException.class, () -> service.submitExerciseAttempt(attempt, padded));
		assertEquals(ExerciseAttemptStatus.IN_PROGRESS, attempt.getStatus());
	}
	
	@Test
	public void getCorrectAnswer_shouldHideTheAnswerWhileTheStudentCanTryAgain() {
		ExerciseAttempt attempt = service.startExerciseAttempt(enrollment, retryExercise());
		assertNull(service.getCorrectAnswer(attempt));
		
		service.submitExerciseAttempt(attempt, "{\"answer\":true}");
		
		assertFalse(attempt.getCorrect());
		assertNull(service.getCorrectAnswer(attempt));
	}
	
	@Test
	public void getCorrectAnswer_shouldGiveTheAnswerAfterACorrectAttempt() {
		ExerciseAttempt attempt = service.startExerciseAttempt(enrollment, retryExercise());
		service.submitExerciseAttempt(attempt, "{\"answer\":false}");
		
		assertEquals("{\"answer\":false}", service.getCorrectAnswer(attempt));
	}
	
	@Test
	public void getCorrectAnswer_shouldGiveTheAnswerAfterAWrongAttemptWithoutRetries() {
		ExerciseAttempt attempt = service.startExerciseAttempt(enrollment, singleTryExercise());
		service.submitExerciseAttempt(attempt, "{\"answer\":false}");
		
		assertEquals("{\"answer\":true}", service.getCorrectAnswer(attempt));
	}
	
	@Test
	public void getCorrectAnswer_shouldHideTheAnswerWhileAnotherAttemptIsOpen() {
		ExerciseAttempt wrong = service.startExerciseAttempt(enrollment, retryExercise());
		service.submitExerciseAttempt(wrong, "{\"answer\":true}");
		service.startExerciseAttempt(enrollment, retryExercise());
		// A manager turns retries off while the second attempt is open.
		retryExercise().setAllowRetry(false);
		
		assertNull(service.getCorrectAnswer(wrong));
	}
	
	@Test
	public void getCorrectAnswer_shouldHideTheAnswerOfAnExerciseThatAnotherCourseHolds() {
		ExerciseAttempt attempt = service.startExerciseAttempt(enrollment, singleTryExercise());
		service.submitExerciseAttempt(attempt, "{\"answer\":false}");
		Context.addProxyPrivilege(TrainingPrivilegeConstants.MANAGE_COURSES);
		TrainingCourseService courseService = Context.getService(TrainingCourseService.class);
		CourseModule otherCourseModule = new CourseModule();
		otherCourseModule.setCourse(courseService.getCourseByUuid("c0000000-0000-0000-0000-000000000002"));
		otherCourseModule.setModuleType(CourseModuleType.EXERCISE);
		otherCourseModule.setExercise(singleTryExercise());
		otherCourseModule.setSortWeight(0);
		courseService.saveCourseModule(otherCourseModule);
		Context.removeProxyPrivilege(TrainingPrivilegeConstants.MANAGE_COURSES);
		
		assertNull(service.getCorrectAnswer(attempt));
	}
	
	@Test
	public void submitExerciseAttempt_shouldSaveTheUuidOfTheConceptFoundByItsName() {
		User student = Context.getAuthenticatedUser();
		Context.logout();
		authenticate();
		ConceptService conceptService = Context.getConceptService();
		Concept concept = new Concept();
		ConceptName name = new ConceptName("Weight - " + student.getUsername(), Locale.ENGLISH);
		name.setConceptNameType(ConceptNameType.FULLY_SPECIFIED);
		concept.addName(name);
		concept.setConceptClass(conceptService.getConceptClassByName("Test"));
		concept.setDatatype(conceptService.getConceptDatatypeByName("Text"));
		conceptService.saveConcept(concept).setCreator(student);
		Exercise exercise = newExercise(ExerciseType.CONCEPT_CREATION,
		    "{\"requirements\":{\"name\":{\"primary\":{\"en\":\"Weight\"}}}}", "Create a weight concept");
		service.saveExercise(exercise);
		CourseModule module = new CourseModule();
		module.setCourse(enrollment.getCourse());
		module.setModuleType(CourseModuleType.EXERCISE);
		module.setExercise(exercise);
		module.setSortWeight(0);
		Context.getService(TrainingCourseService.class).saveCourseModule(module);
		Context.becomeUser(STUDENT);
		// The student role on a real server can read the concepts its users create.
		Context.addProxyPrivilege(PrivilegeConstants.GET_CONCEPTS);
		
		ExerciseAttempt attempt = service.startExerciseAttempt(enrollment, exercise);
		service.submitExerciseAttempt(attempt, "{}");
		
		assertTrue(attempt.getCorrect());
		assertEquals("{\"conceptUuid\":\"" + concept.getUuid() + "\"}", attempt.getResponse());
		assertEquals(concept.getUuid(), attempt.getMetadataUuid());
	}
	
	@Test
	public void searchExercises_shouldRequireTheManagePrivilege() {
		assertThrows(APIAuthenticationException.class, () -> service.searchExercises(null, false));
	}
	
	/**
	 * @return the exercise whose answer is false and that allows retries
	 */
	private Exercise retryExercise() {
		return service.getExerciseByUuid("e0000000-0000-0000-0000-000000000001");
	}
	
	private Exercise singleTryExercise() {
		return service.getExerciseByUuid("e0000000-0000-0000-0000-000000000003");
	}
	
	@Test
	public void saveExercise_shouldNotRequireGradingRulesForAConceptCreationExercise() {
		Exercise exercise = newExercise(ExerciseType.CONCEPT_CREATION, "{\"requirements\":{}}", "Create a concept");
		assertNotNull(service.saveExercise(exercise).getId());
	}
	
	@Test
	public void saveExercise_shouldRejectAValidationThatDoesNotFitTheExerciseType() {
		Exercise exercise = newExercise(ExerciseType.TRUE_FALSE, TRUE_FALSE_CONTENT, "OpenMRS is open source");
		exercise.setValidation("{\"correctOrder\":[\"1\",\"2\"]}");
		assertThrows(ValidationException.class, () -> service.saveExercise(exercise));
		
		exercise.setValidation("{\"correctAnswer\":\"True\"}");
		assertThrows(ValidationException.class, () -> service.saveExercise(exercise));
		
		exercise.setValidation("{\"correctAnswer\":true}");
		assertNotNull(service.saveExercise(exercise).getId());
	}
	
	@Test
	public void saveExercise_shouldStoreTheItemsOfAnOrderingExerciseOutOfTheirCorrectOrder() {
		Exercise exercise = newExercise(ExerciseType.ORDERING, ORDERING_CONTENT, "Order the steps");
		exercise.setValidation("{\"correctOrder\":[\"1\",\"2\"]}");
		
		service.saveExercise(exercise);
		
		JsonNode items = TrainingJsonUtil.parseJsonNode(exercise.getContent()).get("items");
		assertEquals("2", items.get(0).get("id").asText());
		assertEquals("Second", items.get(0).get("text").get("en").asText());
		assertEquals("1", items.get(1).get("id").asText());
	}
	
	@Test
	public void saveExercise_shouldStoreTheRightItemsOfAMatchingExerciseAwayFromTheLeftItemsTheyMatch() {
		Exercise exercise = newExercise(ExerciseType.MATCHING, matchingContent(2, 2), "Match the pairs");
		exercise.setValidation("{\"correctMatches\":{\"1\":\"a\",\"2\":\"b\"}}");
		
		service.saveExercise(exercise);
		
		JsonNode rightItems = TrainingJsonUtil.parseJsonNode(exercise.getContent()).get("rightItems");
		assertEquals("b", rightItems.get(0).get("id").asText());
		assertEquals("Right b", rightItems.get(0).get("text").get("en").asText());
		assertEquals("a", rightItems.get(1).get("id").asText());
	}
	
	@Test
	public void saveExercise_shouldStoreNoRightItemBesideTheLeftItemItMatches() {
		// Items 1 and 2 match the same right item, and e matches nothing.
		String validation = "{\"correctMatches\":{\"1\":\"a\",\"2\":\"a\",\"3\":\"b\",\"4\":\"c\",\"5\":\"d\"}}";
		for (int save = 0; save < 20; save++) {
			Exercise exercise = newExercise(ExerciseType.MATCHING, matchingContent(5, 5), "Match the pairs");
			exercise.setValidation(validation);
			
			service.saveExercise(exercise);
			
			JsonNode content = TrainingJsonUtil.parseJsonNode(exercise.getContent());
			JsonNode matches = TrainingJsonUtil.parseJsonNode(validation).get("correctMatches");
			List<String> rightIds = new ArrayList<>();
			content.get("rightItems").forEach(item -> rightIds.add(item.get("id").asText()));
			assertEquals(Arrays.asList("a", "b", "c", "d", "e"), rightIds.stream().sorted().collect(Collectors.toList()));
			for (int row = 0; row < 5; row++) {
				assertNotEquals(matches.get(content.get("leftItems").get(row).get("id").asText()).asText(),
				    rightIds.get(row));
			}
		}
	}
	
	@Test
	public void saveExercise_shouldKeepTheSavedOrderWhenNeitherTheItemsNorTheAnswerChanged() {
		StringBuilder content = new StringBuilder("{\"instructions\":{\"en\":\"Order the steps.\"},\"items\":[");
		for (int i = 1; i <= 6; i++) {
			content.append(i > 1 ? "," : "").append("{\"id\":\"").append(i).append("\",\"text\":{\"en\":\"Step ").append(i)
			        .append("\"}}");
		}
		Exercise ordering = newExercise(ExerciseType.ORDERING, content.append("]}").toString(), "Order the steps");
		ordering.setValidation("{\"correctOrder\":[\"1\",\"2\",\"3\",\"4\",\"5\",\"6\"]}");
		service.saveExercise(ordering);
		Exercise matching = newExercise(ExerciseType.MATCHING, matchingContent(6, 6), "Match the pairs");
		matching.setValidation(
		    "{\"correctMatches\":{\"1\":\"a\",\"2\":\"b\",\"3\":\"c\",\"4\":\"d\",\"5\":\"e\",\"6\":\"f\"}}");
		service.saveExercise(matching);
		Context.flushSession();
		String orderingContent = ordering.getContent();
		String matchingContent = matching.getContent();
		
		ordering.getNames().iterator().next().setName("Order the six steps");
		service.saveExercise(ordering);
		matching.getNames().iterator().next().setName("Match the six pairs");
		service.saveExercise(matching);
		
		assertEquals(orderingContent, ordering.getContent());
		assertEquals(matchingContent, matching.getContent());
	}
	
	@Test
	public void saveExercise_shouldKeepTheSavedOrderWhenTheEditorPostsTheItemsInTheCorrectOrder() {
		StringBuilder content = new StringBuilder("{\"instructions\":{\"en\":\"Order the steps.\"},\"items\":[");
		for (int i = 1; i <= 6; i++) {
			content.append(i > 1 ? "," : "").append("{\"id\":\"").append(i).append("\",\"text\":{\"en\":\"Step ").append(i)
			        .append("\"}}");
		}
		String correctOrder = content.append("]}").toString();
		Exercise ordering = newExercise(ExerciseType.ORDERING, correctOrder, "Order the steps");
		ordering.setValidation("{\"correctOrder\":[\"1\",\"2\",\"3\",\"4\",\"5\",\"6\"]}");
		service.saveExercise(ordering);
		Exercise matching = newExercise(ExerciseType.MATCHING, matchingContent(6, 6), "Match the pairs");
		matching.setValidation(
		    "{\"correctMatches\":{\"1\":\"a\",\"2\":\"b\",\"3\":\"c\",\"4\":\"d\",\"5\":\"e\",\"6\":\"f\"}}");
		service.saveExercise(matching);
		Context.flushSession();
		String orderingContent = ordering.getContent();
		String matchingContent = matching.getContent();
		
		ordering.setContent(correctOrder);
		service.saveExercise(ordering);
		matching.setContent(matchingContent(6, 6));
		service.saveExercise(matching);
		
		assertEquals(orderingContent, ordering.getContent());
		assertEquals(matchingContent, matching.getContent());
	}
	
	@Test
	public void saveExercise_shouldKeepASinglePairOfAMatchingExercise() {
		Exercise exercise = newExercise(ExerciseType.MATCHING, matchingContent(1, 1), "Match the pair");
		exercise.setValidation("{\"correctMatches\":{\"1\":\"a\"}}");
		
		assertNotNull(service.saveExercise(exercise).getId());
		
		assertEquals("a", TrainingJsonUtil.parseJsonNode(exercise.getContent()).get("rightItems").get(0).get("id").asText());
	}
	
	@Test
	public void saveExercise_shouldRefuseToChangeTheTypeOfAnAnsweredExercise() {
		Context.addProxyPrivilege(TrainingPrivilegeConstants.MANAGE_COURSES);
		Exercise answered = service.getExerciseByUuid("e0000000-0000-0000-0000-000000000001");
		answered.setExerciseType(ExerciseType.ORDERING);
		answered.setContent(ORDERING_CONTENT);
		answered.setValidation("{\"correctOrder\":[\"1\",\"2\"]}");
		answered.getNames().addAll(newExercise(ExerciseType.ORDERING, ORDERING_CONTENT, "Order the steps").getNames());
		answered.getNames().forEach(name -> name.setExercise(answered));
		
		assertThrows(TrainingRuleException.class, () -> service.saveExercise(answered));
	}
	
	@Test
	public void saveExercise_shouldRejectANameLongerThanItsColumn() {
		Exercise exercise = newExercise(ExerciseType.TRUE_FALSE, TRUE_FALSE_CONTENT, StringUtils.repeat("x", 256));
		exercise.setValidation("{\"correctAnswer\":true}");
		assertThrows(ValidationException.class, () -> service.saveExercise(exercise));
	}
	
	@Test
	public void saveExercise_shouldSaveContentAndFeedbackLongerThanTheDefaultColumnLength() {
		String longText = StringUtils.repeat("x", 5000);
		Exercise exercise = newExercise(ExerciseType.TRUE_FALSE, "{\"statement\":{\"en\":\"" + longText + "\"}}",
		    "OpenMRS is open source");
		exercise.setValidation("{\"correctAnswer\":true}");
		exercise.setFeedback("{\"correct\":{\"en\":\"" + longText + "\"},\"incorrect\":{\"en\":\"" + longText + "\"}}");
		
		assertNotNull(service.saveExercise(exercise).getId());
	}
	
	@Test
	public void getMaximumPropertyLength_shouldAllowAttemptResponsesLongerThanTheDefaultColumnLength() {
		assertTrue(Context.getAdministrationService().getMaximumPropertyLength(ExerciseAttempt.class, "response") > 65535);
	}
	
	@Test
	public void getStudentMetadata_shouldListTheConceptAStudentSubmittedAndRetireIt() {
		Context.addProxyPrivilege(PrivilegeConstants.GET_CONCEPTS);
		Concept concept = Context.getConceptService().getConcept(3);
		concept.setCreator(enrollment.getUser());
		concept.setDateCreated(new Date());
		submitCreatedConcept(concept.getUuid());
		Context.addProxyPrivilege(TrainingPrivilegeConstants.MANAGE_COURSES);
		
		List<StudentMetadata> metadata = service.getStudentMetadata(null, null, null);
		assertEquals(1, metadata.size());
		assertEquals(StudentMetadata.Type.CONCEPT, metadata.get(0).getType());
		assertEquals(concept.getUuid(), metadata.get(0).getUuid());
		assertFalse(metadata.get(0).isRetired());
		
		assertEquals(1, service.getCountOfStudentMetadata(null));
		assertTrue(service.getStudentMetadata(null, 1, 10).isEmpty());
		assertEquals(1, service.getStudentMetadata("CREATE a", null, null).size());
		assertTrue(service.getStudentMetadata("another word", null, null).isEmpty());
		
		service.retireStudentMetadata(concept.getUuid(), "Practice");
		
		assertTrue(concept.getRetired());
		assertEquals("Practice", concept.getRetireReason());
	}
	
	@Test
	public void getStudentMetadata_shouldLeaveOutAConceptTheStudentDidNotCreate() {
		Context.addProxyPrivilege(PrivilegeConstants.GET_CONCEPTS);
		String uuid = Context.getConceptService().getConcept(3).getUuid();
		submitCreatedConcept(uuid);
		Context.addProxyPrivilege(TrainingPrivilegeConstants.MANAGE_COURSES);
		
		assertTrue(service.getStudentMetadata(null, null, null).isEmpty());
		assertThrows(TrainingRuleException.class, () -> service.retireStudentMetadata(uuid, "Practice"));
	}
	
	@Test
	public void retireStudentMetadata_shouldRefuseAConceptNoStudentSubmitted() {
		Context.addProxyPrivilege(PrivilegeConstants.GET_CONCEPTS);
		String uuid = Context.getConceptService().getConcept(3).getUuid();
		Context.addProxyPrivilege(TrainingPrivilegeConstants.MANAGE_COURSES);
		
		assertThrows(TrainingRuleException.class, () -> service.retireStudentMetadata(uuid, "Practice"));
	}
	
	@Test
	public void getStudentMetadata_shouldListAConceptAnotherStudentNamedLater() {
		Context.addProxyPrivilege(PrivilegeConstants.GET_CONCEPTS);
		Concept concept = Context.getConceptService().getConcept(3);
		concept.setCreator(enrollment.getUser());
		concept.setDateCreated(new Date());
		submitCreatedConcept(concept.getUuid());
		Context.addProxyPrivilege(TrainingPrivilegeConstants.VIEW_ANALYTICS);
		submitCreatedConcept(concept.getUuid(), Context.getService(TrainingEnrollmentService.class)
		        .getCourseEnrollmentByUuid("n0000000-0000-0000-0000-000000000003"));
		Context.addProxyPrivilege(TrainingPrivilegeConstants.MANAGE_COURSES);
		
		List<StudentMetadata> metadata = service.getStudentMetadata(null, null, null);
		assertEquals(1, metadata.size());
		assertEquals(enrollment.getUser().getPersonName().getFullName(), metadata.get(0).getStudentName());
	}
	
	private void submitCreatedConcept(String conceptUuid) {
		submitCreatedConcept(conceptUuid, enrollment);
	}
	
	/** Records a graded attempt at a concept creation exercise that names the concept. */
	private void submitCreatedConcept(String conceptUuid, CourseEnrollment enrollment) {
		Exercise exercise = newExercise(ExerciseType.CONCEPT_CREATION, "{}", "Create a concept");
		exerciseDao.saveExercise(exercise);
		ExerciseAttempt attempt = new ExerciseAttempt();
		attempt.setExercise(exercise);
		attempt.setEnrollment(enrollment);
		attempt.setAttemptNumber(1);
		attempt.setStatus(ExerciseAttemptStatus.COMPLETED);
		attempt.setDateStarted(new Date());
		attempt.setDateCompleted(new Date());
		attempt.setResponse("{\"conceptUuid\":\"" + conceptUuid + "\"}");
		attempt.setMetadataUuid(conceptUuid);
		attempt.setCorrect(false);
		exerciseDao.saveExerciseAttempt(attempt);
	}
	
	/** Left items 1, 2, ... and right items a, b, ..., each in that order. */
	private static String matchingContent(int leftItems, int rightItems) {
		StringBuilder content = new StringBuilder("{\"instructions\":{\"en\":\"Match the pairs.\"},\"leftItems\":[");
		for (int i = 1; i <= leftItems; i++) {
			content.append(i > 1 ? "," : "").append("{\"id\":\"").append(i).append("\",\"text\":{\"en\":\"Left ").append(i)
			        .append("\"}}");
		}
		content.append("],\"rightItems\":[");
		for (int i = 0; i < rightItems; i++) {
			char id = (char) ('a' + i);
			content.append(i > 0 ? "," : "").append("{\"id\":\"").append(id).append("\",\"text\":{\"en\":\"Right ")
			        .append(id).append("\"}}");
		}
		return content.append("]}").toString();
	}
	
	private static Exercise newExercise(ExerciseType type, String content, String englishName) {
		Context.addProxyPrivilege(TrainingPrivilegeConstants.MANAGE_COURSES);
		Exercise exercise = new Exercise();
		exercise.setExerciseType(type);
		exercise.setContent(content);
		ExerciseName name = new ExerciseName();
		name.setExercise(exercise);
		name.setLocale(Locale.ENGLISH);
		name.setName(englishName);
		exercise.getNames().add(name);
		return exercise;
	}
}
