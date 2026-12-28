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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.apache.commons.lang3.time.DateUtils;
import org.openmrs.module.training.api.util.TrainingJsonUtil;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.stream.Collectors;
import java.util.List;
import java.util.Date;
import java.util.Arrays;
import java.util.Collections;
import java.util.Locale;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.openmrs.Concept;
import org.openmrs.ConceptAnswer;
import org.openmrs.ConceptDescription;
import org.openmrs.ConceptName;
import org.openmrs.ConceptNumeric;
import org.openmrs.Form;
import org.openmrs.User;
import org.openmrs.api.ConceptNameType;
import org.openmrs.api.ConceptService;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.api.TrainingRuleException;
import org.openmrs.module.training.api.dao.TrainingExerciseDao;
import org.openmrs.module.training.api.validator.TrainingJsonSchemaValidator;
import org.openmrs.module.training.model.EvaluationResult;
import org.openmrs.module.training.model.Exercise;
import org.openmrs.module.training.model.ExerciseType;
import org.openmrs.test.jupiter.BaseModuleContextSensitiveTest;
import org.springframework.beans.factory.annotation.Autowired;

public class ExerciseResponseEvaluatorTest extends BaseModuleContextSensitiveTest {
	
	private static final String MULTIPLE_CHOICE = "{\"question\":{\"en\":\"Which?\"},"
	        + "\"options\":[{\"id\":\"a\",\"text\":{\"en\":\"A\"}},{\"id\":\"b\",\"text\":{\"en\":\"B\"}}]}";
	
	private static final String TRUE_FALSE = "{\"statement\":{\"en\":\"OpenMRS is open source.\"}}";
	
	private static final String MATCHING = "{\"instructions\":{\"en\":\"Match\"},"
	        + "\"leftItems\":[{\"id\":\"1\",\"text\":{\"en\":\"One\"}},{\"id\":\"2\",\"text\":{\"en\":\"Two\"}}],"
	        + "\"rightItems\":[{\"id\":\"a\",\"text\":{\"en\":\"A\"}},{\"id\":\"b\",\"text\":{\"en\":\"B\"}}]}";
	
	private static final String ORDERING = "{\"instructions\":{\"en\":\"Order\"},\"items\":["
	        + "{\"id\":\"1\",\"text\":{\"en\":\"One\"}},{\"id\":\"2\",\"text\":{\"en\":\"Two\"}},"
	        + "{\"id\":\"3\",\"text\":{\"en\":\"Three\"}}]}";
	
	/** A form named Vitals with nothing else but its version. */
	private static final String VITALS_FORM = "{\"requirements\":{\"name\":{\"en\":\"Vitals\"},"
	        + "\"description\":{\"en\":\"\"},\"version\":\"1.0\",\"encounterType\":\"\",\"pages\":[]}}";
	
	private static final String NO_SUCH_UUID = "00000000-0000-0000-0000-000000000000";
	
	/** Before everything the tests create. */
	private static final Date TASK_START = DateUtils.addDays(new Date(), -1);
	
	@Autowired
	private TrainingJsonSchemaValidator schemaValidator;
	
	@Autowired
	private TrainingExerciseDao dao;
	
	@AfterEach
	public void resetLocale() {
		Context.setLocale(Locale.ENGLISH);
	}
	
	/**
	 * Checks the content and validation against their schemas, as the exercise validator does on save.
	 */
	private Exercise exercise(ExerciseType type, String content, String validation) {
		schemaValidator.validateExerciseContent(content, type);
		if (type.isGradedByValidation()) {
			schemaValidator.validateExerciseValidation(validation, type);
		}
		Exercise exercise = new Exercise();
		exercise.setExerciseType(type);
		exercise.setContent(content);
		exercise.setValidation(validation);
		return exercise;
	}
	
	/**
	 * Checks the response against its schema, as submitting an attempt does.
	 */
	private EvaluationResult evaluate(Exercise exercise, String response) {
		schemaValidator.validateExerciseAttemptResponse(response, exercise.getExerciseType());
		return ExerciseResponseEvaluator.evaluateResponse(exercise, (ObjectNode) TrainingJsonUtil.parseJsonNode(response),
		    Context.getAuthenticatedUser(), TASK_START, Context.getLocale(), dao);
	}
	
	private static List<String> messages(EvaluationResult result) {
		return result.getErrors().stream().map(EvaluationResult.EvaluationError::toMessage).collect(Collectors.toList());
	}
	
	private boolean isCorrect(Exercise exercise, String response) {
		return evaluate(exercise, response).isCorrect();
	}
	
	@Test
	public void evaluateResponse_shouldGradeMultipleChoiceBySelectedOption() {
		Exercise exercise = exercise(ExerciseType.MULTIPLE_CHOICE, MULTIPLE_CHOICE, "{\"correctAnswers\":[\"b\"]}");
		assertTrue(isCorrect(exercise, "{\"selectedOptions\":[\"b\"]}"));
		assertFalse(isCorrect(exercise, "{\"selectedOptions\":[\"a\"]}"));
	}
	
	@Test
	public void evaluateResponse_shouldGradeTrueFalse() {
		Exercise exercise = exercise(ExerciseType.TRUE_FALSE, TRUE_FALSE, "{\"correctAnswer\":false}");
		assertTrue(isCorrect(exercise, "{\"answer\":false}"));
		assertFalse(isCorrect(exercise, "{\"answer\":true}"));
	}
	
