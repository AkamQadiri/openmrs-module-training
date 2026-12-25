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

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openmrs.api.ValidationException;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.api.util.TrainingJsonUtil;
import org.openmrs.module.training.model.CourseAnalytics.AnswerCount;
import org.openmrs.module.training.model.CourseAnalytics.ModuleStatistics;
import org.openmrs.module.training.model.CourseAnalytics.QuestionStatistics;
import org.openmrs.module.training.model.CourseEnrollment;
import org.openmrs.module.training.model.EvaluationResult;
import org.openmrs.module.training.model.Exercise;
import org.openmrs.module.training.model.ExerciseAttempt;
import org.openmrs.module.training.model.ExerciseAttemptStatus;
import org.openmrs.module.training.model.ExerciseType;
import org.openmrs.test.jupiter.BaseModuleContextSensitiveTest;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * Exercises with several questions, and unfinished answers.
 */
public class TrainingQuestionSetTest extends BaseModuleContextSensitiveTest {
	
	private static final String CONTENT = "{\"questions\":["
	        + "{\"id\":\"q1\",\"type\":\"MULTIPLE_CHOICE\",\"content\":{\"question\":{\"en\":\"Which are vitals?\"},"
	        + "\"multipleAnswers\":true,\"options\":[{\"id\":\"a\",\"text\":{\"en\":\"Pulse\"}},"
	        + "{\"id\":\"b\",\"text\":{\"en\":\"Name\"}},{\"id\":\"c\",\"text\":{\"en\":\"Weight\"}}]}},"
	        + "{\"id\":\"q2\",\"type\":\"TRUE_FALSE\",\"content\":{\"statement\":{\"en\":\"A visit can end.\"}}},"
	        + "{\"id\":\"q3\",\"type\":\"ORDERING\",\"content\":{\"instructions\":{\"en\":\"Order.\"},\"items\":["
	        + "{\"id\":\"1\",\"text\":{\"en\":\"First\"}},{\"id\":\"2\",\"text\":{\"en\":\"Second\"}}]}}]}";
	
	private static final String VALIDATION = "{\"questions\":{\"q1\":{\"correctAnswers\":[\"a\",\"c\"]},"
	        + "\"q2\":{\"correctAnswer\":true},\"q3\":{\"correctOrder\":[\"1\",\"2\"]}}}";
	
	/** Wrong for the first question, which it answers half, and right for the others. */
	private static final String TWO_OF_THREE = "{\"answers\":{\"q1\":{\"selectedOptions\":[\"a\"]},"
	        + "\"q2\":{\"answer\":true},\"q3\":{\"order\":[\"1\",\"2\"]}}}";
	
	private TrainingExerciseService service;
	
	private CourseEnrollment enrollment;
	
	private Exercise exercise;
	
	/**
	 * Makes the exercise that the student has left in the course one with three questions.
	 */
	@BeforeEach
	public void setUp() {
		executeDataSet(DAO_DATASET);
		executeDataSet(SERVICE_DATASET);
		executeDataSet("org/openmrs/module/training/include/TrainingValidContentDataset.xml");
		executeDataSet("org/openmrs/module/training/include/TrainingCompletedPrerequisitesDataset.xml");
		service = Context.getService(TrainingExerciseService.class);
		exercise = service.getExerciseByUuid("e0000000-0000-0000-0000-000000000003");
		exercise.setExerciseType(ExerciseType.QUESTION_SET);
		exercise.setContent(CONTENT);
		exercise.setValidation(VALIDATION);
		exercise.setAllowRetry(true);
		exercise = service.saveExercise(exercise);
		Context.becomeUser(STUDENT);
		enrollment = Context.getService(TrainingEnrollmentService.class)
		        .getCourseEnrollmentByUuid("n0000000-0000-0000-0000-000000000005");
	}
	
	private ExerciseAttempt answer(String response) {
		return service.submitExerciseAttempt(service.startExerciseAttempt(enrollment, exercise), response);
	}
	
	private void becomeManager() {
		Context.logout();
		authenticate();
	}
	
	private static List<Boolean> questionGrades(ExerciseAttempt attempt) {
		return TrainingJsonUtil.fromJson(attempt.getEvaluation(), EvaluationResult.class).getQuestions().values().stream()
		        .map(EvaluationResult::isCorrect).collect(Collectors.toList());
	}
	
	@Test
	public void saveExercise_shouldPlaceTheItemsOfAnOrderingQuestionOutOfOrder() {
		JsonNode items = TrainingJsonUtil.parseJsonNode(exercise.getContent()).at("/questions/2/content/items");
		assertEquals("2", items.get(0).get("id").asText());
	}
	
	@Test
	public void submitExerciseAttempt_shouldGradeEachQuestionAndCountItInTheScore() {
		ExerciseAttempt first = answer(TWO_OF_THREE);
		
		assertFalse(first.getCorrect());
		assertEquals(Arrays.asList(false, true, true), questionGrades(first));
		assertNull(enrollment.getDateCompleted());
		assertNull(service.getCorrectAnswer(first));
		
		ExerciseAttempt second = answer(TWO_OF_THREE.replace("[\"a\"]", "[\"c\",\"a\"]"));
		
		assertTrue(second.getCorrect());
		assertEquals("{\"answers\":{\"q1\":{\"selectedOptions\":[\"a\",\"c\"]},\"q2\":{\"answer\":true},"
		        + "\"q3\":{\"order\":[\"1\",\"2\"]}}}",
		    service.getCorrectAnswer(second));
		// Exercise 1 was completed without a graded attempt, so 2 of the 4 questions count.
		assertEquals(50, enrollment.getScore());
	}
	
