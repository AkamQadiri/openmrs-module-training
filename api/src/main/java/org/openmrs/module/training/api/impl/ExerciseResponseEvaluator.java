/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.training.api.impl;

import static org.openmrs.module.training.api.util.TrainingJsonUtil.getLocalizedText;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import org.apache.commons.lang3.StringUtils;
import org.openmrs.Concept;
import org.openmrs.ConceptName;
import org.openmrs.ConceptAnswer;
import org.openmrs.ConceptNumeric;
import org.openmrs.Form;
import org.openmrs.FormResource;
import org.openmrs.User;
import org.openmrs.api.APIException;
import org.openmrs.api.ConceptNameType;
import org.openmrs.api.context.Context;
import org.openmrs.api.db.ClobDatatypeStorage;
import org.openmrs.module.training.api.TrainingRuleException;
import org.openmrs.module.training.api.dao.TrainingExerciseDao;
import org.openmrs.module.training.api.util.ExerciseQuestion;
import org.openmrs.module.training.api.util.LocalizedTextUtil;
import org.openmrs.module.training.api.util.TrainingJsonUtil;
import org.openmrs.module.training.model.EvaluationResult;
import org.openmrs.module.training.model.Exercise;
import org.openmrs.module.training.model.ExerciseType;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Grades a student's response to an exercise. Quiz responses are compared with the exercise's
 * validation; for practical tasks, what the student created is compared with the requirements in
 * the exercise's content.
 */
final class ExerciseResponseEvaluator {
	
	/** Values of a question's {@code min} and {@code max} options that count as not set. */
	private static final String MIN_DEFAULT = "0";
	
	private static final String MAX_DEFAULT = "*";
	
	private static final Pattern DECIMAL = Pattern.compile("-?\\d+(\\.\\d+)?");
	
	private ExerciseResponseEvaluator() {
	}
	
	/**
	 * Everything the student got wrong in a practical task is reported as a message in the result's
	 * errors. The exercise and the response must match the schemas of the exercise's type, which their
	 * validators check before they are saved. A practical task is graded against the concept, form or
	 * patient whose uuid the response gives or, without one, against the one the student created with
	 * the name the task requires. The response is then given the uuid of the one that was found, so
	 * that the saved attempt records what was graded.
	 * 
	 * @param response the student's answer
	 * @param student who answered, whose concept, form or patient a practical task is graded against
	 * @param since when the student began the course, before which a patient they registered does not
	 *            count
	 * @param locale the language in which to read the names a practical task requires
	 * @param dao finds what the student created
	 * @throws TrainingRuleException if a practical task finds nothing to grade
	 */
	static EvaluationResult evaluateResponse(Exercise exercise, ObjectNode response, User student, Date since, Locale locale,
	        TrainingExerciseDao dao) {
		EvaluationResult result = new EvaluationResult();
		JsonNode content = TrainingJsonUtil.parseJsonNode(exercise.getContent());
		switch (exercise.getExerciseType()) {
			case QUESTION_SET:
				for (ExerciseQuestion question : ExerciseQuestion.of(exercise)) {
					result.addQuestion(question.getId(), evaluateQuestion(question.getType(),
					    response.path("answers").path(question.getId()), question.getValidation()));
				}
				return result;
			case CONCEPT_CREATION:
				evaluateConceptCreation(result, response, content, student, locale, dao);
				return result;
			case FORM_CREATION:
				evaluateFormCreation(result, response, content, student, locale, dao);
				return result;
			case CLINIC_TASK:
				ClinicTaskEvaluator.evaluate(result, response, content, student, since, locale, dao);
				return result;
			default:
				return evaluateQuestion(exercise.getExerciseType(), response,
				    TrainingJsonUtil.parseJsonNode(exercise.getValidation()));
		}
	}
	
	/**
	 * @param response the answer, or a missing node for a question left out, which is answered wrongly
	 */
	private static EvaluationResult evaluateQuestion(ExerciseType type, JsonNode response, JsonNode validation) {
		EvaluationResult result = new EvaluationResult();
		if (response.isMissingNode()) {
			result.setCorrect(false);
			return result;
		}
		switch (type) {
			case MULTIPLE_CHOICE:
				evaluateMultipleChoice(result, response, validation);
				break;
			case TRUE_FALSE:
				evaluateTrueFalse(result, response, validation);
				break;
			case FILL_IN_BLANK:
				evaluateFillInBlank(result, response, validation);
				break;
			case MATCHING:
				evaluateMatching(result, response, validation);
				break;
			case ORDERING:
				evaluateOrdering(result, response, validation);
				break;
			default:
				throw new APIException("training.exercise.type.unknown", new Object[] { type });
		}
		return result;
	}
	
	/**
	 * Gives the exercise's correct answer in the shape of a response, such as
	 * {@code {"selectedOptions": ["b"]}} for multiple choice or {@code {"order": ["2", "1"]}} for
	 * ordering. A fill-in-blank answer is the English text of the option, as the validation gives it;
	 * the client shows the option in the user's language.
	 * 
	 * @return the answer as JSON, or null for a practical task, whose requirements the student already
	 *         sees
	 */
	static String getCorrectAnswer(Exercise exercise) {
		if (!exercise.getExerciseType().isGradedByValidation()) {
			return null;
		}
		if (exercise.getExerciseType() == ExerciseType.QUESTION_SET) {
			ObjectNode answer = JsonNodeFactory.instance.objectNode();
			ObjectNode answers = answer.putObject("answers");
			for (ExerciseQuestion question : ExerciseQuestion.of(exercise)) {
				answers.set(question.getId(), getCorrectAnswer(question.getType(), question.getValidation()));
			}
			return answer.toString();
		}
		return getCorrectAnswer(exercise.getExerciseType(), TrainingJsonUtil.parseJsonNode(exercise.getValidation()))
		        .toString();
	}
	
