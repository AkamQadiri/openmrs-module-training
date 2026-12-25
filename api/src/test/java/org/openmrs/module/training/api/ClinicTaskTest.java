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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.openmrs.module.training.api.TrainingCourseServiceTest.DAO_DATASET;
import static org.openmrs.module.training.api.TrainingCourseServiceTest.SERVICE_DATASET;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Collectors;

import org.apache.commons.lang3.time.DateUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openmrs.Allergen;
import org.openmrs.AllergenType;
import org.openmrs.Allergy;
import org.openmrs.CodedOrFreeText;
import org.openmrs.Condition;
import org.openmrs.ConditionClinicalStatus;
import org.openmrs.Obs;
import org.openmrs.Patient;
import org.openmrs.PatientIdentifier;
import org.openmrs.PersonName;
import org.openmrs.Visit;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.api.util.TrainingJsonUtil;
import org.openmrs.module.training.model.Course;
import org.openmrs.module.training.model.CourseEnrollment;
import org.openmrs.module.training.model.CourseModule;
import org.openmrs.module.training.model.EvaluationResult;
import org.openmrs.module.training.model.EvaluationResult.EvaluationError;
import org.openmrs.module.training.model.Exercise;
import org.openmrs.module.training.model.ExerciseAttempt;
import org.openmrs.module.training.model.ExerciseName;
import org.openmrs.module.training.model.ExerciseType;
import org.openmrs.test.jupiter.BaseModuleContextSensitiveTest;

/**
 * Grades clinic tasks through the check that a manager makes in the preview.
 */
public class ClinicTaskTest extends BaseModuleContextSensitiveTest {
	
	private static final String WEIGHT = "c607c80f-1ea9-4da3-bb88-6276ce8868dd";
	
	private static final String ASPIRIN = "0cbe2ed3-cd5f-4f46-9459-26127c9265ab";
	
	private static final String MALARIA = "89ca642a-dab6-4f20-b712-e12ca4fc6d36";
	
	private static final String CONTENT = "{\"requirements\":{\"patient\":{\"givenName\":\"Amina\",\"familyName\":\"Said\","
	        + "\"gender\":\"F\",\"birthdate\":\"1990-05-17\"},\"visitType\":\"Initial HIV Clinic Visit\","
	        + "\"observations\":[{\"concept\":" + concept(WEIGHT, "Weight") + ",\"value\":\"61.5\"}],"
	        + "\"allergies\":[{\"concept\":" + concept(ASPIRIN, "Aspirin") + "}]," + "\"conditions\":[{\"concept\":"
	        + concept(MALARIA, "Malaria") + ",\"status\":\"ACTIVE\"}]}}";
	
	private TrainingExerciseService service;
	
	private Exercise exercise;
	
	private static String concept(String uuid, String name) {
		return "{\"id\":\"" + uuid + "\",\"name\":{\"en\":\"" + name + "\"}}";
	}
	
	@BeforeEach
	public void setUp() {
		executeDataSet(DAO_DATASET);
		executeDataSet(SERVICE_DATASET);
		service = Context.getService(TrainingExerciseService.class);
		exercise = new Exercise();
		exercise.setExerciseType(ExerciseType.CLINIC_TASK);
		exercise.setContent(CONTENT);
		ExerciseName name = new ExerciseName();
		name.setName("Register a patient");
		name.setLocale(Locale.ENGLISH);
		name.setExercise(exercise);
		exercise.setNames(Collections.singleton(name));
		service.saveExercise(exercise);
	}
	
	private static Patient register(String gender, Date birthdate) {
		Patient patient = new Patient();
		patient.addName(new PersonName("Amina", null, "Said"));
		patient.setGender(gender);
		patient.setBirthdate(birthdate);
		PatientIdentifier identifier = new PatientIdentifier("clinic-" + System.nanoTime(),
		        Context.getPatientService().getPatientIdentifierType(2), Context.getLocationService().getLocation(1));
		identifier.setPreferred(true);
		patient.addIdentifier(identifier);
		return Context.getPatientService().savePatient(patient);
	}
	
