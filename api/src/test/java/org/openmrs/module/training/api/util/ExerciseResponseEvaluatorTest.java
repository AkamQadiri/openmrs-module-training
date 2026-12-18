/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.training.api.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Locale;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.openmrs.Concept;
import org.openmrs.ConceptDescription;
import org.openmrs.ConceptName;
import org.openmrs.ConceptNumeric;
import org.openmrs.Form;
import org.openmrs.User;
import org.openmrs.api.ConceptNameType;
import org.openmrs.api.ConceptService;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.model.EvaluationResult;
import org.openmrs.module.training.model.Exercise;
import org.openmrs.module.training.model.ExerciseType;
import org.openmrs.test.jupiter.BaseModuleContextSensitiveTest;

public class ExerciseResponseEvaluatorTest extends BaseModuleContextSensitiveTest {
	
	@AfterEach
	public void resetLocale() {
		Context.setLocale(Locale.ENGLISH);
	}
	
	private static Exercise exercise(ExerciseType type, String content, String validation) {
		Exercise exercise = new Exercise();
		exercise.setExerciseType(type);
		exercise.setContent(content);
		exercise.setValidation(validation);
		return exercise;
	}
	
	private static boolean isCorrect(Exercise exercise, String response) {
		return ExerciseResponseEvaluator.evaluateResponse(exercise, response).isCorrect();
	}
	
	@Test
	public void evaluateResponse_shouldRejectAResponseThatIsNotJson() {
		Exercise exercise = exercise(ExerciseType.TRUE_FALSE, "{}", "{\"correctAnswer\":true}");
		EvaluationResult result = ExerciseResponseEvaluator.evaluateResponse(exercise, "not json");
		assertFalse(result.isCorrect());
	}
	
	@Test
	public void evaluateResponse_shouldGradeMultipleChoiceBySelectedOption() {
		Exercise exercise = exercise(ExerciseType.MULTIPLE_CHOICE, "{}", "{\"correctAnswer\":\"b\"}");
		assertTrue(isCorrect(exercise, "{\"selectedOption\":\"b\"}"));
		assertFalse(isCorrect(exercise, "{\"selectedOption\":\"a\"}"));
	}
	
	@Test
	public void evaluateResponse_shouldGradeTrueFalse() {
		Exercise exercise = exercise(ExerciseType.TRUE_FALSE, "{}", "{\"correctAnswer\":false}");
		assertTrue(isCorrect(exercise, "{\"answer\":false}"));
		assertFalse(isCorrect(exercise, "{\"answer\":true}"));
	}
	
	@Test
	public void evaluateResponse_shouldGradeFillInBlankIgnoringCaseAndSurroundingSpace() {
		Exercise exercise = exercise(ExerciseType.FILL_IN_BLANK, "{}",
		    "{\"correctAnswers\":{\"blank1\":\"Concept\",\"blank2\":\"Form\"}}");
		assertTrue(isCorrect(exercise, "{\"blank1\":\" concept \",\"blank2\":\"FORM\"}"));
		assertFalse(isCorrect(exercise, "{\"blank1\":\"concept\",\"blank2\":\"encounter\"}"));
		assertFalse(isCorrect(exercise, "{\"blank1\":\"concept\"}"));
	}
	
	@Test
	public void evaluateResponse_shouldAcceptFillInBlankAnswersInTheUsersLanguage() {
		Exercise exercise = exercise(ExerciseType.FILL_IN_BLANK, "{\"options\":[{\"en\":\"Form\",\"fr\":\"Formulaire\"}]}",
		    "{\"correctAnswers\":{\"blank1\":\"Form\"}}");
		Context.setLocale(Locale.FRENCH);
		assertTrue(isCorrect(exercise, "{\"blank1\":\"formulaire\"}"));
	}
	
	@Test
	public void evaluateResponse_shouldAcceptFillInBlankAnswersInTheUsersRegionalLanguage() {
		Exercise exercise = exercise(ExerciseType.FILL_IN_BLANK,
		    "{\"options\":[{\"en\":\"Form\",\"fr\":\"Formulaire\",\"fr-CA\":\"Formule\"}]}",
		    "{\"correctAnswers\":{\"blank1\":\"Form\"}}");
		Context.setLocale(Locale.CANADA_FRENCH);
		assertTrue(isCorrect(exercise, "{\"blank1\":\"formule\"}"));
	}
	
	@Test
	public void evaluateResponse_shouldAcceptFillInBlankAnswersInHebrew() {
		Exercise exercise = exercise(ExerciseType.FILL_IN_BLANK, "{\"options\":[{\"en\":\"Form\",\"he\":\"טופס\"}]}",
		    "{\"correctAnswers\":{\"blank1\":\"Form\"}}");
		Context.setLocale(new Locale("he", "IL"));
		assertTrue(isCorrect(exercise, "{\"blank1\":\"טופס\"}"));
	}
	
	@Test
	public void evaluateResponse_shouldGradeMatchingOnEveryPair() {
		Exercise exercise = exercise(ExerciseType.MATCHING, "{}", "{\"correctMatches\":{\"1\":\"a\",\"2\":\"b\"}}");
		assertTrue(isCorrect(exercise, "{\"1\":\"a\",\"2\":\"b\"}"));
		assertFalse(isCorrect(exercise, "{\"1\":\"b\",\"2\":\"a\"}"));
	}
	
	@Test
	public void evaluateResponse_shouldGradeOrderingOnTheFullSequence() {
		Exercise exercise = exercise(ExerciseType.ORDERING, "{}", "{\"correctOrder\":[\"x\",\"y\",\"z\"]}");
		assertTrue(isCorrect(exercise, "{\"order\":[\"x\",\"y\",\"z\"]}"));
		assertFalse(isCorrect(exercise, "{\"order\":[\"y\",\"x\",\"z\"]}"));
		assertFalse(isCorrect(exercise, "{\"order\":[\"x\",\"y\"]}"));
	}
	