	private static ObjectNode getCorrectAnswer(ExerciseType type, JsonNode validation) {
		ObjectNode answer = JsonNodeFactory.instance.objectNode();
		switch (type) {
			case MULTIPLE_CHOICE:
				answer.set("selectedOptions", validation.get("correctAnswers"));
				break;
			case TRUE_FALSE:
				answer.set("answer", validation.get("correctAnswer"));
				break;
			case FILL_IN_BLANK:
				answer.setAll((ObjectNode) validation.get("correctAnswers"));
				break;
			case MATCHING:
				answer.setAll((ObjectNode) validation.get("correctMatches"));
				break;
			case ORDERING:
				answer.set("order", validation.get("correctOrder"));
				break;
			default:
				throw new APIException("training.exercise.type.unknown", new Object[] { type });
		}
		return answer;
	}
	
	private static void evaluateMultipleChoice(EvaluationResult result, JsonNode response, JsonNode validation) {
		result.setCorrect(texts(response.path("selectedOptions")).equals(texts(validation.path("correctAnswers"))));
	}
	
	private static Set<String> texts(JsonNode array) {
		Set<String> texts = new HashSet<>();
		array.forEach(text -> texts.add(text.asText()));
		return texts;
	}
	
	private static void evaluateTrueFalse(EvaluationResult result, JsonNode response, JsonNode validation) {
		boolean answer = response.path("answer").asBoolean();
		boolean correctAnswer = validation.path("correctAnswer").asBoolean();
		result.setCorrect(answer == correctAnswer);
	}
	
	/**
	 * The response gives each blank the English text of the chosen option, whatever language the
	 * student saw the options in, so that the grade does not depend on a translation.
	 */
	private static void evaluateFillInBlank(EvaluationResult result, JsonNode response, JsonNode validation) {
		JsonNode correctAnswers = validation.path("correctAnswers");
		int wrong = 0;
		Iterator<Map.Entry<String, JsonNode>> blankEntries = correctAnswers.fields();
		while (blankEntries.hasNext()) {
			Map.Entry<String, JsonNode> entry = blankEntries.next();
			String correctAnswer = LocalizedTextUtil.toAnswerKey(entry.getValue().asText());
			String answer = LocalizedTextUtil.toAnswerKey(response.path(entry.getKey()).asText(""));
			if (!answer.equals(correctAnswer)) {
				wrong++;
			}
		}
		addWrongCount(result, "training.fillInBlank.error.wrongCount", wrong, correctAnswers.size());
	}
	
	/**
	 * Says how many answers are wrong, but not which, so that a retry still asks the student to think.
	 */
	private static void addWrongCount(EvaluationResult result, String messageKey, int wrong, int total) {
		if (wrong > 0) {
			result.addError(messageKey, wrong, total);
		}
	}
	
	private static void evaluateMatching(EvaluationResult result, JsonNode response, JsonNode validation) {
		JsonNode correctMatches = validation.path("correctMatches");
		int wrong = 0;
		Iterator<Map.Entry<String, JsonNode>> matches = correctMatches.fields();
		while (matches.hasNext()) {
			Map.Entry<String, JsonNode> match = matches.next();
			if (!response.path(match.getKey()).asText("").equals(match.getValue().asText())) {
				wrong++;
			}
		}
		addWrongCount(result, "training.matching.error.wrongCount", wrong, correctMatches.size());
	}
	
	private static void evaluateOrdering(EvaluationResult result, JsonNode response, JsonNode validation) {
		JsonNode userOrder = response.path("order");
		JsonNode correctOrder = validation.path("correctOrder");
		int wrong = 0;
		for (int i = 0; i < correctOrder.size(); i++) {
			if (!userOrder.path(i).asText("").equals(correctOrder.get(i).asText())) {
				wrong++;
			}
		}
		if (userOrder.size() != correctOrder.size()) {
			result.setCorrect(false);
		}
		addWrongCount(result, "training.ordering.error.wrongCount", wrong, correctOrder.size());
	}
	
	private static void evaluateConceptCreation(EvaluationResult result, JsonNode response, JsonNode content, User student,
	        Locale locale, TrainingExerciseDao dao) {
		JsonNode requirements = withoutEmptyValues(content.path("requirements"));
		List<String> userLocales = TrainingJsonUtil.localeKeys(locale);
		Concept concept = findConcept(response, requirements, student, userLocales, dao);
		
		validateConceptBasicProperties(result, concept, requirements);
		validateConceptNames(result, concept, requirements, userLocales);
		validateConceptDescription(result, concept, requirements, userLocales);
		validateConceptSetMembers(result, concept, requirements, userLocales);
		validateConceptNumericProperties(result, concept, requirements);
		validateConceptCodedProperties(result, concept, requirements, userLocales);
		validateConceptMappings(result, concept, requirements);
	}
	
	/**
	 * Finding nothing to grade is not a wrong answer, so the student can check again once they have
	 * created it.
	 * 
	 * @return the concept to grade
	 * @throws TrainingRuleException if the response names no concept of the student's, or the
	 *             requirements name none and the response gives no UUID
	 */
	private static Concept findConcept(JsonNode response, JsonNode requirements, User student, List<String> userLocales,
	        TrainingExerciseDao dao) {
		if (response.hasNonNull("conceptUuid")) {
			Concept concept = Context.getConceptService().getConceptByUuid(response.get("conceptUuid").asText());
			if (concept == null) {
				throw new TrainingRuleException("training.concept.error.notFound");
			}
			if (!student.getUserId().equals(concept.getCreator().getUserId())) {
				throw new TrainingRuleException("training.concept.error.notCreatedByUser");
			}
			return concept;
		}
		
		String primaryName = getLocalizedText(requirements.path("name").path("primary"), userLocales);
		if (primaryName.isEmpty()) {
			throw new TrainingRuleException("training.concept.error.uuidRequired");
		}
		String name = withUsername(primaryName, student);
		List<Concept> concepts = dao.getConceptsByCreatorAndFullySpecifiedName(student, name);
		if (concepts.size() != 1) {
			throw new TrainingRuleException(concepts.isEmpty() ? "training.concept.error.notFoundByName"
			        : "training.concept.error.severalFoundByName", name);
		}
		((ObjectNode) response).put("conceptUuid", concepts.get(0).getUuid());
		return concepts.get(0);
	}
	