	private static Date birthdate(int day) {
		return java.sql.Date.valueOf("1990-05-" + day);
	}
	
	private static void record(Patient patient, double weight, ConditionClinicalStatus status) {
		Context.getVisitService().saveVisit(new Visit(patient, Context.getVisitService().getVisitType(1), new Date()));
		Obs obs = new Obs(patient, Context.getConceptService().getConceptByUuid(WEIGHT), new Date(),
		        Context.getLocationService().getLocation(1));
		obs.setValueNumeric(weight);
		Context.getObsService().saveObs(obs, null);
		Allergy allergy = new Allergy();
		allergy.setPatient(patient);
		allergy.setAllergen(new Allergen(AllergenType.DRUG, Context.getConceptService().getConceptByUuid(ASPIRIN), null));
		Context.getPatientService().saveAllergy(allergy);
		Condition condition = new Condition();
		condition.setPatient(patient);
		condition.setCondition(new CodedOrFreeText(Context.getConceptService().getConceptByUuid(MALARIA), null, null));
		condition.setClinicalStatus(status);
		Context.getConditionService().saveCondition(condition);
	}
	
	private static List<String> messageKeys(ExerciseAttempt attempt) {
		return TrainingJsonUtil.fromJson(attempt.getEvaluation(), EvaluationResult.class).getErrors().stream()
		        .map(EvaluationError::getMessageKey).collect(Collectors.toList());
	}
	
	@Test
	public void checkResponse_shouldNotMatchAValueThatIsNoNumberWithTheNumberRecorded() {
		exercise.setContent(CONTENT.replace("61.5", "60L"));
		record(register("F", birthdate(17)), 60, ConditionClinicalStatus.ACTIVE);
		
		assertEquals(Collections.singletonList("training.clinic.error.observationMismatch"),
		    messageKeys(service.checkResponse(exercise, "{}")));
	}
	
	@Test
	public void checkResponse_shouldMatchANumberHoweverTheAuthorWroteIt() {
		record(register("F", birthdate(17)), 61.5, ConditionClinicalStatus.ACTIVE);
		
		for (String value : new String[] { "61.50", " +61.5 ", "٦١.٥" }) {
			exercise.setContent(CONTENT.replace("61.5", value));
			assertTrue(service.checkResponse(exercise, "{}").getCorrect(), value);
		}
	}
	
	@Test
	public void checkResponse_shouldAcceptThePatientWithEverythingTheTaskAsksFor() {
		Patient patient = register("F", birthdate(17));
		record(patient, 61.5, ConditionClinicalStatus.ACTIVE);
		
		ExerciseAttempt attempt = service.checkResponse(exercise, "{}");
		
		assertEquals(Collections.emptyList(), messageKeys(attempt));
		assertTrue(attempt.getCorrect());
		assertEquals("{\"patientUuid\":\"" + patient.getUuid() + "\"}", attempt.getResponse());
	}
	
	@Test
	public void checkResponse_shouldReportEverythingThatIsMissing() {
		register("M", birthdate(16));
		
		assertEquals(
		    Arrays.asList("training.clinic.error.genderMismatch", "training.clinic.error.birthdateMismatch",
		        "training.clinic.error.visitMissing", "training.clinic.error.observationMissing",
		        "training.clinic.error.allergyMissing", "training.clinic.error.conditionMissing"),
		    messageKeys(service.checkResponse(exercise, "{}")));
	}
	
