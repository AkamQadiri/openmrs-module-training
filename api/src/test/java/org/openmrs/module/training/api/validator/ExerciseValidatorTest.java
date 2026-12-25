/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.training.api.validator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Locale;

import org.junit.jupiter.api.Test;
import org.openmrs.api.ValidationException;
import org.openmrs.module.training.model.Exercise;
import org.openmrs.module.training.model.ExerciseName;
import org.openmrs.module.training.model.ExerciseType;
import org.openmrs.test.jupiter.BaseModuleContextSensitiveTest;
import org.springframework.validation.BindException;
import org.springframework.validation.Errors;

public class ExerciseValidatorTest extends BaseModuleContextSensitiveTest {
	
	private static final String ORDERING = "{\"instructions\":{\"en\":\"Order\"},\"items\":["
	        + "{\"id\":\"1\",\"text\":{\"en\":\"A\"}},{\"id\":\"2\",\"text\":{\"en\":\"B\"}}]}";
	
	private static final String MATCHING = "{\"instructions\":{\"en\":\"Match\"},"
	        + "\"leftItems\":[{\"id\":\"1\",\"text\":{\"en\":\"A\"}},{\"id\":\"2\",\"text\":{\"en\":\"B\"}}],"
	        + "\"rightItems\":[{\"id\":\"a\",\"text\":{\"en\":\"x\"}},{\"id\":\"b\",\"text\":{\"en\":\"y\"}}]}";
	
	private static final String FILL_IN_BLANK = "{\"text\":{\"en\":\"A {1} and a {2}.\",\"fr\":\"Un {1} et un {2}.\"},"
	        + "\"options\":[{\"en\":\"concept\",\"fr\":\"concept\"},{\"en\":\"form\",\"fr\":\"formulaire\"}]}";
	
	@Test
	public void validate_shouldRejectAMultipleChoiceAnswerThatIsNotAnOption() {
		String content = "{\"question\":{\"en\":\"Q\"},\"options\":[{\"id\":\"a\",\"text\":{\"en\":\"x\"}},"
		        + "{\"id\":\"b\",\"text\":{\"en\":\"y\"}}]}";
		
		assertEquals("training.exercise.validation.notAnOption",
		    validationError(ExerciseType.MULTIPLE_CHOICE, content, "{\"correctAnswers\":[\"c\"]}"));
		assertValid(ExerciseType.MULTIPLE_CHOICE, content, "{\"correctAnswers\":[\"b\"]}");
		assertEquals("training.exercise.validation.severalAnswers",
		    validationError(ExerciseType.MULTIPLE_CHOICE, content, "{\"correctAnswers\":[\"a\",\"b\"]}"));
		assertValid(ExerciseType.MULTIPLE_CHOICE, content.replace("\"options\"", "\"multipleAnswers\":true,\"options\""),
		    "{\"correctAnswers\":[\"a\",\"b\"]}");
	}
	
	@Test
	public void validate_shouldCheckTheAnswerToEachQuestion() {
		String content = "{\"questions\":[{\"id\":\"q1\",\"type\":\"ORDERING\",\"content\":" + ORDERING + "},"
		        + "{\"id\":\"q2\",\"type\":\"MATCHING\",\"content\":" + MATCHING + "}]}";
		String matches = "\"q2\":{\"correctMatches\":{\"1\":\"a\",\"2\":\"b\"}}}}";
		
		assertValid(ExerciseType.QUESTION_SET, content,
		    "{\"questions\":{\"q1\":{\"correctOrder\":[\"1\",\"2\"]}," + matches);
		assertEquals("training.exercise.validation.orderItems", validationError(ExerciseType.QUESTION_SET, content,
		    "{\"questions\":{\"q1\":{\"correctOrder\":[\"1\",\"3\"]}," + matches));
		// The second question has no answer.
		assertEquals("training.exercise.validation.invalid", validationError(ExerciseType.QUESTION_SET, content,
		    "{\"questions\":{\"q1\":{\"correctOrder\":[\"1\",\"2\"]}}}"));
		// The content of a question matches the schema of its type.
		assertThrows(ValidationException.class, () -> TrainingJsonSchemaValidator.get()
		        .validateExerciseContent(content.replace("ORDERING", "TRUE_FALSE"), ExerciseType.QUESTION_SET));
	}
	
