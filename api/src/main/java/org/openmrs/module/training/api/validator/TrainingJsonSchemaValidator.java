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

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import org.apache.commons.lang3.StringUtils;
import org.openmrs.api.APIException;
import org.openmrs.api.ValidationException;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.api.util.TrainingJsonUtil;
import org.openmrs.module.training.model.ExerciseType;
import org.springframework.stereotype.Component;

import com.fasterxml.jackson.databind.JsonNode;

import dev.harrel.jsonschema.FormatEvaluatorFactory;
import dev.harrel.jsonschema.Validator;
import dev.harrel.jsonschema.ValidatorFactory;
import dev.harrel.jsonschema.providers.JacksonNode;

/**
 * Checks the JSON that lessons, exercises and attempts store, and the course.json of course
 * archives, against the schemas in {@code org/openmrs/module/training/schemas} on the classpath.
 */
@Component
public class TrainingJsonSchemaValidator {
	
	/**
	 * Gets the validator bean by name. The entity validators look it up when they run instead of having
	 * it autowired, because a scan by type at startup builds every service proxy again.
	 */
	public static TrainingJsonSchemaValidator get() {
		return Context.getRegisteredComponent("trainingJsonSchemaValidator", TrainingJsonSchemaValidator.class);
	}
	
	private static final String SCHEMA_FOLDER = "/org/openmrs/module/training/schemas/";
	
	/** Texts in several languages, which the other schemas refer to. */
	private static final String LOCALIZED_TEXT_SCHEMA = SCHEMA_FOLDER + "localized-text.schema.json";
	
	/** An image shown with an exercise's question, which every content schema refers to. */
	private static final String EXERCISE_IMAGE_SCHEMA = SCHEMA_FOLDER + "exercise-image.schema.json";
	
	private static final String LESSON_CONTENT_SCHEMA = SCHEMA_FOLDER + "lesson-content.schema.json";
	
	private static final String EXERCISE_FEEDBACK_SCHEMA = SCHEMA_FOLDER + "exercise-feedback.schema.json";
	
	private static final String COURSE_ARCHIVE_SCHEMA = SCHEMA_FOLDER + "course-archive.schema.json";
	
	// The schemas declare their draft with "$schema". Format checks are on so that "format": "uri" is enforced.
	private final Validator validator = new ValidatorFactory().withJsonNodeFactory(new JacksonNode.Factory())
	        .withEvaluatorFactory(new FormatEvaluatorFactory()).createValidator();
	
	/**
	 * The uri of each schema in the validator, by path. Every schema is registered up front, so that
	 * requests only read the validator and the map, which several threads can do at once.
	 */
	private final Map<String, URI> schemaUris;
	
	public TrainingJsonSchemaValidator() {
		List<String> paths = new ArrayList<>(Arrays.asList(LOCALIZED_TEXT_SCHEMA, EXERCISE_IMAGE_SCHEMA,
		    LESSON_CONTENT_SCHEMA, EXERCISE_FEEDBACK_SCHEMA, COURSE_ARCHIVE_SCHEMA));
		for (ExerciseType exerciseType : ExerciseType.values()) {
			paths.add(exerciseSchemaPath("content", exerciseType));
			paths.add(exerciseSchemaPath("attempt-response", exerciseType));
			if (exerciseType.isGradedByValidation()) {
				paths.add(exerciseSchemaPath("validation", exerciseType));
			}
		}
		Map<String, URI> uris = new HashMap<>();
		for (String path : paths) {
			uris.put(path, validator.registerSchema(loadSchema(path)));
		}
		schemaUris = Collections.unmodifiableMap(uris);
	}
	
	/**
	 * @throws ValidationException if the text is not a JSON object of texts by language with English
	 */
	public void validateLocalizedText(String text) throws ValidationException {
		validateJson(text, LOCALIZED_TEXT_SCHEMA);
	}
	
	/**
	 * @throws ValidationException if the content is not JSON or does not match the lesson content
	 *             schema
	 */
	public void validateLessonContent(String content) throws ValidationException {
		validateJson(content, LESSON_CONTENT_SCHEMA);
	}
	