	@Test
	public void evaluateResponse_shouldGradeFillInBlankIgnoringCaseAndSurroundingSpace() {
		Exercise exercise = exercise(ExerciseType.FILL_IN_BLANK,
		    "{\"text\":{\"en\":\"A ___ is filled in on a ___.\"},\"options\":[{\"en\":\"Concept\"},{\"en\":\"Form\"}]}",
		    "{\"correctAnswers\":{\"1\":\"Concept\",\"2\":\"Form\"}}");
		assertTrue(isCorrect(exercise, "{\"1\":\" concept \",\"2\":\"FORM\"}"));
		assertFalse(isCorrect(exercise, "{\"1\":\"concept\",\"2\":\"encounter\"}"));
		assertFalse(isCorrect(exercise, "{\"1\":\"concept\"}"));
	}
	
	@Test
	public void evaluateResponse_shouldGradeFillInBlankByTheEnglishTextOfTheOptionWhateverTheUsersLanguage() {
		Exercise exercise = exercise(ExerciseType.FILL_IN_BLANK,
		    "{\"text\":{\"en\":\"Fill in a ___.\"},\"options\":[{\"en\":\"Form\",\"fr\":\"Formulaire\"}]}",
		    "{\"correctAnswers\":{\"1\":\"Form\"}}");
		Context.setLocale(Locale.FRENCH);
		assertTrue(isCorrect(exercise, "{\"1\":\"Form\"}"));
		assertFalse(isCorrect(exercise, "{\"1\":\"Formulaire\"}"));
		
		Context.setLocale(new Locale("he", "IL"));
		assertTrue(isCorrect(exercise, "{\"1\":\"Form\"}"));
	}
	
	@Test
	public void evaluateResponse_shouldAcceptAFillInBlankAnswerWithAccentsAsCombiningMarks() {
		Exercise exercise = exercise(ExerciseType.FILL_IN_BLANK,
		    "{\"text\":{\"en\":\"Fill in a ___.\"},\"options\":[{\"en\":\"Ph\u1edf\"}]}",
		    "{\"correctAnswers\":{\"1\":\"Ph\u1edf\"}}");
		assertTrue(isCorrect(exercise, "{\"1\":\"Pho\u031b\u0309\"}"));
	}
	
	@Test
	public void evaluateResponse_shouldGradeMatchingOnEveryPair() {
		Exercise exercise = exercise(ExerciseType.MATCHING, MATCHING, "{\"correctMatches\":{\"1\":\"a\",\"2\":\"b\"}}");
		assertTrue(isCorrect(exercise, "{\"1\":\"a\",\"2\":\"b\"}"));
		assertFalse(isCorrect(exercise, "{\"1\":\"b\",\"2\":\"a\"}"));
	}
	
	@Test
	public void evaluateResponse_shouldGradeOrderingOnTheFullSequence() {
		Exercise exercise = exercise(ExerciseType.ORDERING, ORDERING, "{\"correctOrder\":[\"1\",\"2\",\"3\"]}");
		assertTrue(isCorrect(exercise, "{\"order\":[\"1\",\"2\",\"3\"]}"));
		assertFalse(isCorrect(exercise, "{\"order\":[\"2\",\"1\",\"3\"]}"));
		assertFalse(isCorrect(exercise, "{\"order\":[\"1\",\"2\"]}"));
	}
	
	@Test
	public void evaluateResponse_shouldSayHowManyAnswersAreWrongWithoutNamingThem() {
		Exercise matching = exercise(ExerciseType.MATCHING, MATCHING, "{\"correctMatches\":{\"1\":\"a\",\"2\":\"b\"}}");
		assertEquals(Collections.singletonList("Wrong matches: 2 of 2."),
		    messages(evaluate(matching, "{\"1\":\"b\",\"2\":\"a\"}")));
		
		Exercise ordering = exercise(ExerciseType.ORDERING, ORDERING, "{\"correctOrder\":[\"1\",\"2\",\"3\"]}");
		assertEquals(Collections.singletonList("Items in the wrong place: 2 of 3."),
		    messages(evaluate(ordering, "{\"order\":[\"2\",\"1\",\"3\"]}")));
		
		Exercise blanks = exercise(ExerciseType.FILL_IN_BLANK,
		    "{\"text\":{\"en\":\"A ___ is filled in on a ___.\"},\"options\":[{\"en\":\"Concept\"},{\"en\":\"Form\"}]}",
		    "{\"correctAnswers\":{\"1\":\"Concept\",\"2\":\"Form\"}}");
		assertEquals(Collections.singletonList("Wrong blanks: 1 of 2."),
		    messages(evaluate(blanks, "{\"1\":\"concept\",\"2\":\"encounter\"}")));
	}
	
	@Test
	public void evaluateResponse_shouldRefuseAConceptThatDoesNotExist() {
		Exercise exercise = exercise(ExerciseType.CONCEPT_CREATION, "{\"requirements\":{}}", null);
		assertThrows(TrainingRuleException.class, () -> evaluate(exercise, "{\"conceptUuid\":\"" + NO_SUCH_UUID + "\"}"));
	}
	
	@Test
	public void evaluateResponse_shouldRefuseAConceptCreatedBySomeoneElse() {
		Concept concept = saveConcept("Weight", Context.getUserService().getUser(501));
		Exercise exercise = exercise(ExerciseType.CONCEPT_CREATION, "{\"requirements\":{}}", null);
		assertThrows(TrainingRuleException.class,
		    () -> evaluate(exercise, "{\"conceptUuid\":\"" + concept.getUuid() + "\"}"));
	}
	