	@Test
	public void validate_shouldRejectAnOrderThatLeavesOutOrRepeatsAnItem() {
		assertEquals("training.exercise.validation.orderItems",
		    validationError(ExerciseType.ORDERING, ORDERING, "{\"correctOrder\":[\"1\",\"3\"]}"));
		assertEquals("training.exercise.validation.orderItems",
		    validationError(ExerciseType.ORDERING, ORDERING, "{\"correctOrder\":[\"2\",\"1\",\"3\"]}"));
		assertValid(ExerciseType.ORDERING, ORDERING, "{\"correctOrder\":[\"2\",\"1\"]}");
	}
	
	@Test
	public void validate_shouldRejectMatchesThatLeaveOutAnItemOrNameNoOption() {
		assertEquals("training.exercise.validation.matchesItems",
		    validationError(ExerciseType.MATCHING, MATCHING, "{\"correctMatches\":{\"1\":\"a\"}}"));
		assertEquals("training.exercise.validation.matchesItems",
		    validationError(ExerciseType.MATCHING, MATCHING, "{\"correctMatches\":{\"1\":\"a\",\"2\":\"c\"}}"));
		assertValid(ExerciseType.MATCHING, MATCHING, "{\"correctMatches\":{\"1\":\"b\",\"2\":\"b\"}}");
	}
	
	@Test
	public void validate_shouldRejectBlanksWithoutAnAnswerFromTheOptions() {
		assertEquals("training.exercise.validation.blanksAnswered",
		    validationError(ExerciseType.FILL_IN_BLANK, FILL_IN_BLANK, "{\"correctAnswers\":{\"1\":\"concept\"}}"));
		assertEquals("training.exercise.validation.blanksAnswered", validationError(ExerciseType.FILL_IN_BLANK,
		    FILL_IN_BLANK, "{\"correctAnswers\":{\"1\":\"concept\",\"2\":\"formulaire\"}}"));
		// Students can put each option in one blank only.
		assertEquals("training.exercise.validation.blanksAnswered", validationError(ExerciseType.FILL_IN_BLANK,
		    FILL_IN_BLANK, "{\"correctAnswers\":{\"1\":\"concept\",\"2\":\"Concept \"}}"));
		assertValid(ExerciseType.FILL_IN_BLANK, FILL_IN_BLANK, "{\"correctAnswers\":{\"1\":\" Concept\",\"2\":\"form\"}}");
	}
	
	@Test
	public void validate_shouldCompareAnswersWithOptionsAsTheGraderDoes() {
		String content = FILL_IN_BLANK.replace("\"en\":\"concept\"", "\"en\":\"Caf\u00e9\"");
		
		assertValid(ExerciseType.FILL_IN_BLANK, content,
		    "{\"correctAnswers\":{\"1\":\"\ufeffCafe\u0301\u00a0\",\"2\":\"form\"}}");
	}
	
	@Test
	public void validate_shouldRejectTwoOptionsWithTheSameEnglishText() {
		String content = FILL_IN_BLANK.replace("\"en\":\"form\"", "\"en\":\"Concept \"");
		
		Errors errors = validate(
		    exercise(ExerciseType.FILL_IN_BLANK, content, "{\"correctAnswers\":{\"1\":\"concept\",\"2\":\"Concept\"}}"));
		
		assertEquals("training.exercise.content.optionsRepeated", errors.getFieldError("content").getCode());
	}
	
