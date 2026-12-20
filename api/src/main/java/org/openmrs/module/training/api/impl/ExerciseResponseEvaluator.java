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

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.apache.commons.lang3.StringUtils;
import org.openmrs.Concept;
import org.openmrs.ConceptAnswer;
import org.openmrs.ConceptNumeric;
import org.openmrs.Form;
import org.openmrs.FormResource;
import org.openmrs.User;
import org.openmrs.api.APIException;
import org.openmrs.api.ConceptNameType;
import org.openmrs.api.context.Context;
import org.openmrs.api.db.ClobDatatypeStorage;
import org.openmrs.module.training.api.dao.TrainingExerciseDao;
import org.openmrs.module.training.api.util.TrainingJsonUtil;
import org.openmrs.module.training.model.EvaluationResult;
import org.openmrs.module.training.model.Exercise;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Grades a student's response to an exercise. Quiz responses are compared with the exercise's
 * validation; for practical tasks, the concept or form the student created is compared with the
 * requirements in the exercise's content.
 */
final class ExerciseResponseEvaluator {
	
	/** Values of a question's {@code min} and {@code max} options that count as not set. */
	private static final String MIN_DEFAULT = "0";
	
	private static final String MAX_DEFAULT = "*";
	
	private ExerciseResponseEvaluator() {
	}
	
	/**
	 * Everything the student got wrong in a practical task is reported as a localized message in the
	 * result's errors. The exercise and the response must match the schemas of the exercise's type,
	 * which their validators check before they are saved. A practical task is graded against the
	 * concept or form whose uuid the response gives or, without one, against the one the student
	 * created with the name the task requires. The result's response then gives the uuid of the one
	 * that was found, so that the saved attempt records what was graded.
	 * 
	 * @param response the student's answer as JSON
	 * @param dao finds the concept or form the student created by its name
	 */
	static EvaluationResult evaluateResponse(Exercise exercise, String response, TrainingExerciseDao dao) {
		EvaluationResult result = new EvaluationResult();
		JsonNode responseNode = TrainingJsonUtil.parseJsonNode(response);
		JsonNode contentNode = TrainingJsonUtil.parseJsonNode(exercise.getContent());
		JsonNode validationNode = TrainingJsonUtil.parseJsonNode(exercise.getValidation());
		switch (exercise.getExerciseType()) {
			case MULTIPLE_CHOICE:
				evaluateMultipleChoice(result, responseNode, validationNode);
				break;
			case TRUE_FALSE:
				evaluateTrueFalse(result, responseNode, validationNode);
				break;
			case FILL_IN_BLANK:
				evaluateFillInBlank(result, responseNode, validationNode, contentNode);
				break;
			case MATCHING:
				evaluateMatching(result, responseNode, validationNode);
				break;
			case ORDERING:
				evaluateOrdering(result, responseNode, validationNode);
				break;
			case CONCEPT_CREATION:
				evaluateConceptCreation(result, responseNode, contentNode, dao);
				break;
			case FORM_CREATION:
				evaluateFormCreation(result, responseNode, contentNode, dao);
				break;
			default:
				throw new APIException("training.exercise.type.unknown", new Object[] { exercise.getExerciseType() });
		}
		
		result.setResponse(responseNode.toString());
		return result;
	}
	
	/**
	 * Gives the exercise's correct answer in the shape of a response, such as {@code {"selectedOption":
	 * "b"}} for multiple choice or {@code {"order": ["2", "1"]}} for ordering. A fill-in-blank answer
	 * is in the user's language when one of the options is the answer in English.
	 * 
	 * @return the answer as JSON, or null for concept and form creation, whose requirements the student
	 *         already sees
	 */
	static String getCorrectAnswer(Exercise exercise) {
		if (!exercise.getExerciseType().isGradedByValidation()) {
			return null;
		}
		JsonNode validation = TrainingJsonUtil.parseJsonNode(exercise.getValidation());
		ObjectNode answer = JsonNodeFactory.instance.objectNode();
		switch (exercise.getExerciseType()) {
			case MULTIPLE_CHOICE:
				answer.set("selectedOption", validation.get("correctAnswer"));
				break;
			case TRUE_FALSE:
				answer.set("answer", validation.get("correctAnswer"));
				break;
			case FILL_IN_BLANK:
				JsonNode options = TrainingJsonUtil.parseJsonNode(exercise.getContent()).path("options");
				List<String> userLocales = TrainingJsonUtil.localeKeys();
				validation.get("correctAnswers").fields().forEachRemaining(blank -> answer.put(blank.getKey(),
				    localizeAnswer(blank.getValue().asText().trim(), options, userLocales)));
				break;
			case MATCHING:
				answer.setAll((ObjectNode) validation.get("correctMatches"));
				break;
			case ORDERING:
				answer.set("order", validation.get("correctOrder"));
				break;
			default:
				throw new APIException("training.exercise.type.unknown", new Object[] { exercise.getExerciseType() });
		}
		return answer.toString();
	}
	
