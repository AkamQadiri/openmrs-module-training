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

import java.math.BigDecimal;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Collectors;

import org.openmrs.Allergy;
import org.openmrs.Auditable;
import org.openmrs.Concept;
import org.openmrs.Condition;
import org.openmrs.ConditionClinicalStatus;
import org.openmrs.Obs;
import org.openmrs.Patient;
import org.openmrs.User;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.api.TrainingRuleException;
import org.openmrs.module.training.api.dao.TrainingExerciseDao;
import org.openmrs.module.training.api.util.TrainingJsonUtil;
import org.openmrs.module.training.model.EvaluationResult;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Grades a clinic task against the patient the student registered and what the student recorded for
 * the patient. What another user recorded does not count.
 */
final class ClinicTaskEvaluator {
	
	private ClinicTaskEvaluator() {
	}
	
	/**
	 * @see ExerciseResponseEvaluator#evaluateResponse
	 */
	static void evaluate(EvaluationResult result, ObjectNode response, JsonNode content, User student, Date since,
	        Locale locale, TrainingExerciseDao dao) {
		JsonNode requirements = content.path("requirements");
		List<String> userLocales = TrainingJsonUtil.localeKeys(locale);
		Patient patient = findPatient(response, requirements.path("patient"), student, since, dao);
		
		checkPatient(result, patient, requirements.path("patient"));
		if (requirements.has("visitType")) {
			checkVisit(result, patient, requirements.get("visitType").asText(), student);
		}
		for (JsonNode observation : requirements.path("observations")) {
			checkObservation(result, patient, observation, student, userLocales);
		}
		if (requirements.path("allergies").size() > 0) {
			List<Allergy> allergies = recordedBy(student, Context.getPatientService().getAllergies(patient));
			for (JsonNode allergy : requirements.get("allergies")) {
				checkAllergy(result, allergies, allergy, userLocales);
			}
		}
		if (requirements.path("conditions").size() > 0) {
			List<Condition> conditions = recordedBy(student, Context.getConditionService().getAllConditions(patient));
			for (JsonNode condition : requirements.get("conditions")) {
				checkCondition(result, conditions, condition, userLocales);
			}
		}
	}
	
	/**
	 * Finding no patient is not a wrong answer, so the student can check again once they have
	 * registered the patient. Of several patients with the name, the one registered last counts, so
	 * that a student who made a mistake can start over.
	 * 
	 * @throws TrainingRuleException if there is no patient of the student's
	 */
	private static Patient findPatient(ObjectNode response, JsonNode required, User student, Date since,
	        TrainingExerciseDao dao) {
		String givenName = required.path("givenName").asText();
		String familyName = required.path("familyName").asText();
		Optional<Patient> patient;
		if (response.has("patientUuid")) {
			// Graded again.
			patient = Optional
			        .ofNullable(Context.getPatientService().getPatientByUuid(response.get("patientUuid").asText()));
		} else {
			patient = dao.getPatientsByCreator(student, since).stream()
			        .filter(found -> ExerciseResponseEvaluator.sameText(givenName, found.getGivenName())
			                && ExerciseResponseEvaluator.sameText(familyName, found.getFamilyName()))
			        .findFirst();
		}
		if (!patient.isPresent()) {
			throw new TrainingRuleException("training.clinic.error.patientNotFound", givenName + " " + familyName);
		}
		response.put("patientUuid", patient.get().getUuid());
		return patient.get();
	}
	
	private static void checkPatient(EvaluationResult result, Patient patient, JsonNode required) {
		if (required.has("gender") && !required.get("gender").asText().equals(patient.getGender())) {
			result.addError("training.clinic.error.genderMismatch");
		}
		if (required.has("birthdate")) {
			String birthdate = patient.getBirthdate() == null ? null
			        : new java.sql.Date(patient.getBirthdate().getTime()).toLocalDate().toString();
			if (!required.get("birthdate").asText().equals(birthdate)) {
				result.addError("training.clinic.error.birthdateMismatch");
			}
		}
	}
	
	private static void checkVisit(EvaluationResult result, Patient patient, String visitType, User student) {
		boolean started = recordedBy(student, Context.getVisitService().getVisitsByPatient(patient, true, false)).stream()
		        .anyMatch(visit -> ExerciseResponseEvaluator.sameText(visitType, visit.getVisitType().getName()));
		if (!started) {
			result.addError("training.clinic.error.visitMissing", visitType);
		}
	}
	