	@Test
	public void evaluateResponse_shouldRejectAConceptCreationResponseWithoutAConcept() {
		Exercise exercise = exercise(ExerciseType.CONCEPT_CREATION, "{\"requirements\":{}}", null);
		assertFalse(isCorrect(exercise, "{}"));
		assertFalse(isCorrect(exercise, "{\"conceptUuid\":\"no-such-concept\"}"));
	}
	
	@Test
	public void evaluateResponse_shouldRejectAConceptCreatedBySomeoneElse() {
		Concept concept = saveConcept("Weight", Context.getUserService().getUser(501));
		Exercise exercise = exercise(ExerciseType.CONCEPT_CREATION, "{\"requirements\":{}}", null);
		assertFalse(isCorrect(exercise, "{\"conceptUuid\":\"" + concept.getUuid() + "\"}"));
	}
	
	@Test
	public void evaluateResponse_shouldAcceptAConceptThatMeetsTheRequirements() {
		Concept concept = saveConcept("Weight - " + Context.getAuthenticatedUser().getUsername(),
		    Context.getAuthenticatedUser());
		Exercise exercise = exercise(ExerciseType.CONCEPT_CREATION,
		    "{\"requirements\":{\"class\":\"Test\",\"datatype\":\"Text\",\"name\":{\"primary\":{\"en\":\"Weight\"}}}}",
		    null);
		
		EvaluationResult result = ExerciseResponseEvaluator.evaluateResponse(exercise,
		    "{\"conceptUuid\":\"" + concept.getUuid() + "\"}");
		
		assertTrue(result.isCorrect(), result.getErrors().toString());
	}
	
	@Test
	public void evaluateResponse_shouldReportEachUnmetConceptRequirement() {
		Concept concept = saveConcept("Height - " + Context.getAuthenticatedUser().getUsername(),
		    Context.getAuthenticatedUser());
		Exercise exercise = exercise(ExerciseType.CONCEPT_CREATION,
		    "{\"requirements\":{\"class\":\"Drug\",\"datatype\":\"Numeric\",\"name\":{\"primary\":{\"en\":\"Weight\"}}}}",
		    null);
		
		EvaluationResult result = ExerciseResponseEvaluator.evaluateResponse(exercise,
		    "{\"conceptUuid\":\"" + concept.getUuid() + "\"}");
		
		assertFalse(result.isCorrect());
		assertEquals(3, result.getErrors().size(), result.getErrors().toString());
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
		
		EvaluationResult result = ExerciseResponseEvaluator.evaluateResponse(exercise,
		    "{\"conceptUuid\":\"" + concept.getUuid() + "\"}");
		
		// The version and the description, since the empty synonyms and mappings match a concept that has none.
		assertEquals(2, result.getErrors().size(), result.getErrors().toString());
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
	public void evaluateResponse_shouldAcceptANumericConceptWithoutNumericPropertiesOrAnUnfinishedMapping() {
		ConceptService conceptService = Context.getConceptService();
		ConceptNumeric concept = new ConceptNumeric();
		ConceptName name = new ConceptName("Weight - " + Context.getAuthenticatedUser().getUsername(), Locale.ENGLISH);
		name.setConceptNameType(ConceptNameType.FULLY_SPECIFIED);
		concept.addName(name);
		concept.setConceptClass(conceptService.getConceptClassByName("Test"));
		concept.setDatatype(conceptService.getConceptDatatypeByName("Numeric"));
		concept = (ConceptNumeric) conceptService.saveConcept(concept);
		// An editor's new mapping row has a relationship before the author fills in its source and code.
		Exercise exercise = exercise(ExerciseType.CONCEPT_CREATION,
		    "{\"requirements\":{\"name\":{\"primary\":{\"en\":\"Weight\"}},"
		            + "\"mappings\":[{\"relationship\":\"SAME-AS\",\"source\":\"\",\"code\":\"\"}]}}",
		    null);
		
		EvaluationResult result = ExerciseResponseEvaluator.evaluateResponse(exercise,
		    "{\"conceptUuid\":\"" + concept.getUuid() + "\"}");
		
		assertTrue(result.isCorrect(), result.getErrors().toString());
	}
	
	@Test
	public void evaluateResponse_shouldRejectAFormCreationResponseWithoutAForm() {
		Exercise exercise = exercise(ExerciseType.FORM_CREATION, "{\"requirements\":{}}", null);
		assertFalse(isCorrect(exercise, "{}"));
		assertFalse(isCorrect(exercise, "{\"formUuid\":\"no-such-form\"}"));
	}
	
	@Test
	public void evaluateResponse_shouldRequireAFormToLackWhatARequirementLeavesEmpty() {
		Form form = new Form();
		form.setName("Vitals - " + Context.getAuthenticatedUser().getUsername());
		form.setVersion("1.0");
		form.setEncounterType(Context.getEncounterService().getEncounterType(1));
		form = Context.getFormService().saveForm(form);
		Exercise exercise = exercise(ExerciseType.FORM_CREATION,
		    "{\"requirements\":{\"name\":{\"en\":\"Vitals\"},\"version\":\"1.0\",\"encounterType\":\"\"}}", null);
		
		EvaluationResult result = ExerciseResponseEvaluator.evaluateResponse(exercise,
		    "{\"formUuid\":\"" + form.getUuid() + "\"}");
		
		assertEquals(1, result.getErrors().size(), result.getErrors().toString());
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