	/**
	 * Students add their username to the names of what they create, so that several students can do the
	 * same task on one server. A user without a username, such as the admin account, signs in with the
	 * system ID, so that one stands in.
	 */
	private static String withUsername(String name, User user) {
		return nfc(name + " - " + StringUtils.defaultIfBlank(user.getUsername(), user.getSystemId()));
	}
	
	/**
	 * Compares what a student typed with what a requirement says, ignoring case, extra spaces and
	 * whether accented letters are typed as one character or as a letter and a combining mark, which
	 * don't make an answer wrong.
	 */
	static boolean sameText(String required, String actual) {
		return StringUtils.normalizeSpace(nfc(StringUtils.defaultString(required)))
		        .equalsIgnoreCase(StringUtils.normalizeSpace(nfc(StringUtils.defaultString(actual))));
	}
	
	/**
	 * Checks that each required concept is among the student's, each of the student's concepts meeting
	 * one requirement at most, whatever names it has. A requirement names a concept in one or more
	 * languages, and a concept meets it by having one of those names in the same language: CIEL names A
	 * positive "A Positivo" in Spanish, while a French name of one concept may be the English name of
	 * another. Only the name the dictionary shows for a concept in a language, its preferred name,
	 * counts: the dictionary gives it to one concept only, while any concept may have the same fully
	 * specified name or synonym.
	 */
	private static void validateConceptsNamed(EvaluationResult result, JsonNode requiredConcepts,
	        Collection<Concept> concepts, List<String> userLocales, String missingNameError, String notFoundError) {
		Map<Set<String>, String> requiredNames = new LinkedHashMap<>();
		for (JsonNode required : requiredConcepts) {
			JsonNode conceptName = required.path("conceptName");
			String shownName = getLocalizedText(conceptName, userLocales);
			if (shownName.isEmpty()) {
				result.addError(missingNameError);
				continue;
			}
			Set<String> names = new HashSet<>();
			conceptName.fields().forEachRemaining(name -> {
				if (StringUtils.isNotBlank(name.getValue().asText())) {
					names.add(nameKey(name.getKey(), name.getValue().asText()));
				}
			});
			requiredNames.put(names, shownName);
		}
		
		// A concept listed twice, as an answer with two drugs is, still meets one requirement only.
		List<Set<String>> conceptNames = new ArrayList<>();
		for (Concept concept : new LinkedHashSet<>(concepts)) {
			// The dictionary keeps a preferred name to one concept among those not retired.
			if (concept.getRetired()) {
				continue;
			}
			Set<String> names = new HashSet<>();
			for (ConceptName name : concept.getNames()) {
				if (Boolean.TRUE.equals(name.getLocalePreferred())) {
					names.add(nameKey(name.getLocale().toLanguageTag(), name.getName()));
				}
			}
			conceptNames.add(names);
		}
		
		List<Set<String>> required = new ArrayList<>(requiredNames.keySet());
		int[] requirementOfConcept = new int[conceptNames.size()];
		Arrays.fill(requirementOfConcept, -1);
		for (int requirement = 0; requirement < required.size(); requirement++) {
			if (!assignConcept(requirement, required, conceptNames, requirementOfConcept,
			    new boolean[conceptNames.size()])) {
				result.addError(notFoundError, requiredNames.get(required.get(requirement)));
			}
		}
	}
	
	/**
	 * Finds a concept for the requirement, moving a requirement already met to another concept of its
	 * when that frees one, so that the order of the concepts never decides whether a student passes.
	 * 
	 * @return whether the requirement is now met
	 */
	private static boolean assignConcept(int requirement, List<Set<String>> required, List<Set<String>> conceptNames,
	        int[] requirementOfConcept, boolean[] tried) {
		for (int concept = 0; concept < conceptNames.size(); concept++) {
			if (!tried[concept] && !Collections.disjoint(required.get(requirement), conceptNames.get(concept))) {
				tried[concept] = true;
				if (requirementOfConcept[concept] < 0 || assignConcept(requirementOfConcept[concept], required, conceptNames,
				    requirementOfConcept, tried)) {
					requirementOfConcept[concept] = requirement;
					return true;
				}
			}
		}
		return false;
	}
	
	/**
	 * @return the name with its language, and with case and spacing evened out
	 */
	private static String nameKey(String languageTag, String name) {
		return languageTag.split("[-_]")[0].toLowerCase(Locale.ROOT) + ':'
		        + StringUtils.normalizeSpace(nfc(name)).toLowerCase(Locale.ROOT);
	}
	
	/**
	 * @return the text in Unicode normalization form C, in which an accented letter is one character
	 *         where Unicode has one for it, as keyboards mostly type it
	 */
	private static String nfc(String text) {
		return Normalizer.normalize(text, Normalizer.Form.NFC);
	}
	
	private static void validateConceptBasicProperties(EvaluationResult result, Concept concept, JsonNode requirements) {
		if (requirements.has("class")) {
			String required = requirements.get("class").asText();
			String actual = concept.getConceptClass().getName();
			if (!required.equals(actual)) {
				result.addError("training.concept.error.classMismatch", actual, required);
			}
		}
		
		if (requirements.has("datatype")) {
			String required = requirements.get("datatype").asText();
			String actual = concept.getDatatype().getName();
			if (!required.equals(actual)) {
				result.addError("training.concept.error.datatypeMismatch", actual, required);
			}
		}
		
		if (requirements.has("isSet")) {
			boolean required = requirements.get("isSet").asBoolean();
			boolean actual = Boolean.TRUE.equals(concept.getSet());
			if (required != actual) {
				result.addError("training.concept.error.isSetMismatch", toChoice(actual), toChoice(required));
			}
		} else if (concept.getSet() != null && concept.getSet()) {
			result.addError("training.concept.error.isSetShouldBeEmpty");
		}
		
		if (requirements.has("version")) {
			String required = requirements.get("version").asText();
			String actual = concept.getVersion();
			if (StringUtils.isEmpty(actual)) {
				result.addError("training.concept.error.versionMissing", required);
			} else if (!sameText(required, actual)) {
				result.addError("training.concept.error.versionMismatch", actual, required);
			}
		} else if (concept.getVersion() != null && !concept.getVersion().isEmpty()) {
			result.addError("training.concept.error.versionShouldBeEmpty", concept.getVersion());
		}
	}
	
