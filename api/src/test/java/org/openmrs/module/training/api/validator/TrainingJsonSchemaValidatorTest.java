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

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Locale;

import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.openmrs.api.ValidationException;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.model.ExerciseType;
import org.openmrs.test.jupiter.BaseModuleContextSensitiveTest;
import org.springframework.beans.factory.annotation.Autowired;

public class TrainingJsonSchemaValidatorTest extends BaseModuleContextSensitiveTest {
	
	private static final String HEADING = "{\"type\":\"heading\",\"content\":{\"en\":\"Title\",\"fr\":\"Titre\"},"
	        + "\"properties\":{\"level\":1}}";
	
	private static final String MEDIA = "0f3c6a2e-1b6d-4c55-9a3e-6c1b8f0d2a11";
	
	@Autowired
	private TrainingJsonSchemaValidator validator;
	
	@AfterEach
	public void resetLocale() {
		Context.setLocale(Locale.ENGLISH);
	}
	
	private static String imageBlock(String url) {
		return "{\"type\":\"image\",\"properties\":{\"url\":\"" + url + "\",\"alt\":{\"en\":\"A picture\"}}}";
	}
	
	@Test
	public void validateLessonContent_shouldSayThatThereIsNoJsonInTheUsersLanguage() {
		Context.setLocale(Locale.FRENCH);
		ValidationException exception = assertThrows(ValidationException.class, () -> validator.validateLessonContent(" "));
		assertEquals("La validation JSON a échoué : il n'y a pas de JSON", exception.getMessage());
	}
	
	@Test
	public void validateLessonContent_shouldAcceptValidContent() {
		assertDoesNotThrow(() -> validator.validateLessonContent("[" + HEADING + "]"));
	}
	
	@Test
	public void validateLessonContent_shouldRejectAHeadingWithoutALevel() {
		assertThrows(ValidationException.class, () -> validator
		        .validateLessonContent("[{\"type\":\"heading\",\"content\":{\"en\":\"Title\"},\"properties\":{}}]"));
	}
	
	@Test
	public void validateLessonContent_shouldRejectAnUnknownBlockType() {
		assertThrows(ValidationException.class,
		    () -> validator.validateLessonContent("[{\"type\":\"marquee\",\"content\":{\"en\":\"Hi\"}}]"));
	}
	
	@Test
	public void validateLessonContent_shouldAcceptOnlyWebAddressesAsImageUrls() {
		assertDoesNotThrow(() -> validator.validateLessonContent("[" + imageBlock("https://example.org/a.png") + "]"));
		assertDoesNotThrow(() -> validator.validateLessonContent("[" + imageBlock("HTTP://example.org/a.png") + "]"));
		assertThrows(ValidationException.class, () -> validator.validateLessonContent("[" + imageBlock("not a uri") + "]"));
		assertThrows(ValidationException.class,
		    () -> validator.validateLessonContent("[" + imageBlock("JaVaScRiPt:alert(1)") + "]"));
	}
	
	@Test
	public void validateExerciseContent_shouldAcceptAnImageOnlyWithAltTextAndAFile() {
		String statement = "{\"statement\":{\"en\":\"OpenMRS is open source.\"},\"image\":{\"uuid\":"
		        + "\"a1b2c3d4-0000-0000-0000-000000000001\"";
		
		assertDoesNotThrow(
		    () -> validator.validateExerciseContent(statement + ",\"alt\":{\"en\":\"A chart\"}}}", ExerciseType.TRUE_FALSE));
		assertThrows(ValidationException.class,
		    () -> validator.validateExerciseContent(statement + "}}", ExerciseType.TRUE_FALSE));
		assertThrows(ValidationException.class,
		    () -> validator.validateExerciseContent("{\"statement\":{\"en\":\"OpenMRS is open source.\"},\"image\":"
		            + "{\"url\":\"javascript:alert(1)\",\"alt\":{\"en\":\"A chart\"}}}",
		        ExerciseType.TRUE_FALSE));
		assertThrows(ValidationException.class,
		    () -> validator.validateExerciseContent(
		        "{\"statement\":{\"en\":\"OpenMRS is open source.\"},\"image\":{\"alt\":{\"en\":\"A chart\"}}}",
		        ExerciseType.TRUE_FALSE));
	}
	