	@Test
	public void evaluateResponse_shouldAcceptAConceptThatMeetsTheRequirements() {
		Concept concept = saveConcept("Weight - " + Context.getAuthenticatedUser().getUsername(),
		    Context.getAuthenticatedUser());
		Exercise exercise = exercise(ExerciseType.CONCEPT_CREATION,
		    "{\"requirements\":{\"class\":\"Test\",\"datatype\":\"Text\",\"name\":{\"primary\":{\"en\":\"Weight\"}}}}",
		    null);
		
		EvaluationResult result = evaluate(exercise, "{\"conceptUuid\":\"" + concept.getUuid() + "\"}");
		
		assertTrue(result.isCorrect(), messages(result).toString());
	}
	
	@Test
	public void evaluateResponse_shouldExpectTheSystemIdOfAUserWithoutAUsername() {
		User student = Context.getAuthenticatedUser();
		student.setUsername("");
		Concept concept = saveConcept("Weight - " + student.getSystemId(), student);
		Exercise exercise = exercise(ExerciseType.CONCEPT_CREATION,
		    "{\"requirements\":{\"class\":\"Test\",\"datatype\":\"Text\",\"name\":{\"primary\":{\"en\":\"Weight\"}}}}",
		    null);
		
		EvaluationResult result = evaluate(exercise, "{\"conceptUuid\":\"" + concept.getUuid() + "\"}");
		
		assertTrue(result.isCorrect(), messages(result).toString());
	}
	
	@Test
	public void evaluateResponse_shouldReportEachUnmetConceptRequirement() {
		Concept concept = saveConcept("Height - " + Context.getAuthenticatedUser().getUsername(),
		    Context.getAuthenticatedUser());
		Exercise exercise = exercise(ExerciseType.CONCEPT_CREATION,
		    "{\"requirements\":{\"class\":\"Drug\",\"datatype\":\"Numeric\",\"name\":{\"primary\":{\"en\":\"Weight\"}}}}",
		    null);
		
		EvaluationResult result = evaluate(exercise, "{\"conceptUuid\":\"" + concept.getUuid() + "\"}");
		
		assertFalse(result.isCorrect());
		assertEquals(3, messages(result).size(), messages(result).toString());
	}
	
	@Test
	public void evaluateResponse_shouldRequireAConceptToLackWhatARequirementLeavesEmpty() {
		Concept concept = saveConcept("Weight - " + Context.getAuthenticatedUser().getUsername(),
		    Context.getAuthenticatedUser());
		concept.setVersion("2.0");
		concept.addDescription(new ConceptDescription("Body weight", Locale.ENGLISH));
		Exercise exercise = exercise(ExerciseType.CONCEPT_CREATION,
		    "{\"requirements\":{\"name\":{\"primary\":{\"en\":\"Weight\"},\"synonyms\":[]},\"version\":\"\","
		            + "\"description\":{\"en\":\"\"},\"mappings\":[]}}",
		    null);
		
		EvaluationResult result = evaluate(exercise, "{\"conceptUuid\":\"" + concept.getUuid() + "\"}");
		
		// The version and the description, since the empty synonyms and mappings match a concept that has none.
		assertEquals(2, messages(result).size(), messages(result).toString());
	}
	
	@Test
	public void evaluateResponse_shouldCompareConceptTextsWithoutCaseOrExtraSpaces() {
		Concept concept = saveConcept("weight - " + Context.getAuthenticatedUser().getUsername(),
		    Context.getAuthenticatedUser());
		ConceptName synonym = new ConceptName("body  mass ", Locale.ENGLISH);
		concept.addName(synonym);
		ConceptName shortName = new ConceptName("wt", Locale.ENGLISH);
		shortName.setConceptNameType(ConceptNameType.SHORT);
		concept.addName(shortName);
		concept.addDescription(new ConceptDescription(" The patient's weight. ", Locale.ENGLISH));
		Exercise exercise = exercise(ExerciseType.CONCEPT_CREATION,
		    "{\"requirements\":{\"name\":{\"primary\":{\"en\":\"Weight\"},\"shortName\":{\"en\":\"WT\"},"
		            + "\"synonyms\":[{\"en\":\"Body mass\"}]},\"description\":{\"en\":\"The patient's weight.\"}}}",
		    null);
		
		EvaluationResult result = evaluate(exercise, "{\"conceptUuid\":\"" + concept.getUuid() + "\"}");
		
		assertTrue(result.isCorrect(), messages(result).toString());
	}
	
	@Test
	public void evaluateResponse_shouldRejectAConceptWithoutTheRequiredVersion() {
		Concept concept = saveConcept("Weight - " + Context.getAuthenticatedUser().getUsername(),
		    Context.getAuthenticatedUser());
		Exercise exercise = exercise(ExerciseType.CONCEPT_CREATION,
		    "{\"requirements\":{\"name\":{\"primary\":{\"en\":\"Weight\"}},\"version\":\"1.0\"}}", null);
		
		assertFalse(isCorrect(exercise, "{\"conceptUuid\":\"" + concept.getUuid() + "\"}"));
	}
	
	@Test
	public void evaluateResponse_shouldReportASetMemberWithoutAConceptNameInTheUsersLanguage() {
		Concept concept = saveConcept("Vitals - " + Context.getAuthenticatedUser().getUsername(),
		    Context.getAuthenticatedUser());
		concept.setSet(true);
		Exercise exercise = exercise(ExerciseType.CONCEPT_CREATION,
		    "{\"requirements\":{\"isSet\":true,\"setMembers\":[{\"conceptName\":{\"en\":\"\",\"fr\":\"Poids\"}}]}}", null);
		
		EvaluationResult result = evaluate(exercise, "{\"conceptUuid\":\"" + concept.getUuid() + "\"}");
		
		assertEquals(Collections.singletonList("This task lists a set member without a name. Tell your instructor."),
		    messages(result));
	}
	