	private static void validateConceptNames(EvaluationResult result, Concept concept, JsonNode requirements,
	        List<String> userLocales) {
		if (!requirements.has("name")) {
			long nonMandatoryNames = concept.getNames().stream().filter(cn -> !cn.getVoided()).filter(
			    cn -> cn.getConceptNameType() == null || !cn.getConceptNameType().equals(ConceptNameType.FULLY_SPECIFIED))
			        .count();
			
			if (nonMandatoryNames > 0) {
				result.addError("training.concept.error.unexpectedNamesFound");
			}
			return;
		}
		
		JsonNode nameNode = requirements.get("name");
		
		if (nameNode.has("primary")) {
			JsonNode primaryNode = nameNode.get("primary");
			String primaryName = getLocalizedText(primaryNode, userLocales);
			
			if (!primaryName.isEmpty()) {
				String primaryNameWithUsername = withUsername(primaryName, concept.getCreator());
				boolean found = concept.getNames().stream()
				        .anyMatch(cn -> sameText(primaryNameWithUsername, cn.getName()) && cn.getConceptNameType() != null
				                && cn.getConceptNameType().equals(ConceptNameType.FULLY_SPECIFIED));
				
				if (!found) {
					result.addError("training.concept.error.primaryNameNotFound", primaryNameWithUsername);
				}
			}
		}
		
		if (nameNode.has("synonyms")) {
			validateConceptNameList(result, concept, nameNode.get("synonyms"), "training.concept.error.synonymNotFound",
			    userLocales);
		} else {
			long synonymCount = concept.getNames().stream().filter(cn -> !cn.getVoided()).filter(
			    cn -> cn.getConceptNameType() == null || (!cn.getConceptNameType().equals(ConceptNameType.FULLY_SPECIFIED)
			            && !cn.getConceptNameType().equals(ConceptNameType.SHORT)
			            && !cn.getConceptNameType().equals(ConceptNameType.INDEX_TERM)))
			        .count();
			
			if (synonymCount > 0) {
				result.addError("training.concept.error.unexpectedSynonymsFound");
			}
		}
		
		if (nameNode.has("searchTerms")) {
			validateConceptNameList(result, concept, nameNode.get("searchTerms"),
			    "training.concept.error.searchTermNotFound", userLocales);
		} else {
			long searchTermCount = concept.getNames().stream().filter(cn -> !cn.getVoided())
			        .filter(
			            cn -> cn.getConceptNameType() != null && cn.getConceptNameType().equals(ConceptNameType.INDEX_TERM))
			        .count();
			
			if (searchTermCount > 0) {
				result.addError("training.concept.error.unexpectedSearchTermsFound");
			}
		}
		
		if (nameNode.has("shortName")) {
			JsonNode shortNameNode = nameNode.get("shortName");
			String shortName = getLocalizedText(shortNameNode, userLocales);
			
			if (!shortName.isEmpty()) {
				boolean found = concept.getShortNames().stream().anyMatch(cn -> sameText(shortName, cn.getName()));
				
				if (!found) {
					result.addError("training.concept.error.shortNameNotFound", shortName);
				}
			}
		} else if (!concept.getShortNames().isEmpty()) {
			result.addError("training.concept.error.unexpectedShortNameFound");
		}
	}
	
	private static void validateConceptNameList(EvaluationResult result, Concept concept, JsonNode nameListNode,
	        String errorKey, List<String> userLocales) {
		for (JsonNode nameNode : nameListNode) {
			String name = getLocalizedText(nameNode, userLocales);
			if (!name.isEmpty()) {
				boolean found = concept.getNames().stream().anyMatch(cn -> sameText(name, cn.getName()));
				
				if (!found) {
					result.addError(errorKey, name);
				}
			}
		}
	}
	
	private static void validateConceptDescription(EvaluationResult result, Concept concept, JsonNode requirements,
	        List<String> userLocales) {
		if (!requirements.has("description")) {
			if (!concept.getDescriptions().isEmpty()) {
				result.addError("training.concept.error.unexpectedDescriptionFound");
			}
			
			return;
		}
		
		JsonNode descriptionNode = requirements.get("description");
		String description = getLocalizedText(descriptionNode, userLocales);
		
		if (description.isEmpty()) {
			return;
		}
		
		boolean found = concept.getDescriptions().stream().anyMatch(cd -> sameText(description, cd.getDescription()));
		
		if (!found) {
			result.addError("training.concept.error.descriptionMismatch");
		}
	}
	
	private static void validateConceptSetMembers(EvaluationResult result, Concept concept, JsonNode requirements,
	        List<String> userLocales) {
		if (!requirements.has("setMembers")) {
			if (concept.getSet() && !concept.getSetMembers().isEmpty()) {
				result.addError("training.concept.error.unexpectedSetMembersFound");
			}
			
			return;
		}
		
		JsonNode requiredSetMembers = requirements.get("setMembers");
		
		if (!concept.getSet()) {
			result.addError("training.concept.error.notASet");
			return;
		}
		
		validateConceptsNamed(result, requiredSetMembers, concept.getSetMembers(), userLocales,
		    "training.concept.error.missingConceptNameInSetMember", "training.concept.error.setMemberNotFound");
	}
	