	private static void checkObservation(EvaluationResult result, Patient patient, JsonNode required, User student,
	        List<String> userLocales) {
		String name = conceptName(required.path("concept"), userLocales);
		Concept concept = Context.getConceptService().getConceptByUuid(required.path("concept").path("id").asText());
		List<Obs> recorded = concept == null ? Collections.emptyList()
		        : recordedBy(student, Context.getObsService().getObservationsByPersonAndConcept(patient, concept));
		if (recorded.isEmpty()) {
			result.addError("training.clinic.error.observationMissing", name);
			return;
		}
		boolean matches = recorded.stream()
		        .anyMatch(obs -> required.has("answer") ? isConcept(required.get("answer"), obs.getValueCoded())
		                : hasValue(obs, required.path("value").asText()));
		if (!matches) {
			Obs last = recorded.stream().max(Comparator.comparing(Obs::getDateCreated)).get();
			String requiredValue = required.has("answer") ? conceptName(required.get("answer"), userLocales)
			        : required.path("value").asText();
			result.addError("training.clinic.error.observationMismatch", name, shownValue(last), requiredValue);
		}
	}
	
	private static boolean hasValue(Obs obs, String value) {
		if (obs.getValueNumeric() != null) {
			try {
				// Takes the digits of any script, which an author may enter.
				return new BigDecimal(value.trim()).compareTo(BigDecimal.valueOf(obs.getValueNumeric())) == 0;
			}
			catch (NumberFormatException e) {
				return false;
			}
		}
		return ExerciseResponseEvaluator.sameText(value, obs.getValueText());
	}
	
	private static String shownValue(Obs obs) {
		if (obs.getValueNumeric() != null) {
			return ExerciseResponseEvaluator.formatDecimal(obs.getValueNumeric());
		}
		return obs.getValueAsString(Context.getLocale());
	}
	
	private static void checkAllergy(EvaluationResult result, List<Allergy> allergies, JsonNode required,
	        List<String> userLocales) {
		String name = conceptName(required.path("concept"), userLocales);
		Optional<Allergy> allergy = allergies.stream()
		        .filter(recorded -> isConcept(required.path("concept"), recorded.getAllergen().getCodedAllergen()))
		        .findFirst();
		if (!allergy.isPresent()) {
			result.addError("training.clinic.error.allergyMissing", name);
			return;
		}
		if (required.has("severity") && !isConcept(required.get("severity"), allergy.get().getSeverity())) {
			result.addError("training.clinic.error.allergySeverityMismatch", name,
			    conceptName(required.get("severity"), userLocales));
		}
		for (JsonNode reaction : required.path("reactions")) {
			if (allergy.get().getReactions().stream()
			        .noneMatch(recorded -> isConcept(reaction.path("concept"), recorded.getReaction()))) {
				result.addError("training.clinic.error.allergyReactionMissing", name,
				    conceptName(reaction.path("concept"), userLocales));
			}
		}
	}
	
	private static void checkCondition(EvaluationResult result, List<Condition> conditions, JsonNode required,
	        List<String> userLocales) {
		String name = conceptName(required.path("concept"), userLocales);
		List<Condition> recorded = conditions.stream()
		        .filter(condition -> isConcept(required.path("concept"), condition.getCondition().getCoded()))
		        .collect(Collectors.toList());
		if (recorded.isEmpty()) {
			result.addError("training.clinic.error.conditionMissing", name);
			return;
		}
		if (required.has("status")) {
			boolean active = "ACTIVE".equals(required.get("status").asText());
			if (recorded.stream()
			        .noneMatch(condition -> (condition.getClinicalStatus() == ConditionClinicalStatus.ACTIVE) == active)) {
				result.addError("training.clinic.error.conditionStatusMismatch", name, active ? 1 : 0);
			}
		}
	}
	
	private static <T extends Auditable> List<T> recordedBy(User student, List<T> records) {
		return records.stream().filter(record -> isRecordedBy(student, record)).collect(Collectors.toList());
	}
	
	private static boolean isRecordedBy(User student, Auditable record) {
		return student.getUserId().equals(record.getCreator().getUserId());
	}
	
	private static boolean isConcept(JsonNode required, Concept concept) {
		return concept != null && required.path("id").asText().equals(concept.getUuid());
	}
	
	private static String conceptName(JsonNode concept, List<String> userLocales) {
		return TrainingJsonUtil.getLocalizedText(concept.path("name"), userLocales);
	}
}