	@Test
	public void validateLessonContent_shouldAcceptEmptyTableCells() {
		assertDoesNotThrow(() -> validator.validateLessonContent(
		    "[{\"type\":\"table\",\"properties\":{\"headers\":[{\"en\":\"Name\"},{}],\"rows\":[[{},{\"fr\":\"Oui\"}]]}}]"));
	}
	
	@Test
	public void validateLessonContent_shouldAcceptAudioFromAStoredFileOrAUrl() {
		assertDoesNotThrow(() -> validator.validateLessonContent(
		    "[{\"type\":\"audio\",\"properties\":{\"uuid\":\"" + MEDIA + "\",\"caption\":{\"en\":\"Interview\"}}},"
		            + "{\"type\":\"audio\",\"properties\":{\"url\":\"https://example.org/a.mp3\"}}]"));
		assertThrows(ValidationException.class, () -> validator
		        .validateLessonContent("[{\"type\":\"audio\",\"properties\":{\"caption\":{\"en\":\"No file\"}}}]"));
	}
	
	@Test
	public void validateLessonContent_shouldAcceptAFileBlockOnlyWithAStoredFile() {
		assertDoesNotThrow(() -> validator.validateLessonContent(
		    "[{\"type\":\"file\",\"properties\":{\"uuid\":\"" + MEDIA + "\",\"title\":{\"en\":\"Guide\"}}}]"));
		assertDoesNotThrow(
		    () -> validator.validateLessonContent("[{\"type\":\"file\",\"properties\":{\"uuid\":\"" + MEDIA + "\"}}]"));
		assertThrows(ValidationException.class, () -> validator
		        .validateLessonContent("[{\"type\":\"file\",\"properties\":{\"url\":\"https://example.org/a.pdf\"}}]"));
	}
	
	@Test
	public void validateLessonContent_shouldRejectMalformedJson() {
		assertThrows(ValidationException.class, () -> validator.validateLessonContent("[{"));
	}
	
	@Test
	public void validateLessonContent_shouldRejectContentThatIsOnlyWhitespace() {
		assertThrows(ValidationException.class, () -> validator.validateLessonContent(" "));
	}
	
	@Test
	public void validateExerciseContent_shouldUseTheSchemaForTheExerciseType() {
		String trueFalse = "{\"statement\":{\"en\":\"OpenMRS is open source.\"}}";
		assertDoesNotThrow(() -> validator.validateExerciseContent(trueFalse, ExerciseType.TRUE_FALSE));
		assertThrows(ValidationException.class,
		    () -> validator.validateExerciseContent(trueFalse, ExerciseType.MULTIPLE_CHOICE));
	}
	
	@Test
	public void validateExerciseContent_shouldRequireEnglishInLocalizedText() {
		assertThrows(ValidationException.class, () -> validator
		        .validateExerciseContent("{\"statement\":{\"fr\":\"OpenMRS est libre.\"}}", ExerciseType.TRUE_FALSE));
	}
	
	@Test
	public void validateExerciseContent_shouldRejectAnUnknownConceptDatatype() {
		assertDoesNotThrow(() -> validator.validateExerciseContent("{\"requirements\":{\"datatype\":\"Numeric\"}}",
		    ExerciseType.CONCEPT_CREATION));
		assertThrows(ValidationException.class, () -> validator
		        .validateExerciseContent("{\"requirements\":{\"datatype\":\"Number\"}}", ExerciseType.CONCEPT_CREATION));
	}
	