	private static void validateConceptNumericProperties(EvaluationResult result, Concept concept, JsonNode requirements) {
		ConceptNumeric numericConcept = Context.getConceptService().getConceptNumeric(concept.getId());
		if (!requirements.has("numericProperties")) {
			if (numericConcept != null) {
				boolean hasAnyNumericProperty = numericConcept.getHiAbsolute() != null
				        || numericConcept.getHiCritical() != null || numericConcept.getHiNormal() != null
				        || numericConcept.getLowAbsolute() != null || numericConcept.getLowCritical() != null
				        || numericConcept.getLowNormal() != null
				        || (numericConcept.getUnits() != null && !numericConcept.getUnits().isEmpty())
				        || allowsDecimals(numericConcept) || numericConcept.getDisplayPrecision() != null;
				
				if (hasAnyNumericProperty) {
					result.addError("training.concept.error.unexpectedNumericPropertiesFound");
				}
			}
			return;
		}
		
		if (numericConcept == null) {
			result.addError("training.concept.error.notNumeric");
			return;
		}
		
		JsonNode numericCriteria = requirements.get("numericProperties");
		validateNumericProperty(result, numericCriteria, "hiAbsolute", numericConcept.getHiAbsolute());
		validateNumericProperty(result, numericCriteria, "hiCritical", numericConcept.getHiCritical());
		validateNumericProperty(result, numericCriteria, "hiNormal", numericConcept.getHiNormal());
		validateNumericProperty(result, numericCriteria, "lowAbsolute", numericConcept.getLowAbsolute());
		validateNumericProperty(result, numericCriteria, "lowCritical", numericConcept.getLowCritical());
		validateNumericProperty(result, numericCriteria, "lowNormal", numericConcept.getLowNormal());
		
		if (numericCriteria.has("units")) {
			String required = numericCriteria.get("units").asText();
			String actual = numericConcept.getUnits();
			if (StringUtils.isEmpty(actual)) {
				result.addError("training.concept.error.unitsMissing", required);
			} else if (!sameText(required, actual)) {
				result.addError("training.concept.error.unitsMismatch", actual, required);
			}
		} else if (numericConcept.getUnits() != null && !numericConcept.getUnits().isEmpty()) {
			result.addError("training.concept.error.unitsShouldBeEmpty", numericConcept.getUnits());
		}
		
		if (numericCriteria.has("allowDecimal")) {
			boolean required = numericCriteria.get("allowDecimal").asBoolean();
			boolean actual = allowsDecimals(numericConcept);
			if (required != actual) {
				result.addError("training.concept.error.allowDecimalMismatch", toChoice(actual), toChoice(required));
			}
		} else if (allowsDecimals(numericConcept)) {
			result.addError("training.concept.error.allowDecimalShouldBeEmpty");
		}
		
		if (numericCriteria.has("displayPrecision")) {
			Integer required = numericCriteria.get("displayPrecision").asInt();
			Integer actual = numericConcept.getDisplayPrecision();
			if (actual == null) {
				result.addError("training.concept.error.displayPrecisionMissing", required);
			} else if (!required.equals(actual)) {
				result.addError("training.concept.error.displayPrecisionMismatch", actual, required);
			}
		} else if (numericConcept.getDisplayPrecision() != null) {
			result.addError("training.concept.error.displayPrecisionShouldBeEmpty");
		}
	}
	
	/**
	 * Core gives a numeric concept false for allowing decimals unless it is set, so false is the empty
	 * value.
	 */
	private static boolean allowsDecimals(ConceptNumeric numericConcept) {
		return Boolean.TRUE.equals(numericConcept.getAllowDecimal());
	}
	
	private static void validateNumericProperty(EvaluationResult result, JsonNode criteria, String propertyName,
	        Double actualValue) {
		if (criteria.has(propertyName)) {
			Double required = criteria.get(propertyName).asDouble();
			if (actualValue == null) {
				result.addError("training.concept.error." + propertyName + "Missing", formatDecimal(required));
			} else if (!required.equals(actualValue)) {
				result.addError("training.concept.error." + propertyName + "Mismatch", formatDecimal(actualValue),
				    formatDecimal(required));
			}
		} else if (actualValue != null) {
			result.addError("training.concept.error." + propertyName + "ShouldBeEmpty", formatDecimal(actualValue));
		}
	}
	
	/**
	 * Core's messages format a number for the server's locale rather than the user's. The digits are
	 * the ones the requirements show, also in Arabic.
	 */
	static String formatDecimal(Double value) {
		DecimalFormatSymbols symbols = DecimalFormatSymbols.getInstance(Context.getLocale());
		symbols.setZeroDigit('0');
		return new DecimalFormat("0.##########", symbols).format(value);
	}
	
	private static void validateConceptCodedProperties(EvaluationResult result, Concept concept, JsonNode requirements,
	        List<String> userLocales) {
		if (!requirements.has("codedProperties")) {
			if (!concept.getAnswers().isEmpty()) {
				result.addError("training.concept.error.unexpectedAnswersFound");
			}
			
			return;
		}
		
		JsonNode codedCriteria = requirements.get("codedProperties");
		
		List<Concept> answerConcepts = new ArrayList<>();
		for (ConceptAnswer answer : concept.getAnswers()) {
			answerConcepts.add(answer.getAnswerConcept());
		}
		validateConceptsNamed(result, codedCriteria, answerConcepts, userLocales,
		    "training.concept.error.missingConceptNameInCodedAnswer", "training.concept.error.codedAnswerNotFound");
	}
	
