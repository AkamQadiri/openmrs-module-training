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

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;

import org.apache.commons.lang3.StringUtils;
import org.openmrs.annotation.Handler;
import org.openmrs.api.ValidationException;
import org.openmrs.module.training.api.util.ExerciseQuestion;
import org.openmrs.module.training.api.util.LocalizedTextUtil;
import org.openmrs.module.training.api.util.TrainingJsonUtil;
import org.openmrs.module.training.model.Exercise;
import org.openmrs.module.training.model.ExerciseName;
import org.openmrs.module.training.model.ExerciseType;
import org.openmrs.validator.ValidateUtil;
import org.springframework.validation.Errors;
import org.springframework.validation.ValidationUtils;
import org.springframework.validation.Validator;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * Validates an {@link Exercise}: it needs a type, a name that is not voided, content and a correct
 * answer, its JSON must match the schemas for its type, the answer must refer to what the content
 * holds, and its names must fit their column.
 */
@Handler(supports = { Exercise.class }, order = 50)
public class ExerciseValidator implements Validator {
	
	/** A blank in a fill-in-blank text, such as {1}, as the students' page finds them. */
	private static final Pattern BLANK = Pattern.compile("\\{([1-9][0-9]*)\\}");
	
	@Override
	public boolean supports(Class<?> clazz) {
		return Exercise.class.isAssignableFrom(clazz);
	}
	
	@Override
	public void validate(Object target, Errors errors) {
		Exercise exercise = (Exercise) target;
		
		if (exercise == null) {
			errors.reject("training.error.general");
			return;
		}
		
		ValidationUtils.rejectIfEmpty(errors, "exerciseType", "training.exercise.type.required");
		ValidationUtils.rejectIfEmpty(errors, "allowRetry", "training.exercise.allowRetry.required");
		ValidationUtils.rejectIfEmptyOrWhitespace(errors, "content", "training.exercise.content.required");
		if (exercise.getExerciseType() != null && exercise.getExerciseType().isGradedByValidation()) {
			ValidationUtils.rejectIfEmptyOrWhitespace(errors, "validation", "training.exercise.validation.required");
		}
		
		if (exercise.getNames() == null || exercise.getNames().stream().allMatch(ExerciseName::getVoided)) {
			errors.rejectValue("names", "training.exercise.name.required");
		}
		
		if (StringUtils.isNotBlank(exercise.getContent()) && exercise.getExerciseType() != null) {
			try {
				TrainingJsonSchemaValidator.get().validateExerciseContent(exercise.getContent(), exercise.getExerciseType());
			}
			catch (ValidationException e) {
				errors.rejectValue("content", "training.exercise.content.invalid", new Object[] { e.getMessage() }, null);
			}
		}
		
		if (exercise.getExerciseType() != null && exercise.getExerciseType().isGradedByValidation()
		        && StringUtils.isNotBlank(exercise.getValidation())) {
			try {
				TrainingJsonSchemaValidator.get().validateExerciseValidation(exercise.getValidation(),
				    exercise.getExerciseType());
				if (exercise.getExerciseType() == ExerciseType.QUESTION_SET && !errors.hasFieldErrors("content")) {
					validateQuestionAnswers(exercise);
				}
			}
			catch (ValidationException e) {
				errors.rejectValue("validation", "training.exercise.validation.invalid", new Object[] { e.getMessage() },
				    null);
			}
		}
		
		if (!errors.hasFieldErrors("content") && !errors.hasFieldErrors("validation") && exercise.getExerciseType() != null
		        && exercise.getExerciseType().isGradedByValidation()) {
			if (exercise.getExerciseType() == ExerciseType.QUESTION_SET) {
				List<ExerciseQuestion> questions = ExerciseQuestion.of(exercise);
				requireUniqueIds(questions.stream().map(ExerciseQuestion::getId).collect(Collectors.toList()), errors);
				for (ExerciseQuestion question : questions) {
					validateAnswerFitsContent(question.getType(), question.getContent(), question.getValidation(), errors);
				}
			} else {
				validateAnswerFitsContent(exercise.getExerciseType(), TrainingJsonUtil.parseJsonNode(exercise.getContent()),
				    TrainingJsonUtil.parseJsonNode(exercise.getValidation()), errors);
			}
		}
		
		// Without a type, the content was not checked against a schema and may not be JSON.
		if (!errors.hasFieldErrors("content") && StringUtils.isNotBlank(exercise.getContent())
		        && exercise.getExerciseType() != null) {
			validateEnglishTexts(exercise, errors);
		}
		
		if (exercise.getEstimatedMinutes() != null && exercise.getEstimatedMinutes() < 0) {
			errors.rejectValue("estimatedMinutes", "training.exercise.estimatedMinutes.invalid");
		}
		
		try {
			TrainingJsonSchemaValidator.get().validateExerciseFeedback(exercise.getFeedback());
		}
		catch (ValidationException e) {
			errors.rejectValue("feedback", "training.exercise.feedback.invalid", new Object[] { e.getMessage() }, null);
		}
		
		LocalizedTextLengths.validate(errors, "names", exercise.getNames(), ExerciseName.class, "name",
		    ExerciseName::getName, ExerciseName::getLocale);
		ValidateUtil.validateFieldLengths(errors, exercise.getClass(), "retireReason");
	}
	