	@Test
	public void evaluateResponse_shouldReportACodedAnswerWithoutAConceptNameInTheUsersLanguage() {
		Concept concept = saveConcept("Smoker - " + Context.getAuthenticatedUser().getUsername(),
		    Context.getAuthenticatedUser());
		Exercise exercise = exercise(ExerciseType.CONCEPT_CREATION,
		    "{\"requirements\":{\"codedProperties\":[{\"conceptName\":{\"en\":\"\",\"fr\":\"Oui\"}}]}}", null);
		
		EvaluationResult result = evaluate(exercise, "{\"conceptUuid\":\"" + concept.getUuid() + "\"}");
		
		assertEquals(Collections.singletonList("This task lists an answer without a name. Tell your instructor."),
		    messages(result));
	}
	
	@Test
	public void evaluateResponse_shouldFindAnswersAndSetMembersByAnyOfTheirNames() {
		// The requirements name a concept in English, while the student's language has a name of its own.
		Concept answer = saveConcept("A positive", Context.getAuthenticatedUser());
		ConceptName spanish = new ConceptName("A Positivo", new Locale("es"));
		spanish.setConceptNameType(ConceptNameType.FULLY_SPECIFIED);
		answer.addName(spanish);
		answer.setPreferredName(spanish);
		Concept concept = saveConcept("Blood type - " + Context.getAuthenticatedUser().getUsername(),
		    Context.getAuthenticatedUser());
		concept.addAnswer(new ConceptAnswer(answer));
		concept.setSet(true);
		concept.addSetMember(answer);
		Exercise exercise = exercise(ExerciseType.CONCEPT_CREATION,
		    "{\"requirements\":{\"isSet\":true," + "\"setMembers\":[{\"conceptName\":{\"en\":\"A positive\"}}],"
		            + "\"codedProperties\":[{\"conceptName\":{\"en\":\"A positive\"}}]}}",
		    null);
		
		Context.setLocale(new Locale("es"));
		EvaluationResult result = evaluate(exercise, "{\"conceptUuid\":\"" + concept.getUuid() + "\"}");
		
		assertEquals(Collections.emptyList(), messages(result));
	}
	
	@Test
	public void evaluateResponse_shouldNotFindAConceptByANameTheDictionaryDoesNotShow() {
		// The dictionary keeps only the name it shows to one concept, so another may have the same fully specified name.
		Concept lookalike = saveConcept("A positive", Context.getAuthenticatedUser());
		lookalike.setPreferredName(new ConceptName("Foo", Locale.ENGLISH));
		Concept concept = saveConcept("Blood type - " + Context.getAuthenticatedUser().getUsername(),
		    Context.getAuthenticatedUser());
		concept.addAnswer(new ConceptAnswer(lookalike));
		Exercise exercise = exercise(ExerciseType.CONCEPT_CREATION,
		    "{\"requirements\":{\"codedProperties\":[{\"conceptName\":{\"en\":\"A positive\"}}]}}", null);
		
		EvaluationResult result = evaluate(exercise, "{\"conceptUuid\":\"" + concept.getUuid() + "\"}");
		
		assertEquals(1, messages(result).size(), messages(result).toString());
	}
	
	@Test
	public void evaluateResponse_shouldNotFindARetiredConcept() {
		// The dictionary lets a retired concept have the name another concept shows.
		Concept lookalike = saveConcept("A positive", Context.getAuthenticatedUser());
		lookalike.setRetired(true);
		Concept concept = saveConcept("Blood type - " + Context.getAuthenticatedUser().getUsername(),
		    Context.getAuthenticatedUser());
		concept.addAnswer(new ConceptAnswer(lookalike));
		Exercise exercise = exercise(ExerciseType.CONCEPT_CREATION,
		    "{\"requirements\":{\"codedProperties\":[{\"conceptName\":{\"en\":\"A positive\"}}]}}", null);
		
		EvaluationResult result = evaluate(exercise, "{\"conceptUuid\":\"" + concept.getUuid() + "\"}");
		
		assertEquals(1, messages(result).size(), messages(result).toString());
	}
	
	@Test
	public void evaluateResponse_shouldNotLetOneConceptStandForSeveralRequiredAnswersOrSetMembers() {
		Concept answer = saveConcept("A positive", Context.getAuthenticatedUser());
		answer.addName(preferredName("A négatif", Locale.FRENCH));
		Concept concept = saveConcept("Blood type - " + Context.getAuthenticatedUser().getUsername(),
		    Context.getAuthenticatedUser());
		concept.addAnswer(new ConceptAnswer(answer));
		concept.setSet(true);
		concept.addSetMember(answer);
		String bothNames = "[{\"conceptName\":{\"en\":\"A positive\"}},"
		        + "{\"conceptName\":{\"en\":\"A negative\",\"fr\":\"A négatif\"}}]";
		Exercise exercise = exercise(ExerciseType.CONCEPT_CREATION, "{\"requirements\":{\"isSet\":true," + "\"setMembers\":"
		        + bothNames + ",\"codedProperties\":" + bothNames + "}}",
		    null);
		
		EvaluationResult result = evaluate(exercise, "{\"conceptUuid\":\"" + concept.getUuid() + "\"}");
		
		assertEquals(2, messages(result).size(), messages(result).toString());
		assertTrue(messages(result).stream().allMatch(error -> error.contains("A negative")), messages(result).toString());
	}
	