	private static void validateConceptMappings(EvaluationResult result, Concept concept, JsonNode requirements) {
		// A mapping without a source or code is as empty as one left out, even when its relationship is set.
		List<JsonNode> requiredMappings = new ArrayList<>();
		for (JsonNode mappingNode : requirements.path("mappings")) {
			if (mappingNode.has("source") && mappingNode.has("code")) {
				requiredMappings.add(mappingNode);
			}
		}
		if (requiredMappings.isEmpty()) {
			if (!concept.getConceptMappings().isEmpty()) {
				result.addError("training.concept.error.unexpectedMappingsFound");
			}
			
			return;
		}
		
		for (JsonNode mappingNode : requiredMappings) {
			String relationship = mappingNode.path("relationship").asText();
			String source = mappingNode.path("source").asText();
			String code = mappingNode.path("code").asText();
			
			boolean found = concept.getConceptMappings().stream().anyMatch(cm -> {
				boolean sourceMatches = cm.getConceptReferenceTerm().getConceptSource().getName().equals(source);
				boolean codeMatches = cm.getConceptReferenceTerm().getCode().equals(code);
				boolean relationshipMatches = relationship.isEmpty()
				        || cm.getConceptMapType().getName().equals(relationship);
				return sourceMatches && codeMatches && relationshipMatches;
			});
			
			if (!found) {
				result.addError("training.concept.error.mappingNotFound", relationship, source, code);
			}
		}
	}
	
	private static void evaluateFormCreation(EvaluationResult result, JsonNode response, JsonNode content, User student,
	        Locale locale, TrainingExerciseDao dao) {
		JsonNode requirements = withoutEmptyValues(content.path("requirements"));
		List<String> userLocales = TrainingJsonUtil.localeKeys(locale);
		Form form = findForm(response, requirements, student, userLocales, dao);
		
		validateFormBasicProperties(result, form, requirements, userLocales);
		validateFormSchema(result, form, requirements, userLocales);
	}
	
	/**
	 * Finding nothing to grade is not a wrong answer, so the student can check again once they have
	 * created it.
	 * 
	 * @return the form to grade
	 * @throws TrainingRuleException if the response names no form of the student's, or the requirements
	 *             name none and the response gives no UUID
	 */
	private static Form findForm(JsonNode response, JsonNode requirements, User student, List<String> userLocales,
	        TrainingExerciseDao dao) {
		if (response.hasNonNull("formUuid")) {
			Form form = Context.getFormService().getFormByUuid(response.get("formUuid").asText());
			if (form == null) {
				throw new TrainingRuleException("training.form.error.notFound");
			}
			if (!student.getUserId().equals(form.getCreator().getUserId())) {
				throw new TrainingRuleException("training.form.error.notCreatedByUser");
			}
			return form;
		}
		
		String requiredName = getLocalizedText(requirements.path("name"), userLocales);
		if (requiredName.isEmpty()) {
			throw new TrainingRuleException("training.form.error.uuidRequired");
		}
		String name = withUsername(requiredName, student);
		List<Form> forms = dao.getFormsByCreatorAndName(student, name);
		if (forms.size() != 1) {
			throw new TrainingRuleException(
			        forms.isEmpty() ? "training.form.error.notFoundByName" : "training.form.error.severalFoundByName", name);
		}
		((ObjectNode) response).put("formUuid", forms.get(0).getUuid());
		return forms.get(0);
	}
	
	private static void validateFormBasicProperties(EvaluationResult result, Form form, JsonNode requirements,
	        List<String> userLocales) {
		if (requirements.has("name")) {
			String requiredName = withUsername(getLocalizedText(requirements.get("name"), userLocales), form.getCreator());
			String actual = form.getName();
			if (!sameText(requiredName, actual)) {
				result.addError("training.form.error.nameMismatch", actual, requiredName);
			}
		}
		
		if (requirements.has("description")) {
			String requiredDescription = getLocalizedText(requirements.get("description"), userLocales);
			if (!sameText(requiredDescription, form.getDescription())) {
				result.addError("training.form.error.descriptionMismatch");
			}
		} else if (form.getDescription() != null && !form.getDescription().isEmpty()) {
			result.addError("training.form.error.descriptionShouldBeEmpty", form.getDescription());
		}
		
		if (requirements.has("version")) {
			String required = requirements.get("version").asText();
			String actual = form.getVersion();
			if (!sameText(required, actual)) {
				result.addError("training.form.error.versionMismatch", actual, required);
			}
		} else if (form.getVersion() != null && !form.getVersion().isEmpty()) {
			result.addError("training.form.error.versionShouldBeEmpty", form.getVersion());
		}
		
		if (requirements.has("encounterType")) {
			String required = requirements.get("encounterType").asText();
			if (form.getEncounterType() == null) {
				result.addError("training.form.error.encounterTypeMissing", required);
			} else if (!required.equals(form.getEncounterType().getName())) {
				result.addError("training.form.error.encounterTypeMismatch", form.getEncounterType().getName(), required);
			}
		} else if (form.getEncounterType() != null) {
			result.addError("training.form.error.encounterTypeShouldBeEmpty", form.getEncounterType().getName());
		}
		
		if (requirements.has("published")) {
			boolean required = requirements.get("published").asBoolean();
			boolean actual = Boolean.TRUE.equals(form.getPublished());
			if (required != actual) {
				result.addError("training.form.error.publishedMismatch", toChoice(actual), toChoice(required));
			}
		} else if (form.getPublished() != null && form.getPublished()) {
			result.addError("training.form.error.publishedShouldBeEmpty");
		}
	}
	
	private static void validateFormSchema(EvaluationResult result, Form form, JsonNode requirements,
	        List<String> userLocales) {
		FormResource formResource = Context.getFormService().getFormResource(form, "JSON schema");
		if (formResource == null) {
			if (!requirements.has("pages")) {
				return;
			}
			
			result.addError("training.form.error.noJsonSchema");
			return;
		}
		
		JsonNode formSchema = loadFormSchema(result, formResource);
		if (formSchema == null) {
			return;
		}
		
		JsonNode actualPages = formSchema.path("pages");
		if (!actualPages.isArray()) {
			result.addError("training.form.error.noPages");
			return;
		}
		
		if (requirements.has("pages")) {
			validatePages(result, actualPages, requirements.get("pages"), userLocales);
		} else if (actualPages.size() > 0) {
			result.addError("training.form.error.unexpectedPagesFound");
		}
	}
	