	/**
	 * The reverse of {@link #normalizeAnswer(String, List, JsonNode)}.
	 */
	private static String localizeAnswer(String englishAnswer, JsonNode options, List<String> userLocales) {
		for (JsonNode option : options) {
			if (option.path("en").asText("").trim().equalsIgnoreCase(englishAnswer)) {
				return getLocalizedText(option, userLocales);
			}
		}
		return englishAnswer;
	}
	
	private static void evaluateMultipleChoice(EvaluationResult result, JsonNode response, JsonNode validation) {
		String selectedOption = response.path("selectedOption").asText();
		String correctAnswer = validation.path("correctAnswer").asText();
		result.setCorrect(selectedOption.equals(correctAnswer));
	}
	
	private static void evaluateTrueFalse(EvaluationResult result, JsonNode response, JsonNode validation) {
		boolean answer = response.path("answer").asBoolean();
		boolean correctAnswer = validation.path("correctAnswer").asBoolean();
		result.setCorrect(answer == correctAnswer);
	}
	
	private static void evaluateFillInBlank(EvaluationResult result, JsonNode response, JsonNode validation,
	        JsonNode content) {
		JsonNode correctAnswers = validation.path("correctAnswers");
		List<String> userLocales = TrainingJsonUtil.localeKeys();
		JsonNode options = content.path("options");
		
		int wrong = 0;
		Iterator<Map.Entry<String, JsonNode>> blankEntries = correctAnswers.fields();
		while (blankEntries.hasNext()) {
			Map.Entry<String, JsonNode> entry = blankEntries.next();
			String blankId = entry.getKey();
			String correctAnswer = entry.getValue().asText().trim();
			String userAnswer = normalizeAnswer(response.path(blankId).asText("").trim(), userLocales, options);
			if (!userAnswer.equalsIgnoreCase(correctAnswer)) {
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
	
	private static String normalizeAnswer(String userAnswer, List<String> userLocales, JsonNode options) {
		for (JsonNode option : options) {
			String localizedText = getLocalizedText(option, userLocales);
			if (localizedText.equalsIgnoreCase(userAnswer)) {
				return option.path("en").asText("").trim();
			}
		}
		
		return userAnswer;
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
	
	private static void evaluateConceptCreation(EvaluationResult result, JsonNode response, JsonNode content,
	        TrainingExerciseDao dao) {
		JsonNode requirements = withoutEmptyValues(content.path("requirements"));
		List<String> userLocales = TrainingJsonUtil.localeKeys();
		Concept concept = findConcept(result, response, requirements, userLocales, dao);
		if (concept == null) {
			return;
		}
		
		validateConceptBasicProperties(result, concept, requirements);
		validateConceptNames(result, concept, requirements, userLocales);
		validateConceptDescription(result, concept, requirements, userLocales);
		validateConceptSetMembers(result, concept, requirements, userLocales);
		validateConceptNumericProperties(result, concept, requirements);
		validateConceptCodedProperties(result, concept, requirements, userLocales);
		validateConceptMappings(result, concept, requirements);
	}
	
	/**
	 * @return the concept to grade, or null after adding the error that says why there is none
	 */
	private static Concept findConcept(EvaluationResult result, JsonNode response, JsonNode requirements,
	        List<String> userLocales, TrainingExerciseDao dao) {
		User student = Context.getAuthenticatedUser();
		if (response.hasNonNull("conceptUuid")) {
			Concept concept = Context.getConceptService().getConceptByUuid(response.get("conceptUuid").asText());
			if (concept == null) {
				result.addError("training.concept.error.notFound");
				return null;
			}
			if (!student.getUserId().equals(concept.getCreator().getUserId())) {
				result.addError("training.concept.error.notCreatedByUser");
				return null;
			}
			return concept;
		}
		
		String primaryName = getLocalizedText(requirements.path("name").path("primary"), userLocales);
		if (primaryName.isEmpty()) {
			result.addError("training.concept.error.uuidRequired");
			return null;
		}
		String name = withUsername(primaryName, student);
		List<Concept> concepts = dao.getConceptsByCreatorAndFullySpecifiedName(student, name);
		if (concepts.size() != 1) {
			result.addError(
			    concepts.isEmpty() ? "training.concept.error.notFoundByName" : "training.concept.error.severalFoundByName",
			    name);
			return null;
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
		return name + " - " + StringUtils.defaultIfBlank(user.getUsername(), user.getSystemId());
	}
	
	/**
	 * Compares what a student typed with what a requirement says, ignoring case and extra spaces, which
	 * don't make an answer wrong.
	 */
	private static boolean sameText(String required, String actual) {
		return StringUtils.normalizeSpace(StringUtils.defaultString(required))
		        .equalsIgnoreCase(StringUtils.normalizeSpace(StringUtils.defaultString(actual)));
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
			Boolean required = requirements.get("isSet").asBoolean();
			Boolean actual = concept.getSet();
			if (!required.equals(actual)) {
				result.addError("training.concept.error.isSetMismatch", actual, required);
			}
		} else if (concept.getSet() != null && concept.getSet()) {
			result.addError("training.concept.error.isSetShouldBeEmpty");
		}
		
		if (requirements.has("version")) {
			String required = requirements.get("version").asText();
			String actual = concept.getVersion();
			if (!sameText(required, actual)) {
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
		
		Set<String> memberNames = new HashSet<>();
		for (Concept member : concept.getSetMembers()) {
			memberNames.add(member.getName().getName().toLowerCase(Locale.ROOT));
		}
		
		for (JsonNode memberNode : requiredSetMembers) {
			String conceptName = getLocalizedText(memberNode.path("conceptName"), userLocales);
			if (conceptName.isEmpty()) {
				result.addError("training.concept.error.missingConceptNameInSetMember");
				continue;
			}
			
			if (!memberNames.contains(conceptName.toLowerCase(Locale.ROOT))) {
				result.addError("training.concept.error.setMemberNotFound", conceptName);
			}
		}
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
			if (!sameText(required, actual)) {
				result.addError("training.concept.error.unitsMismatch", actual, required);
			}
		} else if (numericConcept.getUnits() != null && !numericConcept.getUnits().isEmpty()) {
			result.addError("training.concept.error.unitsShouldBeEmpty", numericConcept.getUnits());
		}
		
		if (numericCriteria.has("allowDecimal")) {
			boolean required = numericCriteria.get("allowDecimal").asBoolean();
			boolean actual = allowsDecimals(numericConcept);
			if (required != actual) {
				result.addError("training.concept.error.allowDecimalMismatch", actual, required);
			}
		} else if (allowsDecimals(numericConcept)) {
			result.addError("training.concept.error.allowDecimalShouldBeEmpty");
		}
		
		if (numericCriteria.has("displayPrecision")) {
			Integer required = numericCriteria.get("displayPrecision").asInt();
			Integer actual = numericConcept.getDisplayPrecision();
			if (!required.equals(actual)) {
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
			if (!required.equals(actualValue)) {
				result.addError("training.concept.error." + propertyName + "Mismatch", actualValue, required);
			}
		} else if (actualValue != null) {
			result.addError("training.concept.error." + propertyName + "ShouldBeEmpty", actualValue);
		}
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
		
		Collection<ConceptAnswer> answers = concept.getAnswers();
		Set<String> answerNames = new HashSet<>();
		for (ConceptAnswer answer : answers) {
			answerNames.add(answer.getAnswerConcept().getName().getName().toLowerCase(Locale.ROOT));
		}
		
		for (JsonNode answerNode : codedCriteria) {
			String conceptName = getLocalizedText(answerNode.get("conceptName"), userLocales);
			if (conceptName.isEmpty()) {
				result.addError("training.concept.error.missingConceptNameInCodedAnswer");
				continue;
			}
			
			if (!answerNames.contains(conceptName.toLowerCase(Locale.ROOT))) {
				result.addError("training.concept.error.codedAnswerNotFound", conceptName);
			}
		}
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
	
	private static void evaluateFormCreation(EvaluationResult result, JsonNode response, JsonNode content,
	        TrainingExerciseDao dao) {
		JsonNode requirements = withoutEmptyValues(content.path("requirements"));
		List<String> userLocales = TrainingJsonUtil.localeKeys();
		Form form = findForm(result, response, requirements, userLocales, dao);
		if (form == null) {
			return;
		}
		
		validateFormBasicProperties(result, form, requirements, userLocales);
		validateFormSchema(result, form, requirements, userLocales);
	}
	
	/**
	 * @return the form to grade, or null after adding the error that says why there is none
	 */
	private static Form findForm(EvaluationResult result, JsonNode response, JsonNode requirements, List<String> userLocales,
	        TrainingExerciseDao dao) {
		User student = Context.getAuthenticatedUser();
		if (response.hasNonNull("formUuid")) {
			Form form = Context.getFormService().getFormByUuid(response.get("formUuid").asText());
			if (form == null) {
				result.addError("training.form.error.notFound");
				return null;
			}
			if (!student.getUserId().equals(form.getCreator().getUserId())) {
				result.addError("training.form.error.notCreatedByUser");
				return null;
			}
			return form;
		}
		
		String requiredName = getLocalizedText(requirements.path("name"), userLocales);
		if (requiredName.isEmpty()) {
			result.addError("training.form.error.uuidRequired");
			return null;
		}
		String name = withUsername(requiredName, student);
		List<Form> forms = dao.getFormsByCreatorAndName(student, name);
		if (forms.size() != 1) {
			result.addError(
			    forms.isEmpty() ? "training.form.error.notFoundByName" : "training.form.error.severalFoundByName", name);
			return null;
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
			String actual = form.getEncounterType() != null ? form.getEncounterType().getName() : null;
			if (!required.equals(actual)) {
				result.addError("training.form.error.encounterTypeMismatch", actual, required);
			}
		} else if (form.getEncounterType() != null) {
			result.addError("training.form.error.encounterTypeShouldBeEmpty", form.getEncounterType().getName());
		}
		
		if (requirements.has("published")) {
			Boolean required = requirements.get("published").asBoolean();
			Boolean actual = form.getPublished();
			if (!required.equals(actual)) {
				result.addError("training.form.error.publishedMismatch", actual, required);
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
			
			validateSectionProperties(result, actualSection, requiredSection);
			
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
	
	private static void validateSectionProperties(EvaluationResult result, JsonNode actualSection,
	        JsonNode requiredSection) {
		if (requiredSection.has("isExpanded")) {
			String required = requiredSection.path("isExpanded").asText();
			String actual = actualSection.path("isExpanded").asText();
			if (!required.equals(actual)) {
				result.addError("training.form.error.isExpandedMismatch", actual, required);
			}
		} else {
			String actual = actualSection.path("isExpanded").asText();
			if (!actual.isEmpty() && !actual.equals("false")) {
				result.addError("training.form.error.isExpandedShouldBeEmpty", actual);
			}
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
			
			validateQuestionProperties(result, actualQuestion, requiredQuestion, userLocales);
		}
	}
	
	private static void validateQuestionProperties(EvaluationResult result, JsonNode actualQuestion,
	        JsonNode requiredQuestion, List<String> userLocales) {
		if (requiredQuestion.has("label")) {
			String required = getLocalizedText(requiredQuestion.get("label"), userLocales);
			String actual = actualQuestion.path("label").asText();
			if (!required.isEmpty() && !sameText(required, actual)) {
				result.addError("training.form.error.questionLabelMismatch", actual, required);
			}
		}
		
		if (requiredQuestion.has("required")) {
			boolean required = requiredQuestion.path("required").asBoolean();
			boolean actual = actualQuestion.path("required").asBoolean();
			if (required != actual) {
				result.addError("training.form.error.questionRequiredMismatch", actual ? 1 : 0, required ? 1 : 0);
			}
		} else {
			boolean actual = actualQuestion.path("required").asBoolean();
			if (actual) {
				result.addError("training.form.error.questionRequiredShouldBeEmpty");
			}
		}
		
		if (requiredQuestion.has("type")) {
			String required = requiredQuestion.path("type").asText();
			String actual = actualQuestion.path("type").asText();
			if (!required.equals(actual)) {
				result.addError("training.form.error.questionTypeMismatch", actual, required);
			}
		}
		
		if (requiredQuestion.has("questionOptions")) {
			validateQuestionOptions(result, actualQuestion, requiredQuestion.get("questionOptions"));
		} else {
			JsonNode actualOptions = actualQuestion.path("questionOptions");
			if (!actualOptions.isMissingNode()) {
				validateQuestionOptionsEmpty(result, actualOptions);
			}
		}
	}
	
	private static void validateQuestionOptions(EvaluationResult result, JsonNode actualQuestion, JsonNode requiredOptions) {
		JsonNode actualOptions = actualQuestion.path("questionOptions");
		validateQuestionOption(result, actualOptions, requiredOptions, "rendering", "");
		
		if (requiredOptions.has("concept")) {
			JsonNode requiredConcept = requiredOptions.get("concept");
			
			if (requiredConcept.has("id")) {
				String requiredId = requiredConcept.path("id").asText();
				String actualId = actualOptions.path("concept").asText();
				if (!requiredId.equals(actualId)) {
					String requiredName = "";
					String actualName = "";
					
					Concept reqConcept = Context.getConceptService().getConceptByUuid(requiredId);
					if (reqConcept != null) {
						requiredName = reqConcept.getName().getName();
					}
					
					Concept actConcept = Context.getConceptService().getConceptByUuid(actualId);
					if (actConcept != null) {
						actualName = actConcept.getName().getName();
					}
					
					result.addError("training.form.error.questionConceptMismatch", actualName, actualId, requiredName,
					    requiredId);
				}
			}
		} else {
			String actual = actualOptions.path("concept").asText();
			if (!actual.isEmpty()) {
				result.addError("training.form.error.questionConceptShouldBeEmpty", actual);
			}
		}
		
		validateQuestionOption(result, actualOptions, requiredOptions, "min", MIN_DEFAULT);
		validateQuestionOption(result, actualOptions, requiredOptions, "max", MAX_DEFAULT);
	}
	
	/**
	 * Checks an option the requirements give, or that the form leaves the option empty or at its
	 * default value when they don't.
	 */
	private static void validateQuestionOption(EvaluationResult result, JsonNode actualOptions, JsonNode requiredOptions,
	        String option, String defaultValue) {
		String messageKey = "training.form.error.question" + StringUtils.capitalize(option);
		String actual = actualOptions.path(option).asText();
		if (requiredOptions.has(option)) {
			String required = requiredOptions.path(option).asText();
			if (!required.equals(actual)) {
				result.addError(messageKey + "Mismatch", actual, required);
			}
		} else if (!actual.isEmpty() && !actual.equals(defaultValue)) {
			result.addError(messageKey + "ShouldBeEmpty", actual);
		}
	}
	
	private static void validateQuestionOptionsEmpty(EvaluationResult result, JsonNode actualOptions) {
		String rendering = actualOptions.path("rendering").asText();
		String concept = actualOptions.path("concept").asText();
		String min = actualOptions.path("min").asText();
		String max = actualOptions.path("max").asText();
		
		if (!rendering.isEmpty() || !concept.isEmpty() || (!min.isEmpty() && !min.equals(MIN_DEFAULT))
		        || (!max.isEmpty() && !max.equals(MAX_DEFAULT))) {
			result.addError("training.form.error.unexpectedQuestionOptionsFound");
		}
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