	@Test
	public void checkResponse_shouldReportWhatWasRecordedWrongly() {
		record(register("F", birthdate(17)), 60, ConditionClinicalStatus.INACTIVE);
		
		ExerciseAttempt attempt = service.checkResponse(exercise, "{}");
		
		assertEquals(
		    Arrays.asList("training.clinic.error.observationMismatch", "training.clinic.error.conditionStatusMismatch"),
		    messageKeys(attempt));
		assertEquals(
		    Arrays.asList("\"Weight\" is recorded as 60, but the task says 61.5.",
		        "The condition \"Malaria\" should be active."),
		    TrainingJsonUtil.fromJson(attempt.getEvaluation(), EvaluationResult.class).getErrors().stream()
		            .map(EvaluationError::toMessage).collect(Collectors.toList()));
	}
	
	@Test
	public void checkResponse_shouldGradeThePatientRegisteredLast() {
		register("M", birthdate(16)).setDateCreated(DateUtils.addMinutes(new Date(), -5));
		record(register("F", birthdate(17)), 61.5, ConditionClinicalStatus.ACTIVE);
		
		assertTrue(service.checkResponse(exercise, "{}").getCorrect());
	}
	
	private static String uuid() {
		return "\"uuid\":\"" + UUID.randomUUID() + "\",";
	}
	
	@Test
	public void submitExerciseAttempt_shouldNotFindThePatientFromBeforeTheExerciseWasReset() {
		TrainingCourseService courseService = Context.getService(TrainingCourseService.class);
		TrainingEnrollmentService enrollmentService = Context.getService(TrainingEnrollmentService.class);
		String json = "{\"formatVersion\":1," + uuid() + "\"name\":{\"en\":\"Clinic\"},\"modules\":[{" + uuid()
		        + "\"required\":true,\"lesson\":{" + uuid()
		        + "\"name\":{\"en\":\"Registering\"},\"content\":[{\"type\":\"paragraph\",\"content\":{\"en\":\"Text\"}}]}},"
		        + "{" + uuid() + "\"required\":true,\"exercise\":{" + uuid()
		        + "\"name\":{\"en\":\"Register\"},\"exerciseType\":\"CLINIC_TASK\",\"content\":"
		        + "{\"requirements\":{\"patient\":{\"givenName\":\"Amina\",\"familyName\":\"Said\"}}}}}]}";
		Course course = courseService.importCourse(new ByteArrayInputStream(json.getBytes(StandardCharsets.UTF_8)), true);
		CourseEnrollment enrollment = enrollmentService.enrollInCourse(course);
		List<CourseModule> modules = courseService.getCourseModulesByCourse(course);
		enrollmentService.completeModule(enrollment, modules.get(0));
		Exercise task = modules.get(1).getExercise();
		Patient patient = register("F", null);
		assertTrue(service.submitExerciseAttempt(service.startExerciseAttempt(enrollment, task), "{}").getCorrect());
		// Core keeps the time it saved the patient at, which can be the very millisecond of the reset.
		patient.setDateCreated(DateUtils.addSeconds(patient.getDateCreated(), -1));
		
		enrollmentService.resetModule(enrollment, modules.get(1));
		
		ExerciseAttempt attempt = service.startExerciseAttempt(enrollment, task);
		assertThrows(TrainingRuleException.class, () -> service.submitExerciseAttempt(attempt, "{}"));
	}
	
	@Test
	public void checkResponse_shouldFindNoPatientOfAnotherUserOrFromBefore() {
		Patient patient = register("F", birthdate(17));
		patient.setCreator(Context.getUserService().getUser(501));
		assertThrows(TrainingRuleException.class, () -> service.checkResponse(exercise, "{}"));
		assertThrows(TrainingRuleException.class,
		    () -> service.checkResponse(exercise, "{\"patientUuid\":\"" + patient.getUuid() + "\"}"));
		
		patient.setCreator(Context.getAuthenticatedUser());
		patient.setDateCreated(DateUtils.addDays(new Date(), -2));
		assertThrows(TrainingRuleException.class, () -> service.checkResponse(exercise, "{}"));
		assertThrows(TrainingRuleException.class,
		    () -> service.checkResponse(exercise, "{\"patientUuid\":\"" + patient.getUuid() + "\"}"));
	}
}