	@Test
	public void evaluateResponse_shouldFindSetMembersWhateverTheirOrder() {
		// The first member also has the name the first requirement asks for, but only the second has it alone.
		Concept disorder = saveConcept("Hypertensive disorder", Context.getAuthenticatedUser());
		disorder.addName(preferredName("Hypertension", Locale.UK));
		Concept hypertension = saveConcept("Hypertension", Context.getAuthenticatedUser());
		Concept concept = saveConcept("Findings - " + Context.getAuthenticatedUser().getUsername(),
		    Context.getAuthenticatedUser());
		concept.setSet(true);
		concept.addSetMember(disorder);
		concept.addSetMember(hypertension);
		Exercise exercise = exercise(ExerciseType.CONCEPT_CREATION,
		    "{\"requirements\":{\"isSet\":true,\"setMembers\":[{\"conceptName\":{\"en\":\"Hypertension\"}},"
		            + "{\"conceptName\":{\"en\":\"Hypertensive disorder\"}}]}}",
		    null);
		
		EvaluationResult result = evaluate(exercise, "{\"conceptUuid\":\"" + concept.getUuid() + "\"}");
		
		assertEquals(Collections.emptyList(), messages(result));
	}
	
	@Test
	public void evaluateResponse_shouldNotFindAConceptByItsNameInAnotherLanguage() {
		// In French, "Hypertension" names this concept, while in English it names another.
		Concept disorder = saveConcept("Hypertensive disorder", Context.getAuthenticatedUser());
		disorder.addName(preferredName("Hypertension", Locale.FRENCH));
		Concept concept = saveConcept("Diagnosis - " + Context.getAuthenticatedUser().getUsername(),
		    Context.getAuthenticatedUser());
		concept.addAnswer(new ConceptAnswer(disorder));
		Exercise exercise = exercise(ExerciseType.CONCEPT_CREATION,
		    "{\"requirements\":{\"codedProperties\":[{\"conceptName\":{\"en\":\"Hypertension\"}}]}}", null);
		
		EvaluationResult result = evaluate(exercise, "{\"conceptUuid\":\"" + concept.getUuid() + "\"}");
		
		assertEquals(1, messages(result).size(), messages(result).toString());
	}
	
	@Test
	public void evaluateResponse_shouldAcceptANumericConceptWithoutNumericPropertiesOrAnUnfinishedMapping() {
		ConceptNumeric concept = saveNumericConcept("Weight - " + Context.getAuthenticatedUser().getUsername());
		// An editor's new mapping row has a relationship before the author fills in its source and code.
		Exercise exercise = exercise(ExerciseType.CONCEPT_CREATION,
		    "{\"requirements\":{\"name\":{\"primary\":{\"en\":\"Weight\"}},"
		            + "\"mappings\":[{\"relationship\":\"SAME-AS\",\"source\":\"\",\"code\":\"\"}]}}",
		    null);
		
		EvaluationResult result = evaluate(exercise, "{\"conceptUuid\":\"" + concept.getUuid() + "\"}");
		
		assertTrue(result.isCorrect(), messages(result).toString());
	}
	
	@Test
	public void evaluateResponse_shouldRefuseAFormThatDoesNotExist() {
		Exercise exercise = exercise(ExerciseType.FORM_CREATION, "{\"requirements\":{\"name\":{\"en\":\"Vitals\"},"
		        + "\"description\":{\"en\":\"\"},\"version\":\"1.0\",\"encounterType\":\"\",\"pages\":[]}}",
		    null);
		assertThrows(TrainingRuleException.class, () -> evaluate(exercise, "{\"formUuid\":\"" + NO_SUCH_UUID + "\"}"));
	}
	
	@Test
	public void evaluateResponse_shouldRequireAFormToLackWhatARequirementLeavesEmpty() {
		Form form = new Form();
		form.setName("Vitals - " + Context.getAuthenticatedUser().getUsername());
		form.setVersion("1.0");
		form.setEncounterType(Context.getEncounterService().getEncounterType(1));
		form = Context.getFormService().saveForm(form);
		Exercise exercise = exercise(ExerciseType.FORM_CREATION,
		    "{\"requirements\":{\"name\":{\"en\":\"Vitals\"},\"description\":{\"en\":\"\"},\"version\":\"1.0\","
		            + "\"encounterType\":\"\",\"pages\":[]}}",
		    null);
		
		EvaluationResult result = evaluate(exercise, "{\"formUuid\":\"" + form.getUuid() + "\"}");
		
		assertEquals(1, messages(result).size(), messages(result).toString());
	}
	
	@Test
	public void evaluateResponse_shouldFindTheConceptByTheRequiredNameWhenTheResponseHasNoUuid() {
		saveConcept("Weight - " + Context.getAuthenticatedUser().getUsername(), Context.getAuthenticatedUser());
		Exercise exercise = exercise(ExerciseType.CONCEPT_CREATION,
		    "{\"requirements\":{\"class\":\"Test\",\"datatype\":\"Text\",\"name\":{\"primary\":{\"en\":\"Weight\"}}}}",
		    null);
		
		EvaluationResult result = evaluate(exercise, "{}");
		
		assertTrue(result.isCorrect(), messages(result).toString());
	}
	
	@Test
	public void evaluateResponse_shouldNameTheRequiredConceptNameWhenNoConceptHasIt() {
		saveConcept("Weight - " + Context.getUserService().getUser(501).getUsername(),
		    Context.getUserService().getUser(501));
		saveConcept("Height - " + Context.getAuthenticatedUser().getUsername(), Context.getAuthenticatedUser());
		Exercise exercise = exercise(ExerciseType.CONCEPT_CREATION,
		    "{\"requirements\":{\"name\":{\"primary\":{\"en\":\"Weight\"}}}}", null);
		
		TrainingRuleException refusal = assertThrows(TrainingRuleException.class, () -> evaluate(exercise, "{}"));
		
		String name = "Weight - " + Context.getAuthenticatedUser().getUsername();
		assertEquals("None of your concepts has the fully specified name \"" + name + "\". Give your concept this name.",
		    refusal.getMessage());
	}
	