	/**
	 * @throws ValidationException if the content is not JSON or does not match the content schema of
	 *             the exercise type
	 */
	public void validateExerciseContent(String content, ExerciseType exerciseType) throws ValidationException {
		validateJson(content, exerciseSchemaPath("content", exerciseType));
	}
	
	/**
	 * @param exerciseType a type that is graded by validation
	 * @throws ValidationException if the correct answer is not JSON or does not match the validation
	 *             schema of the exercise type
	 */
	public void validateExerciseValidation(String validation, ExerciseType exerciseType) throws ValidationException {
		validateJson(validation, exerciseSchemaPath("validation", exerciseType));
	}
	
	/**
	 * Accepts blank feedback, which means the exercise has none.
	 * 
	 * @throws ValidationException if the feedback is not JSON or does not match the exercise feedback
	 *             schema
	 */
	public void validateExerciseFeedback(String feedback) throws ValidationException {
		if (StringUtils.isNotBlank(feedback)) {
			validateJson(feedback, EXERCISE_FEEDBACK_SCHEMA);
		}
	}
	
	/**
	 * Accepts a blank response, which an attempt in progress has.
	 * 
	 * @throws ValidationException if the response is not JSON or does not match the response schema of
	 *             the exercise type
	 */
	public void validateExerciseAttemptResponse(String response, ExerciseType exerciseType) throws ValidationException {
		if (StringUtils.isNotBlank(response)) {
			validateJson(response, exerciseSchemaPath("attempt-response", exerciseType));
		}
	}
	
	/**
	 * @throws ValidationException if the course.json of a course archive does not match the course
	 *             archive schema
	 */
	public void validateCourseArchive(JsonNode archive) throws ValidationException {
		validateNode(archive, COURSE_ARCHIVE_SCHEMA);
	}
	
	private void validateJson(String jsonString, String schemaPath) throws ValidationException {
		JsonNode jsonNode;
		try {
			jsonNode = TrainingJsonUtil.parseJsonNode(jsonString);
		}
		catch (APIException e) {
			throw new ValidationException(e.getMessage(), e);
		}
		if (jsonNode == null) {
			throw new ValidationException(
			        Context.getMessageSourceService().getMessage("training.json.empty", null, Context.getLocale()));
		}
		validateNode(jsonNode, schemaPath);
	}
	
	private void validateNode(JsonNode jsonNode, String schemaPath) throws ValidationException {
		Validator.Result result = validator.validate(schemaUris.get(schemaPath), jsonNode);
		if (!result.isValid()) {
			String errorDetails = result.getErrors().stream()
			        .map(error -> (error.getInstanceLocation().isEmpty() ? "/" : error.getInstanceLocation()) + ": "
			                + error.getError())
			        .distinct().collect(Collectors.joining("; "));
			throw new ValidationException(Context.getMessageSourceService().getMessage("training.json.validationFailed",
			    new Object[] { errorDetails }, Context.getLocale()));
		}
	}
	
	private static JsonNode loadSchema(String schemaPath) {
		try (InputStream schemaStream = TrainingJsonSchemaValidator.class.getResourceAsStream(schemaPath)) {
			if (schemaStream == null) {
				throw new APIException("training.json.schema.notFound", new Object[] { schemaPath });
			}
			return TrainingJsonUtil.parseJsonNode(schemaStream);
		}
		catch (IOException e) {
			throw new APIException("training.json.schema.loadFailed", new Object[] { schemaPath, e.getMessage() }, e);
		}
	}
	
	/**
	 * @param kind what the schema describes, such as {@code content}
	 * @return the path of the schema named after the exercise type, such as
	 *         {@code exercise-content-fill-in-blank.schema.json} for {@code FILL_IN_BLANK}
	 */
	private static String exerciseSchemaPath(String kind, ExerciseType exerciseType) {
		return SCHEMA_FOLDER + "exercise-" + kind + "-" + exerciseType.name().toLowerCase(Locale.ROOT).replace('_', '-')
		        + ".schema.json";
	}
}
