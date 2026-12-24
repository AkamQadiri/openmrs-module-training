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
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openmrs.Concept;
import org.openmrs.Form;
import org.openmrs.ConceptName;
import org.openmrs.User;
import org.openmrs.api.APIAuthenticationException;
import org.openmrs.api.ConceptNameType;
import org.openmrs.api.ConceptService;
import org.openmrs.api.ValidationException;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.api.dao.TrainingExerciseDao;
import org.openmrs.module.training.api.impl.TrainingExerciseServiceImpl;
import org.openmrs.module.training.api.util.InThreadTrainingDaemon;
import org.openmrs.module.training.api.util.TrainingJsonUtil;
import org.openmrs.module.training.api.util.TrainingPrivilegeConstants;
import org.openmrs.module.training.model.CourseCompletion;
import org.openmrs.module.training.model.CourseEnrollment;
import org.openmrs.module.training.model.CourseModule;
import org.openmrs.module.training.model.CourseModuleType;
import org.openmrs.module.training.model.Exercise;
import org.openmrs.module.training.model.ExerciseAttempt;
import org.openmrs.module.training.model.ExerciseAttemptStatus;
import org.openmrs.module.training.model.ExerciseName;
import org.openmrs.module.training.model.ExerciseRegradeResult;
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
		InThreadTrainingDaemon.<TrainingExerciseServiceImpl> implementationOf(service)
		        .setDaemon(new InThreadTrainingDaemon());
		Context.becomeUser(STUDENT);
		enrollment = Context.getService(TrainingEnrollmentService.class)
		        .getCourseEnrollmentByUuid("n0000000-0000-0000-0000-000000000005");
	}
	
	@AfterEach
	public void restoreDaemon() {
		InThreadTrainingDaemon.<TrainingExerciseServiceImpl> implementationOf(service)
		        .setDaemon(InThreadTrainingDaemon.realDaemon());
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
	public void submitExerciseAttempt_shouldRefuseWithoutGradingWhenTheStudentHasNoConceptWithTheRequiredName() {
		Context.logout();
		authenticate();
		Exercise exercise = newExercise(ExerciseType.CONCEPT_CREATION,
		    "{\"requirements\":{\"name\":{\"primary\":{\"en\":\"Weight\"}}}}", "Create a weight concept");
		exercise.setAllowRetry(false);
		service.saveExercise(exercise);
		CourseModule module = new CourseModule();
		module.setCourse(enrollment.getCourse());
		module.setModuleType(CourseModuleType.EXERCISE);
		module.setExercise(exercise);
		module.setSortWeight(0);
		Context.getService(TrainingCourseService.class).saveCourseModule(module);
		Context.becomeUser(STUDENT);
		Context.addProxyPrivilege(PrivilegeConstants.GET_CONCEPTS);
		
		ExerciseAttempt attempt = service.startExerciseAttempt(enrollment, exercise);
		
		assertThrows(TrainingRuleException.class, () -> service.submitExerciseAttempt(attempt, "{}"));
		assertEquals(ExerciseAttemptStatus.IN_PROGRESS, attempt.getStatus());
		assertNull(attempt.getCorrect());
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
	public void saveExercise_shouldPutNoItemOfAnOrderingExerciseInItsCorrectPlace() {
		List<String> correctOrder = Arrays.asList("1", "2", "3", "4");
		// Repeated, as the items are shuffled.
		for (int i = 0; i < 20; i++) {
			Exercise exercise = newExercise(ExerciseType.ORDERING,
			    "{\"instructions\":{\"en\":\"Order the steps.\"},\"items\":["
			            + correctOrder.stream().map(id -> "{\"id\":\"" + id + "\",\"text\":{\"en\":\"Step " + id + "\"}}")
			                    .collect(Collectors.joining(","))
			            + "]}",
			    "Order the steps " + i);
			exercise.setValidation("{\"correctOrder\":[\"1\",\"2\",\"3\",\"4\"]}");
			service.saveExercise(exercise);
			
			JsonNode items = TrainingJsonUtil.parseJsonNode(exercise.getContent()).get("items");
			assertEquals(4, items.size());
			for (int position = 0; position < items.size(); position++) {
				assertNotEquals(correctOrder.get(position), items.path(position).path("id").asText());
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
		Context.removeProxyPrivilege(PrivilegeConstants.GET_CONCEPTS);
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
		// Only the first ten words count, so that no search makes a query of thousands of conditions.
		assertEquals(1, service.getStudentMetadata("a a a a a a a a a a another", null, null).size());
		
		service.retireStudentMetadata(concept.getUuid(), "Practice");
		
		assertFalse(Context.hasPrivilege(PrivilegeConstants.MANAGE_CONCEPTS));
		assertTrue(concept.getRetired());
		assertEquals("Practice", concept.getRetireReason());
		assertEquals(Context.getAuthenticatedUser(), concept.getRetiredBy());
	}
	
	@Test
	public void getStudentMetadata_shouldLeaveOutAConceptTheStudentDidNotCreate() {
		Context.addProxyPrivilege(PrivilegeConstants.GET_CONCEPTS);
		String uuid = Context.getConceptService().getConcept(3).getUuid();
		submitCreatedConcept(uuid);
		Context.addProxyPrivilege(TrainingPrivilegeConstants.MANAGE_COURSES);
		
		assertTrue(service.getStudentMetadata(null, null, null).isEmpty());
		assertFalse(service.retireStudentMetadata(uuid, "Practice"));
	}
	
	@Test
	public void retireStudentMetadata_shouldRefuseAConceptNoStudentSubmitted() {
		Context.addProxyPrivilege(PrivilegeConstants.GET_CONCEPTS);
		String uuid = Context.getConceptService().getConcept(3).getUuid();
		Context.addProxyPrivilege(TrainingPrivilegeConstants.MANAGE_COURSES);
		
		assertFalse(service.retireStudentMetadata(uuid, "Practice"));
	}
	
	@Test
	public void getStudentMetadata_shouldLeaveOutAConceptTheStudentCreatedButNamedInAFormCreationAttempt() {
		Context.addProxyPrivilege(PrivilegeConstants.GET_CONCEPTS);
		Concept concept = Context.getConceptService().getConcept(3);
		concept.setCreator(enrollment.getUser());
		concept.setDateCreated(new Date());
		submitCreated(ExerciseType.FORM_CREATION, concept.getUuid(), enrollment);
		Context.removeProxyPrivilege(PrivilegeConstants.GET_CONCEPTS);
		Context.addProxyPrivilege(TrainingPrivilegeConstants.MANAGE_COURSES);
		
		assertTrue(service.getStudentMetadata(null, null, null).isEmpty());
		assertFalse(service.retireStudentMetadata(concept.getUuid(), "Practice"));
		assertFalse(concept.getRetired());
	}
	
	@Test
	public void retireStudentMetadata_shouldRetireTheStudentsFormAndNotAConceptWithItsUuid() {
		Context.addProxyPrivilege(PrivilegeConstants.GET_CONCEPTS);
		Context.addProxyPrivilege(PrivilegeConstants.MANAGE_FORMS);
		Concept concept = Context.getConceptService().getConcept(3);
		Form form = new Form();
		form.setName("Intake");
		form.setVersion("1.0");
		form.setUuid(concept.getUuid());
		form.setCreator(enrollment.getUser());
		form.setDateCreated(new Date());
		Context.getFormService().saveForm(form);
		submitCreated(ExerciseType.FORM_CREATION, form.getUuid(), enrollment);
		Context.removeProxyPrivilege(PrivilegeConstants.GET_CONCEPTS);
		Context.removeProxyPrivilege(PrivilegeConstants.MANAGE_FORMS);
		Context.addProxyPrivilege(TrainingPrivilegeConstants.MANAGE_COURSES);
		
		List<StudentMetadata> metadata = service.getStudentMetadata(null, null, null);
		assertEquals(1, metadata.size());
		assertEquals(StudentMetadata.Type.FORM, metadata.get(0).getType());
		assertTrue(service.retireStudentMetadata(form.getUuid(), "Practice"));
		assertTrue(form.getRetired());
		assertFalse(concept.getRetired());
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
	
	@Test
	public void regradeExercise_shouldGradeTheFirstAnswerAgainAndUpdateTheResultOfTheCompletedCourse() {
		enrollment.getCourse().setPassMark(50);
		ExerciseAttempt attempt = service.startExerciseAttempt(enrollment, singleTryExercise());
		service.submitExerciseAttempt(attempt, "{\"answer\":true}");
		Date dateCompleted = enrollment.getDateCompleted();
		CourseCompletion completion = Context.getService(TrainingEnrollmentService.class)
		        .getCurrentCourseCompletion(enrollment);
		// Exercise 1 was completed without a graded attempt, so it counts as wrong.
		assertEquals(50, completion.getScore());
		assertTrue(completion.getPassed());
		
		Context.addProxyPrivilege(TrainingPrivilegeConstants.MANAGE_COURSES);
		Exercise exercise = singleTryExercise();
		exercise.setValidation("{\"correctAnswer\":false}");
		ExerciseRegradeResult result = service.regradeExercise(exercise);
		
		assertEquals(1, result.getRegraded());
		assertEquals(1, result.getChanged());
		assertFalse(attempt.getCorrect());
		assertEquals(0, enrollment.getScore());
		assertEquals(0, enrollment.getExercisesCorrect());
		assertEquals(2, enrollment.getExercisesCounted());
		assertFalse(enrollment.getPassed());
		assertEquals(dateCompleted, enrollment.getDateCompleted());
		assertEquals(0, completion.getScore());
		assertFalse(completion.getPassed());
		assertEquals(Context.getAuthenticatedUser(), exercise.getRegradedBy());
		assertNotNull(exercise.getDateRegraded());
	}
	
	@Test
	public void regradeExercise_shouldKeepTheExercisesTheCourseWasCompletedWith() {
		Exercise exercise = completeWithExerciseThreeWrongThenMakeExerciseOneOptional();
		
		service.regradeExercise(exercise);
		
		// Exercise 1 no longer counts in the course, but it did when the course was completed: 1 of 2.
		assertEquals(1, enrollment.getExercisesCorrect());
		assertEquals(2, enrollment.getExercisesCounted());
		assertEquals(50, enrollment.getScore());
		assertFalse(enrollment.getPassed());
		CourseCompletion completion = Context.getService(TrainingEnrollmentService.class)
		        .getCurrentCourseCompletion(enrollment);
		assertEquals(50, completion.getScore());
		assertFalse(completion.getPassed());
	}
	
	@Test
	public void regradeExercise_shouldLeaveAResultThatDoesNotCountTheExercise() {
		Context.addProxyPrivilege(TrainingPrivilegeConstants.MANAGE_COURSES);
		TrainingCourseService courseService = Context.getService(TrainingCourseService.class);
		CourseModule exerciseOneModule = courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000002");
		exerciseOneModule.setRequired(false);
		courseService.saveCourseModule(exerciseOneModule);
		service.submitExerciseAttempt(service.startExerciseAttempt(enrollment, singleTryExercise()), "{\"answer\":true}");
		assertEquals(100, enrollment.getScore());
		Exercise exerciseOne = service.getExerciseByUuid("e0000000-0000-0000-0000-000000000001");
		service.submitExerciseAttempt(service.startExerciseAttempt(enrollment, exerciseOne), "{\"answer\":true}");
		exerciseOne.setValidation("{\"correctAnswer\":true}");
		
		assertEquals(1, service.regradeExercise(exerciseOne).getChanged());
		assertEquals(100, enrollment.getScore());
		assertEquals(1, enrollment.getExercisesCorrect());
		assertEquals(1, enrollment.getExercisesCounted());
	}
	
	/**
	 * Completes the course with exercise 3 answered wrongly and exercise 1 without a graded attempt (0
	 * of 2 with a pass mark of 60), makes exercise 1 optional and fixes exercise 3's answer to match
	 * the student's.
	 * 
	 * @return exercise 3
	 */
	private Exercise completeWithExerciseThreeWrongThenMakeExerciseOneOptional() {
		enrollment.getCourse().setPassMark(60);
		service.submitExerciseAttempt(service.startExerciseAttempt(enrollment, singleTryExercise()), "{\"answer\":false}");
		assertEquals(0, enrollment.getScore());
		Context.addProxyPrivilege(TrainingPrivilegeConstants.MANAGE_COURSES);
		TrainingCourseService courseService = Context.getService(TrainingCourseService.class);
		CourseModule exerciseOne = courseService.getCourseModuleByUuid("m0000000-0000-0000-0000-000000000002");
		exerciseOne.setRequired(false);
		courseService.saveCourseModule(exerciseOne);
		Exercise exercise = singleTryExercise();
		exercise.setValidation("{\"correctAnswer\":false}");
		return exercise;
	}
	
	@Test
	public void regradeExercise_shouldGradeOnlyTheFirstGradedAttemptOfEachEnrollment() {
		Exercise exercise = service.getExerciseByUuid("e0000000-0000-0000-0000-000000000001");
		ExerciseAttempt wrong = service.startExerciseAttempt(enrollment, exercise);
		service.submitExerciseAttempt(wrong, "{\"answer\":true}");
		ExerciseAttempt right = service.startExerciseAttempt(enrollment, exercise);
		service.submitExerciseAttempt(right, "{\"answer\":false}");
		
		Context.addProxyPrivilege(TrainingPrivilegeConstants.MANAGE_COURSES);
		exercise.setValidation("{\"correctAnswer\":true}");
		ExerciseRegradeResult result = service.regradeExercise(exercise);
		
		assertEquals(1, result.getRegraded());
		assertEquals(1, result.getChanged());
		assertTrue(wrong.getCorrect());
		assertTrue(right.getCorrect());
		assertNull(enrollment.getScore());
	}
	
	@Test
	public void regradeExercise_shouldLeaveAnAttemptWhoseConceptIsGone() {
		Exercise exercise = submitCreatedConcept("f0000000-0000-0000-0000-000000000099");
		Context.addProxyPrivilege(TrainingPrivilegeConstants.MANAGE_COURSES);
		// Which the instructor role has through the student role.
		Context.addProxyPrivilege(PrivilegeConstants.GET_CONCEPTS);
		
		ExerciseRegradeResult result = service.regradeExercise(exercise);
		
		assertEquals(0, result.getRegraded());
		assertEquals(0, result.getChanged());
		assertNotNull(exercise.getDateRegraded());
	}
	
	@Test
	public void regradeExercise_shouldLeaveAnAttemptGradedAgainstSomeoneElsesConcept() {
		// A concept of the standard test data, which the admin created, and which a submission can no
		// longer name, though one saved before that was refused can.
		Exercise exercise = submitCreatedConcept("0cbe2ed3-cd5f-4f46-9459-26127c9265ab");
		Context.addProxyPrivilege(TrainingPrivilegeConstants.MANAGE_COURSES);
		Context.addProxyPrivilege(PrivilegeConstants.GET_CONCEPTS);
		
		ExerciseRegradeResult result = service.regradeExercise(exercise);
		
		assertEquals(0, result.getRegraded());
		assertNotNull(exercise.getDateRegraded());
	}
	
	@Test
	public void regradeExercise_shouldLeaveAConceptCreationAttemptTheStudentStartedAgainLater() {
		Context.addProxyPrivilege(PrivilegeConstants.GET_CONCEPTS);
		Concept concept = Context.getConceptService().getConcept(3);
		concept.setCreator(enrollment.getUser());
		Exercise exercise = submitCreatedConcept(concept.getUuid());
		ExerciseAttempt later = new ExerciseAttempt();
		later.setExercise(exercise);
		later.setEnrollment(enrollment);
		later.setAttemptNumber(2);
		later.setStatus(ExerciseAttemptStatus.IN_PROGRESS);
		later.setDateStarted(new Date());
		exerciseDao.saveExerciseAttempt(later);
		Context.addProxyPrivilege(TrainingPrivilegeConstants.MANAGE_COURSES);
		
		assertEquals(0, service.regradeExercise(exercise).getRegraded());
	}
	
	@Test
	public void regradeExercise_shouldLeaveTheResultWhenTheFirstAnswerCameAfterTheCourseWasCompleted() {
		enrollment.getCourse().setPassMark(50);
		service.submitExerciseAttempt(service.startExerciseAttempt(enrollment, singleTryExercise()), "{\"answer\":true}");
		// Exercise 1 was completed without a graded attempt, so the result counts it as wrong: 1 of 2.
		assertEquals(1, enrollment.getExercisesCorrect());
		enrollment.setDateCompleted(new Date(enrollment.getDateCompleted().getTime() - 60000));
		Context.flushSession();
		Exercise exerciseOne = service.getExerciseByUuid("e0000000-0000-0000-0000-000000000001");
		// Exercise 1's answer is false.
		service.submitExerciseAttempt(service.startExerciseAttempt(enrollment, exerciseOne), "{\"answer\":false}");
		
		Context.addProxyPrivilege(TrainingPrivilegeConstants.MANAGE_COURSES);
		exerciseOne.setValidation("{\"correctAnswer\":true}");
		
		assertEquals(1, service.regradeExercise(exerciseOne).getChanged());
		assertEquals(1, enrollment.getExercisesCorrect());
		assertEquals(50, enrollment.getScore());
		assertTrue(enrollment.getPassed());
	}
	
	@Test
	public void regradeExercise_shouldRequireTheManagePrivilege() {
		assertThrows(APIAuthenticationException.class, () -> service.regradeExercise(singleTryExercise()));
	}
	
	private Exercise submitCreatedConcept(String conceptUuid) {
		return submitCreated(ExerciseType.CONCEPT_CREATION, conceptUuid, enrollment);
	}
	
	private Exercise submitCreatedConcept(String conceptUuid, CourseEnrollment enrollment) {
		return submitCreated(ExerciseType.CONCEPT_CREATION, conceptUuid, enrollment);
	}
	
	/** Records a graded attempt at a concept or form creation exercise that names the uuid. */
	private Exercise submitCreated(ExerciseType type, String uuid, CourseEnrollment enrollment) {
		Exercise exercise = newExercise(type, "{}", "Create a concept");
		exerciseDao.saveExercise(exercise);
		ExerciseAttempt attempt = new ExerciseAttempt();
		attempt.setExercise(exercise);
		attempt.setEnrollment(enrollment);
		attempt.setAttemptNumber(1);
		attempt.setStatus(ExerciseAttemptStatus.COMPLETED);
		attempt.setDateStarted(new Date());
		attempt.setDateCompleted(new Date());
		attempt.setResponse(
		    "{\"" + (type == ExerciseType.CONCEPT_CREATION ? "conceptUuid" : "formUuid") + "\":\"" + uuid + "\"}");
		attempt.setMetadataUuid(uuid);
		attempt.setCorrect(false);
		exerciseDao.saveExerciseAttempt(attempt);
		return exercise;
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