	private static JsonNode loadFormSchema(EvaluationResult result, FormResource formResource) {
		ClobDatatypeStorage clobStorage = Context.getDatatypeService()
		        .getClobDatatypeStorageByUuid(formResource.getValueReference());
		if (clobStorage == null) {
			result.addError("training.form.error.noJsonSchema");
			return null;
		}
		
		JsonNode formSchema;
		try {
			formSchema = TrainingJsonUtil.parseJsonNode(clobStorage.getValue());
		}
		catch (APIException e) {
			formSchema = null;
		}
		if (formSchema == null) {
			result.addError("training.form.error.invalidJsonFormat");
		}
		return formSchema;
	}
	
	private static void validatePages(EvaluationResult result, JsonNode actualPages, JsonNode requiredPages,
	        List<String> userLocales) {
		for (JsonNode requiredPage : requiredPages) {
			String pageLabel = getLocalizedText(requiredPage.get("label"), userLocales);
			if (pageLabel.isEmpty()) {
				continue;
			}
			
			JsonNode actualPage = findNode(actualPages, "label", pageLabel);
			if (actualPage == null) {
				result.addError("training.form.error.pageNotFound", pageLabel);
				continue;
			}
			
			if (requiredPage.has("sections")) {
				validateSections(result, actualPage, requiredPage.get("sections"), pageLabel, userLocales);
			} else {
				JsonNode actualSections = actualPage.path("sections");
				if (actualSections.isArray() && actualSections.size() > 0) {
					result.addError("training.form.error.unexpectedSectionsFound", pageLabel);
				}
			}
		}
	}
	
	private static void validateSections(EvaluationResult result, JsonNode actualPage, JsonNode requiredSections,
	        String pageLabel, List<String> userLocales) {
		JsonNode actualSections = actualPage.path("sections");
		if (!actualSections.isArray()) {
			result.addError("training.form.error.noSections", pageLabel);
			return;
		}
		
		for (JsonNode requiredSection : requiredSections) {
			String sectionLabel = getLocalizedText(requiredSection.get("label"), userLocales);
			if (sectionLabel.isEmpty()) {
				continue;
			}
			
			JsonNode actualSection = findNode(actualSections, "label", sectionLabel);
			if (actualSection == null) {
				result.addError("training.form.error.sectionNotFound", sectionLabel);
				continue;
			}
			
			validateSectionProperties(result, actualSection, requiredSection, sectionLabel);
			
			if (requiredSection.has("questions")) {
				validateQuestions(result, actualSection, requiredSection.get("questions"), sectionLabel, userLocales);
			} else {
				JsonNode actualQuestions = actualSection.path("questions");
				if (actualQuestions.isArray() && actualQuestions.size() > 0) {
					result.addError("training.form.error.unexpectedQuestionsFound", sectionLabel);
				}
			}
		}
	}
	
	static void validateSectionProperties(EvaluationResult result, JsonNode actualSection, JsonNode requiredSection,
	        String sectionLabel) {
		// The form builder writes the flag as the text "true" or "false".
		boolean actual = "true".equals(actualSection.path("isExpanded").asText());
		if (requiredSection.has("isExpanded")) {
			boolean required = "true".equals(requiredSection.path("isExpanded").asText());
			if (required != actual) {
				result.addError("training.form.error.isExpandedMismatch", toChoice(actual), toChoice(required),
				    sectionLabel);
			}
		} else if (actual) {
			result.addError("training.form.error.isExpandedShouldBeEmpty", sectionLabel);
		}
	}
	
	private static void validateQuestions(EvaluationResult result, JsonNode actualSection, JsonNode requiredQuestions,
	        String sectionLabel, List<String> userLocales) {
		JsonNode actualQuestions = actualSection.path("questions");
		if (!actualQuestions.isArray()) {
			result.addError("training.form.error.noQuestions", sectionLabel);
			return;
		}
		
		for (JsonNode requiredQuestion : requiredQuestions) {
			String questionId = getLocalizedText(requiredQuestion.get("id"), userLocales);
			if (questionId.isEmpty()) {
				continue;
			}
			
			JsonNode actualQuestion = findNode(actualQuestions, "id", questionId);
			if (actualQuestion == null) {
				result.addError("training.form.error.questionNotFound", questionId);
				continue;
			}
			
			validateQuestionProperties(result, actualQuestion, requiredQuestion, questionId, userLocales);
		}
	}
	
	private static void validateQuestionProperties(EvaluationResult result, JsonNode actualQuestion,
	        JsonNode requiredQuestion, String questionId, List<String> userLocales) {
		if (requiredQuestion.has("label")) {
			String required = getLocalizedText(requiredQuestion.get("label"), userLocales);
			String actual = actualQuestion.path("label").asText();
			if (!required.isEmpty() && !sameText(required, actual)) {
				result.addError("training.form.error.questionLabelMismatch", actual, required, questionId);
			}
		}
		
		if (requiredQuestion.has("required")) {
			boolean required = requiredQuestion.path("required").asBoolean();
			boolean actual = actualQuestion.path("required").asBoolean();
			if (required != actual) {
				result.addError("training.form.error.questionRequiredMismatch", toChoice(actual), toChoice(required),
				    questionId);
			}
		} else {
			boolean actual = actualQuestion.path("required").asBoolean();
			if (actual) {
				result.addError("training.form.error.questionRequiredShouldBeEmpty", questionId);
			}
		}
		
		if (requiredQuestion.has("type")) {
			String required = requiredQuestion.path("type").asText();
			String actual = actualQuestion.path("type").asText();
			if (!required.equals(actual)) {
				result.addError("training.form.error.questionTypeMismatch", actual, required, questionId);
			}
		}
		
		if (requiredQuestion.has("questionOptions")) {
			validateQuestionOptions(result, actualQuestion, requiredQuestion.get("questionOptions"), questionId);
		} else {
			JsonNode actualOptions = actualQuestion.path("questionOptions");
			if (!actualOptions.isMissingNode()) {
				validateQuestionOptionsEmpty(result, actualOptions, questionId);
			}
		}
	}
	