	@Test
	public void evaluateResponse_shouldAskForTheUuidOfAConceptWhenSeveralHaveTheRequiredName() {
		String name = "Weight - " + Context.getAuthenticatedUser().getUsername();
		saveConcept(name, Context.getAuthenticatedUser());
		Concept french = saveConcept("Poids", Context.getAuthenticatedUser());
		ConceptName frenchName = new ConceptName(name, Locale.FRENCH);
		french.addName(frenchName);
		french.setFullySpecifiedName(frenchName);
		Exercise exercise = exercise(ExerciseType.CONCEPT_CREATION,
		    "{\"requirements\":{\"name\":{\"primary\":{\"en\":\"Weight\"}}}}", null);
		
		TrainingRuleException refusal = assertThrows(TrainingRuleException.class, () -> evaluate(exercise, "{}"));
		
		assertTrue(refusal.getMessage().startsWith("Several of your concepts"), refusal.getMessage());
	}
	
	@Test
	public void evaluateResponse_shouldFindTheFormByTheRequiredNameWhenTheResponseHasNoUuid() {
		saveForm("Vitals - " + Context.getAuthenticatedUser().getUsername());
		Exercise exercise = exercise(ExerciseType.FORM_CREATION, VITALS_FORM, null);
		
		EvaluationResult result = evaluate(exercise, "{}");
		
		assertTrue(result.isCorrect(), messages(result).toString());
	}
	
	@Test
	public void evaluateResponse_shouldNameTheRequiredFormNameWhenNoFormHasIt() {
		saveForm("Vital signs - " + Context.getAuthenticatedUser().getUsername());
		Exercise exercise = exercise(ExerciseType.FORM_CREATION, VITALS_FORM, null);
		
		TrainingRuleException refusal = assertThrows(TrainingRuleException.class, () -> evaluate(exercise, "{}"));
		
		assertEquals("None of your forms is named \"Vitals - " + Context.getAuthenticatedUser().getUsername()
		        + "\". Give your form this name.",
		    refusal.getMessage());
	}
	
	@Test
	public void evaluateResponse_shouldGradeTheFormWhoseUuidTheResponseGives() {
		Form form = saveForm("Vitals - " + Context.getAuthenticatedUser().getUsername());
		saveForm("Vitals - " + Context.getAuthenticatedUser().getUsername());
		Exercise exercise = exercise(ExerciseType.FORM_CREATION, VITALS_FORM, null);
		
		assertTrue(isCorrect(exercise, "{\"formUuid\":\"" + form.getUuid() + "\"}"));
		assertThrows(TrainingRuleException.class, () -> evaluate(exercise, "{}"));
	}
	
	@Test
	public void validateQuestionOptions_shouldCompareLimitsAsNumbers() throws Exception {
		ObjectMapper mapper = new ObjectMapper();
		EvaluationResult result = new EvaluationResult();
		
		ExerciseResponseEvaluator.validateQuestionOptions(result,
		    mapper.readTree("{\"questionOptions\":{\"min\":\"35.0\",\"max\":\"*\"}}"),
		    mapper.readTree("{\"min\":\"35\",\"max\":\"43\"}"), "temperature");
		
		assertEquals(
		    Collections.singletonList("The task asks for the max 43 for the question \"temperature\", but yours has *."),
		    messages(result));
	}
	
	@Test
	public void validateQuestionOptions_shouldSayWhichRequiredOptionsTheQuestionHasNot() throws Exception {
		ObjectMapper mapper = new ObjectMapper();
		Concept weight = Context.getConceptService().getConcept(5089);
		EvaluationResult result = new EvaluationResult();
		
		ExerciseResponseEvaluator.validateQuestionOptions(result, mapper.readTree("{\"questionOptions\":{\"min\":\"\"}}"),
		    mapper.readTree("{\"rendering\":\"number\",\"concept\":{\"id\":\"" + weight.getUuid()
		            + "\"},\"min\":\"0\",\"max\":\"250\"}"),
		    "weight");
		
		assertEquals(
		    Arrays.asList("The task asks for the rendering type number for the question \"weight\", but yours has none.",
		        "The task asks for the concept \"" + weight.getName().getName() + "\" (" + weight.getUuid()
		                + ") for the question \"weight\", but yours has none.",
		        "The task asks for the min 0 for the question \"weight\", but yours has none.",
		        "The task asks for the max 250 for the question \"weight\", but yours has none."),
		    messages(result));
	}
	
	@Test
	public void validateQuestionOptions_shouldTakeAUuidAndAMappingOfTheSameConceptAsEqual() throws Exception {
		ObjectMapper mapper = new ObjectMapper();
		String uuid = Context.getConceptService().getConcept(5089).getUuid();
		String mapping = "SSTRM:WGT234";
		String[][] conceptsAndErrors = { { mapping, uuid, "0" }, { uuid, mapping, "0" }, { mapping, "SSTRM:CD41003", "1" },
		        { "SSTRM:unknown", uuid, "1" }, { "WGT234", uuid, "1" } };
		for (String[] row : conceptsAndErrors) {
			EvaluationResult result = new EvaluationResult();
			ExerciseResponseEvaluator.validateQuestionOptions(result,
			    mapper.readTree("{\"questionOptions\":{\"concept\":\"" + row[1] + "\"}}"),
			    mapper.readTree("{\"concept\":{\"id\":\"" + row[0] + "\"}}"), "weight");
			
			assertEquals(Integer.parseInt(row[2]), messages(result).size(), row[0] + " and " + row[1]);
		}
	}
	