	/**
	 * The schema for an exercise with several questions leaves the answers to each question to the
	 * schema of its type.
	 */
	private static void validateQuestionAnswers(Exercise exercise) throws ValidationException {
		for (ExerciseQuestion question : ExerciseQuestion.of(exercise)) {
			TrainingJsonSchemaValidator.get().validateExerciseValidation(question.getValidation().toString(),
			    question.getType());
		}
	}
	
	/**
	 * Checks that the answer refers to what the content holds, which the schemas cannot check, so that
	 * students can get the exercise right. Expects content and validation that match their schemas.
	 */
	private static void validateAnswerFitsContent(ExerciseType type, JsonNode content, JsonNode validation, Errors errors) {
		switch (type) {
			case MULTIPLE_CHOICE: {
				List<String> options = ids(content.path("options"));
				requireUniqueIds(options, errors);
				List<String> correctAnswers = new ArrayList<>();
				validation.path("correctAnswers").forEach(id -> correctAnswers.add(id.asText()));
				if (!options.containsAll(correctAnswers)) {
					errors.rejectValue("validation", "training.exercise.validation.notAnOption");
				}
				if (correctAnswers.size() > 1 && !content.path("multipleAnswers").asBoolean()) {
					errors.rejectValue("validation", "training.exercise.validation.severalAnswers");
				}
				break;
			}
			case MATCHING: {
				List<String> leftItems = ids(content.path("leftItems"));
				List<String> rightItems = ids(content.path("rightItems"));
				requireUniqueIds(leftItems, errors);
				requireUniqueIds(rightItems, errors);
				JsonNode matches = validation.path("correctMatches");
				Set<String> matchedItems = new HashSet<>();
				matches.fieldNames().forEachRemaining(matchedItems::add);
				boolean matchesAreOptions = StreamSupport.stream(matches.spliterator(), false)
				        .allMatch(match -> rightItems.contains(match.asText()));
				if (!matchedItems.equals(new HashSet<>(leftItems)) || !matchesAreOptions) {
					errors.rejectValue("validation", "training.exercise.validation.matchesItems");
				}
				break;
			}
			case ORDERING: {
				List<String> items = ids(content.path("items"));
				requireUniqueIds(items, errors);
				List<String> correctOrder = new ArrayList<>();
				validation.path("correctOrder").forEach(id -> correctOrder.add(id.asText()));
				if (correctOrder.size() != items.size() || !new HashSet<>(correctOrder).equals(new HashSet<>(items))) {
					errors.rejectValue("validation", "training.exercise.validation.orderItems");
				}
				break;
			}
			case FILL_IN_BLANK:
				validateBlanks(content, validation, errors);
				break;
			default:
				break;
		}
	}
	