	@Test
	public void submitExerciseAttempt_shouldCountAQuestionLeftOutAsWrongAndRefuseAnAnswerOfAnotherShape() {
		ExerciseAttempt attempt = service.startExerciseAttempt(enrollment, exercise);
		assertThrows(ValidationException.class,
		    () -> service.submitExerciseAttempt(attempt, "{\"answers\":{\"q2\":{\"answer\":\"yes\"}}}"));
		assertEquals(Arrays.asList(false, true, false), questionGrades(answer("{\"answers\":{\"q2\":{\"answer\":true}}}")));
	}
	
	@Test
	public void saveDraftResponse_shouldKeepAnUnfinishedAnswerUntilTheAttemptIsSubmitted() {
		ExerciseAttempt attempt = service.startExerciseAttempt(enrollment, exercise);
		
		service.saveDraftResponse(attempt, "{\"answers\":{\"q1\":{\"selectedOptions\":[]}}}");
		
		assertEquals("{\"answers\":{\"q1\":{\"selectedOptions\":[]}}}",
		    service.startExerciseAttempt(enrollment, exercise).getResponse());
		assertEquals(ExerciseAttemptStatus.IN_PROGRESS, attempt.getStatus());
		service.submitExerciseAttempt(attempt, TWO_OF_THREE);
		assertThrows(TrainingRuleException.class, () -> service.saveDraftResponse(attempt, "{}"));
	}
	
	@Test
	public void saveDraftResponse_shouldRefuseMoreThanAnAnswerNeeds() {
		ExerciseAttempt attempt = service.startExerciseAttempt(enrollment, exercise);
		char[] text = new char[70000];
		Arrays.fill(text, 'a');
		assertThrows(TrainingRuleException.class,
		    () -> service.saveDraftResponse(attempt, "{\"a\":\"" + new String(text) + "\"}"));
	}
	
	@Test
	public void saveExercise_shouldRefuseToAddOrRemoveQuestionsOnceStudentsAnswered() {
		answer(TWO_OF_THREE);
		becomeManager();
		exercise.setContent(CONTENT.replace("can end", "can be ended"));
		service.saveExercise(exercise);
		
		exercise.setContent(CONTENT.replace("q3", "q4"));
		exercise.setValidation(VALIDATION.replace("q3", "q4"));
		assertThrows(TrainingRuleException.class, () -> service.saveExercise(exercise));
	}
	
	@Test
	public void saveExercise_shouldLetTheAuthorChangeTheQuestionsAfterTryingThemOut() {
		enrollment.setTest(true);
		answer(TWO_OF_THREE);
		becomeManager();
		exercise.setContent(CONTENT.replace("q3", "q4"));
		exercise.setValidation(VALIDATION.replace("q3", "q4"));
		
		service.saveExercise(exercise);
		
		Context.clearSession();
		Context.becomeUser(STUDENT);
		assertTrue(
		    service.getExerciseAttempts(enrollment).stream().noneMatch(attempt -> attempt.getExercise().equals(exercise)));
	}
	
	@Test
	public void regradeExercise_shouldChangeTheScoreByTheQuestionWhoseAnswerWasFixed() {
		exercise.setAllowRetry(false);
		ExerciseAttempt attempt = answer(TWO_OF_THREE);
		assertEquals(50, enrollment.getScore());
		becomeManager();
		exercise.setValidation(VALIDATION.replace("\"correctAnswer\":true", "\"correctAnswer\":false"));
		
		assertEquals(1, service.regradeExercise(exercise).getChanged());
		
		// The whole was wrong before and still is.
		assertEquals(Arrays.asList(false, false, true), questionGrades(attempt));
		assertEquals(25, enrollment.getScore());
		assertEquals(0, service.regradeExercise(exercise).getChanged());
	}
	
	@Test
	public void checkResponse_shouldGradeAManagersAnswerWithoutKeepingIt() {
		becomeManager();
		ExerciseAttempt checked = service.checkResponse(exercise, TWO_OF_THREE);
		
		assertEquals(Arrays.asList(false, true, true), questionGrades(checked));
		assertNull(checked.getId());
		assertThrows(ValidationException.class, () -> service.checkResponse(exercise, "{\"answer\":true}"));
		assertFalse(service.isExerciseAnswered(exercise));
	}
	
	@Test
	public void getCourseAnalytics_shouldTellHowStudentsAnsweredEachQuestion() {
		answer(TWO_OF_THREE);
		becomeManager();
		
		ModuleStatistics statistics = Context.getService(TrainingAnalyticsService.class)
		        .getCourseAnalytics(enrollment.getCourse()).getModuleStatistics().get(2);
		
		assertEquals(0.0, statistics.getFirstTryPassRate());
		assertNull(statistics.getAnswerDistribution());
		assertEquals(Arrays.asList(0.0, 100.0, 100.0),
		    statistics.getQuestions().stream().map(QuestionStatistics::getFirstTryPassRate).collect(Collectors.toList()));
		List<AnswerCount> options = statistics.getQuestions().get(0).getAnswerDistribution();
		assertEquals(Arrays.asList(1L, 0L, 0L), options.stream().map(AnswerCount::getCount).collect(Collectors.toList()));
		assertEquals(Arrays.asList(true, false, true),
		    options.stream().map(AnswerCount::isCorrect).collect(Collectors.toList()));
	}
	
	@Test
	public void startExerciseAttempt_shouldLetTheStudentPracticeAfterACorrectAnswer() {
		ExerciseAttempt correct = answer(TWO_OF_THREE.replace("[\"a\"]", "[\"a\",\"c\"]"));
		Integer score = enrollment.getScore();
		
		ExerciseAttempt practice = answer(TWO_OF_THREE);
		
		assertNotEquals(correct, practice);
		assertEquals(score, enrollment.getScore());
		assertEquals(100, enrollment.getProgressPercentage());
	}
}