	@Test
	public void validateQuestionOptions_shouldFindARetiredConceptByItsMappingAsByItsUuid() throws Exception {
		ObjectMapper mapper = new ObjectMapper();
		Concept weight = Context.getConceptService().getConcept(5089);
		Context.getConceptService().retireConcept(weight, "Replaced");
		EvaluationResult result = new EvaluationResult();
		
		ExerciseResponseEvaluator.validateQuestionOptions(result,
		    mapper.readTree("{\"questionOptions\":{\"concept\":\"SSTRM:WGT234\"}}"),
		    mapper.readTree("{\"concept\":{\"id\":\"" + weight.getUuid() + "\"}}"), "weight");
		
		assertEquals(Collections.emptyList(), messages(result));
	}
	
	@Test
	public void validateQuestionOptions_shouldFindARequiredConceptWhoseUuidWasPastedWithSpaces() throws Exception {
		ObjectMapper mapper = new ObjectMapper();
		String weight = Context.getConceptService().getConcept(5089).getUuid();
		EvaluationResult result = new EvaluationResult();
		
		ExerciseResponseEvaluator.validateQuestionOptions(result,
		    mapper.readTree("{\"questionOptions\":{\"concept\":\"" + weight + "\"}}"),
		    mapper.readTree("{\"concept\":{\"id\":\" " + weight + "\"}}"), "weight");
		
		assertEquals(Collections.emptyList(), messages(result));
	}
	
	@Test
	public void validateQuestionOptions_shouldRefuseAConceptWhoseNamesAreAllVoided() throws Exception {
		ObjectMapper mapper = new ObjectMapper();
		Concept weight = Context.getConceptService().getConcept(5089);
		weight.getNames().forEach(name -> name.setVoided(true));
		EvaluationResult result = new EvaluationResult();
		
		ExerciseResponseEvaluator.validateQuestionOptions(result,
		    mapper.readTree("{\"questionOptions\":{\"concept\":\"" + weight.getUuid() + "\"}}"),
		    mapper.readTree("{\"concept\":{\"id\":\"SSTRM:CD41003\"}}"), "weight");
		
		assertEquals(1, messages(result).size());
	}
	
	@Test
	public void validateSectionProperties_shouldTakeAnExpandedFlagLeftOutAsNotExpanded() throws Exception {
		ObjectMapper mapper = new ObjectMapper();
		EvaluationResult result = new EvaluationResult();
		
		ExerciseResponseEvaluator.validateSectionProperties(result, mapper.readTree("{}"),
		    mapper.readTree("{\"isExpanded\":false}"), "Vitals");
		ExerciseResponseEvaluator.validateSectionProperties(result, mapper.readTree("{\"isExpanded\":\"false\"}"),
		    mapper.readTree("{}"), "Vitals");
		assertEquals(Collections.emptyList(), messages(result));
		
		ExerciseResponseEvaluator.validateSectionProperties(result, mapper.readTree("{\"isExpanded\":\"true\"}"),
		    mapper.readTree("{\"isExpanded\":false}"), "Vitals");
		assertEquals(
		    Collections.singletonList("The task asks for the section \"Vitals\" not to be kept expanded, but yours is."),
		    messages(result));
	}
	
	@Test
	public void getCorrectAnswer_shouldGiveTheAnswerInTheShapeOfAResponse() {
		assertEquals("{\"selectedOptions\":[\"b\"]}", ExerciseResponseEvaluator
		        .getCorrectAnswer(exercise(ExerciseType.MULTIPLE_CHOICE, MULTIPLE_CHOICE, "{\"correctAnswers\":[\"b\"]}")));
		assertEquals("{\"answer\":false}", ExerciseResponseEvaluator
		        .getCorrectAnswer(exercise(ExerciseType.TRUE_FALSE, TRUE_FALSE, "{\"correctAnswer\":false}")));
		assertEquals("{\"1\":\"b\",\"2\":\"a\"}", ExerciseResponseEvaluator.getCorrectAnswer(
		    exercise(ExerciseType.MATCHING, MATCHING, "{\"correctMatches\":{\"1\":\"b\",\"2\":\"a\"}}")));
		assertEquals("{\"order\":[\"2\",\"1\",\"3\"]}", ExerciseResponseEvaluator
		        .getCorrectAnswer(exercise(ExerciseType.ORDERING, ORDERING, "{\"correctOrder\":[\"2\",\"1\",\"3\"]}")));
		assertNull(ExerciseResponseEvaluator
		        .getCorrectAnswer(exercise(ExerciseType.CONCEPT_CREATION, "{\"requirements\":{}}", null)));
	}
	
	@Test
	public void getCorrectAnswer_shouldGiveFillInBlankAnswersInEnglish() {
		Exercise exercise = exercise(ExerciseType.FILL_IN_BLANK,
		    "{\"text\":{\"en\":\"Fill in a ___ and a ___.\"},\"options\":[{\"en\":\"Form\",\"fr\":\"Formulaire\"},"
		            + "{\"en\":\"Concept\"}]}",
		    "{\"correctAnswers\":{\"1\":\"Form\",\"2\":\"Concept\"}}");
		Context.setLocale(Locale.FRENCH);
		assertEquals("{\"1\":\"Form\",\"2\":\"Concept\"}", ExerciseResponseEvaluator.getCorrectAnswer(exercise));
	}
	