	@Test
	public void validateExerciseValidation_shouldUseTheSchemaForTheExerciseType() {
		assertDoesNotThrow(
		    () -> validator.validateExerciseValidation("{\"correctAnswers\":[\"b\"]}", ExerciseType.MULTIPLE_CHOICE));
		assertDoesNotThrow(() -> validator.validateExerciseValidation("{\"correctAnswer\":true}", ExerciseType.TRUE_FALSE));
		assertDoesNotThrow(
		    () -> validator.validateExerciseValidation("{\"correctOrder\":[\"2\",\"1\"]}", ExerciseType.ORDERING));
		
		assertThrows(ValidationException.class,
		    () -> validator.validateExerciseValidation("{\"correctOrder\":[\"2\",\"1\"]}", ExerciseType.TRUE_FALSE));
		assertThrows(ValidationException.class,
		    () -> validator.validateExerciseValidation("{\"correctAnswer\":\"True\"}", ExerciseType.TRUE_FALSE));
		assertThrows(ValidationException.class,
		    () -> validator.validateExerciseValidation("{\"correctAnswer\":true}", ExerciseType.MULTIPLE_CHOICE));
		assertThrows(ValidationException.class,
		    () -> validator.validateExerciseValidation("{}", ExerciseType.MULTIPLE_CHOICE));
	}
	
	@Test
	public void validateExerciseFeedback_shouldAcceptLocalizedMessagesForCorrectAndIncorrectAnswers() {
		assertDoesNotThrow(() -> validator
		        .validateExerciseFeedback("{\"correct\":{\"en\":\"Well done\"},\"incorrect\":{\"en\":\"Try again\"}}"));
		assertThrows(ValidationException.class, () -> validator.validateExerciseFeedback("{\"correct\":\"Well done\"}"));
	}
	
	@Test
	public void validateExerciseAttemptResponse_shouldValidateAgainstTheExerciseType() {
		assertDoesNotThrow(() -> validator.validateExerciseAttemptResponse("{\"answer\":true}", ExerciseType.TRUE_FALSE));
		assertThrows(ValidationException.class,
		    () -> validator.validateExerciseAttemptResponse("{\"answer\":\"yes\"}", ExerciseType.TRUE_FALSE));
	}
	
	@Test
	public void validateExerciseAttemptResponse_shouldLimitTheSizeOfEachAnswer() {
		assertDoesNotThrow(() -> validator.validateExerciseAttemptResponse(
		    "{\"1\":\"" + StringUtils.repeat("x", 1000) + "\"}", ExerciseType.FILL_IN_BLANK));
		assertThrows(ValidationException.class,
		    () -> validator.validateExerciseAttemptResponse("{\"1\":\"" + StringUtils.repeat("x", 1001) + "\"}",
		        ExerciseType.FILL_IN_BLANK));
		assertThrows(ValidationException.class, () -> validator
		        .validateExerciseAttemptResponse("{\"" + StringUtils.repeat("9", 5) + "\":\"a\"}", ExerciseType.MATCHING));
		
		StringBuilder order = new StringBuilder("{\"order\":[\"1\"");
		for (int id = 2; id <= 201; id++) {
			order.append(",\"").append(id).append('"');
		}
		String tooLong = order.append("]}").toString();
		assertThrows(ValidationException.class,
		    () -> validator.validateExerciseAttemptResponse(tooLong, ExerciseType.ORDERING));
	}
	
	@Test
	public void validateExerciseAttemptResponse_shouldAcceptConceptAndFormCreationWithoutAUuid() {
		assertDoesNotThrow(() -> validator.validateExerciseAttemptResponse("{}", ExerciseType.CONCEPT_CREATION));
		assertDoesNotThrow(() -> validator.validateExerciseAttemptResponse("{}", ExerciseType.FORM_CREATION));
		assertThrows(ValidationException.class,
		    () -> validator.validateExerciseAttemptResponse("{\"formUuid\":\"Vitals\"}", ExerciseType.FORM_CREATION));
	}
	
	@Test
	public void validateExerciseAttemptResponse_shouldSkipAnEmptyResponse() {
		assertDoesNotThrow(() -> validator.validateExerciseAttemptResponse(null, ExerciseType.TRUE_FALSE));
		assertDoesNotThrow(() -> validator.validateExerciseAttemptResponse(" ", ExerciseType.TRUE_FALSE));
	}
}