	/**
	 * The grader finds a form's pages, sections and questions, and a concept's set members and answers,
	 * by their texts in the student's language or else in English. Without English text, a student in a
	 * language the exercise lacks would see a requirement that is never checked, or one never met.
	 */
	private static void validateEnglishTexts(Exercise exercise, Errors errors) {
		JsonNode requirements = TrainingJsonUtil.parseJsonNode(exercise.getContent()).path("requirements");
		if (exercise.getExerciseType() == ExerciseType.FORM_CREATION) {
			List<JsonNode> texts = new ArrayList<>();
			for (JsonNode page : requirements.path("pages")) {
				texts.add(page.path("label"));
				for (JsonNode section : page.path("sections")) {
					texts.add(section.path("label"));
					for (JsonNode question : section.path("questions")) {
						texts.add(question.path("id"));
						texts.add(question.path("label"));
					}
				}
			}
			if (!allHaveEnglish(texts)) {
				errors.rejectValue("content", "training.exercise.content.formTextsNeedEnglish");
			}
		} else if (exercise.getExerciseType() == ExerciseType.CONCEPT_CREATION) {
			List<JsonNode> texts = new ArrayList<>();
			requirements.path("setMembers").forEach(member -> texts.add(member.path("conceptName")));
			requirements.path("codedProperties").forEach(answer -> texts.add(answer.path("conceptName")));
			if (!allHaveEnglish(texts)) {
				errors.rejectValue("content", "training.exercise.content.conceptNamesNeedEnglish");
			}
		}
	}
	
	private static boolean allHaveEnglish(List<JsonNode> texts) {
		return texts.stream().allMatch(text -> !LocalizedTextUtil.strip(text.path("en").asText()).isEmpty());
	}
	
	/**
	 * Every translation of the text needs the English text's blanks, and every blank its own correct
	 * answer that is one of the options in English, which is how students' answers are compared. The
	 * students' page lets them put each option in one blank only.
	 */
	private static void validateBlanks(JsonNode content, JsonNode validation, Errors errors) {
		Set<String> blanks = blanks(content.path("text").path("en").asText());
		Iterator<Map.Entry<String, JsonNode>> translations = content.path("text").fields();
		while (translations.hasNext()) {
			if (!blanks(translations.next().getValue().asText()).equals(blanks)) {
				errors.rejectValue("content", "training.exercise.content.blanksInTranslations");
				break;
			}
		}
		Set<String> answeredBlanks = new HashSet<>();
		validation.path("correctAnswers").fieldNames().forEachRemaining(answeredBlanks::add);
		Set<String> options = new HashSet<>();
		content.path("options").forEach(option -> options.add(LocalizedTextUtil.toAnswerKey(option.path("en").asText())));
		// Students answer with an option's English text, so two options with the same text are the same answer.
		if (options.size() < content.path("options").size()) {
			errors.rejectValue("content", "training.exercise.content.optionsRepeated");
		}
		List<String> answers = new ArrayList<>();
		validation.path("correctAnswers").forEach(answer -> answers.add(LocalizedTextUtil.toAnswerKey(answer.asText())));
		boolean answersAreDistinctOptions = options.containsAll(answers) && new HashSet<>(answers).size() == answers.size();
		if (!answeredBlanks.equals(blanks) || !answersAreDistinctOptions) {
			errors.rejectValue("validation", "training.exercise.validation.blanksAnswered");
		}
	}
	
	private static Set<String> blanks(String text) {
		Set<String> blanks = new HashSet<>();
		Matcher matcher = BLANK.matcher(text);
		while (matcher.find()) {
			blanks.add(matcher.group(1));
		}
		return blanks;
	}
	
	private static List<String> ids(JsonNode items) {
		List<String> ids = new ArrayList<>();
		items.forEach(item -> ids.add(item.path("id").asText()));
		return ids;
	}
	
	private static void requireUniqueIds(List<String> ids, Errors errors) {
		if (new HashSet<>(ids).size() != ids.size() && !errors.hasFieldErrors("content")) {
			errors.rejectValue("content", "training.exercise.content.duplicateIds");
		}
	}
}