	@Test
	public void evaluateResponse_shouldCompareConceptNamesWithAccentsAsCombiningMarks() {
		// "Phở" typed as o, a horn and a hook above, as some keyboards type Vietnamese.
		Concept concept = saveConcept("Pho\u031b\u0309 - " + Context.getAuthenticatedUser().getUsername(),
		    Context.getAuthenticatedUser());
		Exercise exercise = exercise(ExerciseType.CONCEPT_CREATION,
		    "{\"requirements\":{\"name\":{\"primary\":{\"en\":\"Ph\u1edf\"}}}}", null);
		
		EvaluationResult result = evaluate(exercise, "{\"conceptUuid\":\"" + concept.getUuid() + "\"}");
		
		assertTrue(result.isCorrect(), messages(result).toString());
	}
	
	@Test
	public void evaluateResponse_shouldFindAConceptByARequiredNameWithAccentsAsCombiningMarks() {
		saveConcept("Ph\u1edf - " + Context.getAuthenticatedUser().getUsername(), Context.getAuthenticatedUser());
		Exercise exercise = exercise(ExerciseType.CONCEPT_CREATION,
		    "{\"requirements\":{\"name\":{\"primary\":{\"en\":\"Pho\u031b\u0309\"}}}}", null);
		
		EvaluationResult result = evaluate(exercise, "{}");
		
		assertTrue(result.isCorrect(), messages(result).toString());
	}
	
	@Test
	public void evaluateResponse_shouldWordAYesOrNoRequirementInTheUsersLanguage() {
		Concept concept = saveConcept("Vitals - " + Context.getAuthenticatedUser().getUsername(),
		    Context.getAuthenticatedUser());
		Exercise exercise = exercise(ExerciseType.CONCEPT_CREATION,
		    "{\"requirements\":{\"name\":{\"primary\":{\"en\":\"Vitals\"}},\"isSet\":true}}", null);
		Context.setLocale(Locale.FRENCH);
		
		EvaluationResult result = evaluate(exercise, "{\"conceptUuid\":\"" + concept.getUuid() + "\"}");
		
		assertEquals(Collections.singletonList("L'exercice demande un ensemble, mais votre concept n'en est pas un."),
		    messages(result));
	}
	
	@Test
	public void evaluateResponse_shouldSayThatAValueIsEmptyRatherThanNull() {
		Concept concept = saveConcept("Weight - " + Context.getAuthenticatedUser().getUsername(),
		    Context.getAuthenticatedUser());
		Exercise exercise = exercise(ExerciseType.CONCEPT_CREATION,
		    "{\"requirements\":{\"name\":{\"primary\":{\"en\":\"Weight\"}},\"version\":\"1.0\"}}", null);
		
		EvaluationResult result = evaluate(exercise, "{\"conceptUuid\":\"" + concept.getUuid() + "\"}");
		
		assertEquals(Collections.singletonList("The task asks for the version 1.0, but your concept has none."),
		    messages(result));
	}
	
	@Test
	public void evaluateResponse_shouldShowEveryDecimalOfANumericValueInTheUsersLocale() {
		ConceptNumeric concept = saveNumericConcept("Dose - " + Context.getAuthenticatedUser().getUsername());
		concept.setHiAbsolute(0.0004);
		Exercise exercise = exercise(ExerciseType.CONCEPT_CREATION,
		    "{\"requirements\":{\"name\":{\"primary\":{\"en\":\"Dose\"}},"
		            + "\"numericProperties\":{\"hiAbsolute\":0.00045,\"lowAbsolute\":0.0001}}}",
		    null);
		String response = "{\"conceptUuid\":\"" + concept.getUuid() + "\"}";
		
		assertEquals(
		    Arrays.asList("The task asks for the absolute high 0.00045, but your concept has 0.0004.",
		        "The task asks for the absolute low 0.0001, but your concept has none."),
		    messages(evaluate(exercise, response)));
		
		Context.setLocale(Locale.FRENCH);
		assertEquals(
		    Arrays.asList("L'exercice demande un haut absolu de 0,00045, mais votre concept a 0,0004.",
		        "L'exercice demande un bas absolu de 0,0001, mais votre concept n'en a aucun."),
		    messages(evaluate(exercise, response)));
	}
	
	private ConceptNumeric saveNumericConcept(String fullySpecifiedName) {
		ConceptService conceptService = Context.getConceptService();
		ConceptNumeric concept = new ConceptNumeric();
		ConceptName name = new ConceptName(fullySpecifiedName, Locale.ENGLISH);
		name.setConceptNameType(ConceptNameType.FULLY_SPECIFIED);
		concept.addName(name);
		concept.setConceptClass(conceptService.getConceptClassByName("Test"));
		concept.setDatatype(conceptService.getConceptDatatypeByName("Numeric"));
		return (ConceptNumeric) conceptService.saveConcept(concept);
	}
	
	private static Form saveForm(String name) {
		Form form = new Form();
		form.setName(name);
		form.setVersion("1.0");
		return Context.getFormService().saveForm(form);
	}
	
	private static ConceptName preferredName(String text, Locale locale) {
		ConceptName name = new ConceptName(text, locale);
		name.setConceptNameType(ConceptNameType.FULLY_SPECIFIED);
		name.setLocalePreferred(true);
		return name;
	}
	
	private Concept saveConcept(String fullySpecifiedName, User creator) {
		ConceptService conceptService = Context.getConceptService();
		Concept concept = new Concept();
		ConceptName name = new ConceptName(fullySpecifiedName, Locale.ENGLISH);
		name.setConceptNameType(ConceptNameType.FULLY_SPECIFIED);
		concept.addName(name);
		concept.setConceptClass(conceptService.getConceptClassByName("Test"));
		concept.setDatatype(conceptService.getConceptDatatypeByName("Text"));
		concept = conceptService.saveConcept(concept);
		concept.setCreator(creator);
		return concept;
	}
}