	@Test
	public void validate_shouldRejectAFormPageSectionOrQuestionWithoutEnglishText() {
		String form = "{\"requirements\":{\"name\":{\"en\":\"Vitals\"},\"description\":{\"en\":\"\"},\"version\":\"1\","
		        + "\"encounterType\":\"\",\"pages\":[{\"label\":{\"en\":\"Visit\"},\"sections\":[{\"label\":LABEL,"
		        + "\"questions\":[]}]}]}}";
		
		assertValid(ExerciseType.FORM_CREATION, form.replace("LABEL", "{\"en\":\"Vitals\"}"), null);
		Errors errors = validate(
		    exercise(ExerciseType.FORM_CREATION, form.replace("LABEL", "{\"en\":\" \",\"fr\":\"Signes\"}"), null));
		assertEquals("training.exercise.content.formTextsNeedEnglish", errors.getFieldError("content").getCode());
	}
	
	@Test
	public void validate_shouldRejectAnExerciseWithoutATypeWhoseContentIsNotJson() {
		Errors errors = validate(exercise(null, "{", null));
		
		assertEquals("training.exercise.type.required", errors.getFieldError("exerciseType").getCode());
	}
	
	@Test
	public void validate_shouldRejectAConceptSetMemberOrAnswerWithoutAnEnglishName() {
		String concept = "{\"requirements\":{\"codedProperties\":[{\"conceptName\":NAME}]}}";
		
		assertValid(ExerciseType.CONCEPT_CREATION, concept.replace("NAME", "{\"en\":\"Yes\"}"), null);
		Errors errors = validate(exercise(ExerciseType.CONCEPT_CREATION, concept.replace("NAME", "{\"en\":\"\"}"), null));
		assertEquals("training.exercise.content.conceptNamesNeedEnglish", errors.getFieldError("content").getCode());
	}
	
	@Test
	public void validate_shouldRejectATranslationThatLacksABlank() {
		String content = FILL_IN_BLANK.replace("Un {1} et un {2}.", "Un {1} et un formulaire.");
		
		Errors errors = validate(
		    exercise(ExerciseType.FILL_IN_BLANK, content, "{\"correctAnswers\":{\"1\":\"concept\",\"2\":\"form\"}}"));
		
		assertEquals("training.exercise.content.blanksInTranslations", errors.getFieldError("content").getCode());
	}
	
	@Test
	public void validate_shouldRejectTwoItemsWithTheSameId() {
		String content = ORDERING.replace("\"id\":\"2\"", "\"id\":\"1\"");
		
		Errors errors = validate(exercise(ExerciseType.ORDERING, content, "{\"correctOrder\":[\"1\",\"2\"]}"));
		
		assertEquals("training.exercise.content.duplicateIds", errors.getFieldError("content").getCode());
	}
	
	@Test
	public void validate_shouldRejectAMissingRetrySetting() {
		Exercise exercise = exercise(ExerciseType.ORDERING, ORDERING, "{\"correctOrder\":[\"1\",\"2\"]}");
		exercise.setAllowRetry(null);
		
		assertEquals("training.exercise.allowRetry.required", validate(exercise).getFieldError("allowRetry").getCode());
	}
	
	private static String validationError(ExerciseType type, String content, String validation) {
		Errors errors = validate(exercise(type, content, validation));
		assertFalse(errors.hasFieldErrors("content"));
		return errors.getFieldError("validation").getCode();
	}
	
	private static void assertValid(ExerciseType type, String content, String validation) {
		Errors errors = validate(exercise(type, content, validation));
		assertFalse(errors.hasErrors(), () -> errors.getAllErrors().toString());
	}
	
	private static Errors validate(Exercise exercise) {
		Errors errors = new BindException(exercise, "exercise");
		new ExerciseValidator().validate(exercise, errors);
		return errors;
	}
	
	private static Exercise exercise(ExerciseType type, String content, String validation) {
		Exercise exercise = new Exercise();
		exercise.setExerciseType(type);
		exercise.setContent(content);
		exercise.setValidation(validation);
		ExerciseName name = new ExerciseName();
		name.setExercise(exercise);
		name.setLocale(Locale.ENGLISH);
		name.setName("Exercise");
		exercise.getNames().add(name);
		return exercise;
	}
}