	static void validateQuestionOptions(EvaluationResult result, JsonNode actualQuestion, JsonNode requiredOptions,
	        String questionId) {
		JsonNode actualOptions = actualQuestion.path("questionOptions");
		validateQuestionOption(result, actualOptions, requiredOptions, "rendering", "", questionId);
		
		if (requiredOptions.has("concept")) {
			JsonNode requiredConcept = requiredOptions.get("concept");
			
			if (requiredConcept.has("id")) {
				String requiredId = requiredConcept.path("id").asText().trim();
				String actualId = actualOptions.path("concept").asText();
				if (!isSameConcept(requiredId, actualId)) {
					String requiredName = getConceptName(requiredId);
					if (actualId.isEmpty()) {
						result.addError("training.form.error.questionConceptMissing", requiredName, requiredId, questionId);
					} else {
						result.addError("training.form.error.questionConceptMismatch", getConceptName(actualId), actualId,
						    requiredName, requiredId, questionId);
					}
				}
			}
		} else {
			String actual = actualOptions.path("concept").asText();
			if (!actual.isEmpty()) {
				result.addError("training.form.error.questionConceptShouldBeEmpty", actual, questionId);
			}
		}
		
		validateQuestionOption(result, actualOptions, requiredOptions, "min", MIN_DEFAULT, questionId);
		validateQuestionOption(result, actualOptions, requiredOptions, "max", MAX_DEFAULT, questionId);
	}
	
	/**
	 * The author and the student may each name a concept by its uuid or by a mapping.
	 */
	private static boolean isSameConcept(String required, String actual) {
		return required.equals(actual) || !Collections.disjoint(getConcepts(required), getConcepts(actual));
	}
	
	/**
	 * @param reference a uuid, or a mapping such as {@code CIEL:5089}, which several concepts can have
	 */
	private static List<Concept> getConcepts(String reference) {
		Concept concept = Context.getConceptService().getConceptByUuid(reference);
		if (concept != null) {
			return Collections.singletonList(concept);
		}
		String[] mapping = reference.split(":", 2);
		return mapping.length < 2 ? Collections.emptyList()
		        : Context.getConceptService().getConceptsByMapping(mapping[1].trim(), mapping[0].trim(), true);
	}
	
	private static String getConceptName(String reference) {
		List<Concept> concepts = getConcepts(reference);
		// A concept whose names are all voided has none.
		ConceptName name = concepts.isEmpty() ? null : concepts.get(0).getName();
		return name == null ? "" : name.getName();
	}
	
	/**
	 * Checks an option the requirements give, or that the form leaves the option empty or at its
	 * default value when they don't.
	 */
	private static void validateQuestionOption(EvaluationResult result, JsonNode actualOptions, JsonNode requiredOptions,
	        String option, String defaultValue, String questionId) {
		String messageKey = "training.form.error.question" + StringUtils.capitalize(option);
		String actual = actualOptions.path(option).asText();
		if (requiredOptions.has(option)) {
			String required = requiredOptions.path(option).asText();
			if (actual.isEmpty()) {
				result.addError(messageKey + "Missing", required, questionId);
			} else if (!isSameOption(required, actual)) {
				result.addError(messageKey + "Mismatch", actual, required, questionId);
			}
		} else if (!actual.isEmpty() && !actual.equals(defaultValue)) {
			result.addError(messageKey + "ShouldBeEmpty", actual, questionId);
		}
	}
	
	/**
	 * Limits are numbers written as text, so 35.0 is the same as 35.
	 */
	private static boolean isSameOption(String required, String actual) {
		return required.equals(actual) || (DECIMAL.matcher(required).matches() && DECIMAL.matcher(actual).matches()
		        && new BigDecimal(required).compareTo(new BigDecimal(actual)) == 0);
	}
	
	private static void validateQuestionOptionsEmpty(EvaluationResult result, JsonNode actualOptions, String questionId) {
		String rendering = actualOptions.path("rendering").asText();
		String concept = actualOptions.path("concept").asText();
		String min = actualOptions.path("min").asText();
		String max = actualOptions.path("max").asText();
		
		if (!rendering.isEmpty() || !concept.isEmpty() || (!min.isEmpty() && !min.equals(MIN_DEFAULT))
		        || (!max.isEmpty() && !max.equals(MAX_DEFAULT))) {
			result.addError("training.form.error.unexpectedQuestionOptionsFound", questionId);
		}
	}
	
	/**
	 * Gives a yes or no to a message as 1 or 0, which the message turns into words with a choice
	 * format, because message formats show a boolean as "true" or "false" in every language.
	 */
	private static int toChoice(boolean value) {
		return value ? 1 : 0;
	}
	
	/**
	 * Copies concept or form requirements without their empty texts, lists and objects. A requirement
	 * left empty means the same as one left out: the concept or form must not have it.
	 */
	private static JsonNode withoutEmptyValues(JsonNode node) {
		if (node.isObject()) {
			ObjectNode copy = JsonNodeFactory.instance.objectNode();
			node.fieldNames().forEachRemaining(field -> {
				JsonNode value = withoutEmptyValues(node.get(field));
				if (!isEmpty(value)) {
					copy.set(field, value);
				}
			});
			return copy;
		}
		if (node.isArray()) {
			ArrayNode copy = JsonNodeFactory.instance.arrayNode();
			for (JsonNode element : node) {
				JsonNode value = withoutEmptyValues(element);
				if (!isEmpty(value)) {
					copy.add(value);
				}
			}
			return copy;
		}
		return node;
	}
	
	private static boolean isEmpty(JsonNode node) {
		return node.isNull() || (node.isTextual() && node.asText().trim().isEmpty())
		        || (node.isContainerNode() && node.size() == 0);
	}
	
	private static JsonNode findNode(JsonNode nodes, String field, String value) {
		for (JsonNode node : nodes) {
			if (sameText(value, node.path(field).asText())) {
				return node;
			}
		}
		return null;
	}
}
