/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.training.web.rest.resources;

import java.util.Collections;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.openmrs.api.APIAuthenticationException;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.api.TrainingCourseService;
import org.openmrs.module.training.api.TrainingExerciseService;
import org.openmrs.module.training.model.CourseModule;
import org.openmrs.module.training.model.Exercise;
import org.openmrs.module.training.web.rest.BaseTrainingResourceTest;
import org.openmrs.module.webservices.rest.SimpleObject;
import org.openmrs.module.webservices.rest.web.RestUtil;
import org.openmrs.module.webservices.rest.web.response.ConversionException;
import org.openmrs.module.webservices.rest.web.response.IllegalRequestException;
import org.openmrs.module.webservices.rest.web.response.ObjectMismatchException;
import org.openmrs.module.webservices.rest.web.response.ObjectNotFoundException;
import org.springframework.mock.web.MockMultipartFile;

public class CourseResourceTest extends BaseTrainingResourceTest {
	
	private static final String COURSE = "c0000000-0000-0000-0000-000000000001";
	
	@AfterEach
	public void resetLocale() {
		Context.setLocale(Locale.ENGLISH);
	}
	
	@Test
	public void search_shouldReturnOnlyPublishedCoursesWhenAsked() throws Exception {
		Context.becomeUser(STUDENT);
		List<Map<String, Object>> results = get("course?published=true").get("results");
		assertEquals(1, results.size());
		assertEquals(COURSE, results.get(0).get("uuid"));
		assertEquals("Introduction to OpenMRS", results.get(0).get("display"));
	}
	
	@Test
	public void search_shouldSortTheCoursesByNameOrNewestFirstWhenAsked() throws Exception {
		post("course", "{\"names\":{\"en\":\"Anatomy\"}}");
		
		assertEquals(Arrays.asList("Concept Dictionary", "Introduction to OpenMRS", "Anatomy"), names("course?q="));
		assertEquals(Arrays.asList("Anatomy", "Concept Dictionary", "Introduction to OpenMRS"), names("course?sort=name"));
		assertEquals(Arrays.asList("Anatomy", "Introduction to OpenMRS", "Concept Dictionary"), names("course?sort=newest"));
		assertThrows(IllegalRequestException.class, () -> get("course?sort=popular"));
	}
	
	@Test
	public void create_shouldRefuseToCopyACourseThatDoesNotExistOrWithOtherProperties() {
		assertThrows(IllegalRequestException.class, () -> post("course", "{\"copyOf\":\"no-such-course\"}"));
		assertThrows(IllegalRequestException.class,
		    () -> post("course", "{\"copyOf\":\"" + COURSE + "\",\"names\":{\"en\":\"Forms\"}}"));
	}
	
	private List<String> names(String url) throws Exception {
		List<Map<String, Object>> results = get(url).get("results");
		return results.stream().map(result -> (String) result.get("display")).collect(Collectors.toList());
	}
	
	@Test
	public void get_shouldNotFindAnUnpublishedCourseForAStudentWhoIsNotEnrolled() {
		Context.becomeUser(STUDENT);
		assertThrows(ObjectNotFoundException.class, () -> get("course/c0000000-0000-0000-0000-000000000002"));
		assertThrows(ObjectNotFoundException.class, () -> get("course/c0000000-0000-0000-0000-000000000002/module"));
	}
	
	@Test
	public void getAll_shouldListLessonsAndExercisesOnlyForManagers() throws Exception {
		assertEquals(1, ((List<?>) get("lesson").get("results")).size());
		Context.becomeUser(STUDENT);
		assertThrows(APIAuthenticationException.class, () -> get("lesson"));
		assertThrows(APIAuthenticationException.class, () -> get("exercise"));
	}
	
	@Test
	public void update_shouldRefuseToPublishACourseWithoutModulesAsABadRequest() {
		assertThrows(IllegalRequestException.class,
		    () -> post("course/c0000000-0000-0000-0000-000000000002", "{\"published\":true}"));
		assertThrows(IllegalRequestException.class,
		    () -> post("course", "{\"names\":{\"en\":\"Forms\"},\"published\":true}"));
	}
	
	@Test
	public void getFull_shouldListTheCourseModulesInOrder() throws Exception {
		List<Map<String, Object>> modules = get("course/" + COURSE + "?v=full").get("modules");
		assertEquals(3, modules.size());
		assertEquals("m0000000-0000-0000-0000-000000000002", modules.get(0).get("uuid"));
		assertEquals("EXERCISE", modules.get(0).get("moduleType"));
	}
	
	@Test
	public void create_shouldMakeARevisionWithTheTextsAndCategories() throws Exception {
		executeDataSet("org/openmrs/module/training/include/TrainingValidContentDataset.xml");
		String category = post("category", "{\"names\":{\"en\":\"Nursing\",\"pt-BR\":\"Enfermagem\"}}").get("uuid");
		assertThrows(IllegalRequestException.class, () -> post("category", "{\"names\":{\"fr\":\"Soins\"}}"));
		post("course/" + COURSE, "{\"objectives\":{\"en\":\"Find a patient\"},\"audience\":{\"en\":\"Nurses\"},"
		        + "\"validMonths\":12,\"categories\":[\"" + category + "\"]}");
		assertThrows(IllegalRequestException.class, () -> post("course/" + COURSE, "{\"passMark\":80}"));
		
		String uuid = post("course", "{\"revisionOf\":\"" + COURSE + "\"}").get("uuid");
		
		SimpleObject revision = get("course/" + uuid + "?v=full");
		assertEquals(2, (int) revision.get("revision"));
		assertEquals(false, revision.get("published"));
		assertEquals(false, get("course/" + uuid + "?v=custom:(hasStudents)").get("hasStudents"));
		assertEquals(true, get("course/" + COURSE + "?v=custom:(hasStudents)").get("hasStudents"));
		assertEquals(12, (int) revision.get("validMonths"));
		assertEquals(Collections.singletonMap("en", "Find a patient"), revision.get("objectives"));
		assertEquals(Collections.singletonMap("en", "Nurses"), revision.get("audience"));
		assertEquals(Collections.singletonList("Nursing"), displays(revision.get("categories")));
		assertEquals(2, ((List<?>) get("course?revisionsOf=" + uuid).get("results")).size());
		assertEquals(2, ((List<?>) get("course?category=" + category).get("results")).size());
		assertEquals(0, ((List<?>) get("course?category=missing").get("results")).size());
		
		post("course/" + uuid, "{\"categories\":null}");
		assertEquals(1, ((List<?>) get("course?category=" + category).get("results")).size());
	}
	
	private static List<Object> displays(List<Map<String, Object>> references) {
		return references.stream().map(reference -> reference.get("display")).collect(Collectors.toList());
	}
	
	@Test
	public void createModule_shouldLinkTheGivenLesson() throws Exception {
		makeEveryEnrollmentATryOut();
		SimpleObject created = post("course/" + COURSE + "/module",
		    "{\"moduleType\":\"LESSON\",\"lesson\":\"l0000000-0000-0000-0000-000000000001\",\"sortWeight\":9}");
		
		SimpleObject module = get("course/" + COURSE + "/module/" + created.get("uuid"));
		Map<String, Object> lesson = module.get("lesson");
		assertEquals("l0000000-0000-0000-0000-000000000001", lesson.get("uuid"));
	}
	
	@Test
	public void getExercise_shouldNotGiveStudentsTheAnswers() throws Exception {
		Context.becomeUser(STUDENT);
		assertThrows(APIAuthenticationException.class,
		    () -> get("exercise/e0000000-0000-0000-0000-000000000003?v=custom:(uuid,validation)"));
	}
	
	@Test
	public void get_shouldEstimateTheMinutesOfACourseFromItsLessonsAndExercises() throws Exception {
		int lessonMinutes = (Integer) get("course/" + COURSE).get("estimatedMinutes");
		Exercise exercise = Context.getService(TrainingExerciseService.class)
		        .getExerciseByUuid("e0000000-0000-0000-0000-000000000001");
		// The test exercise is too bare to pass validation on save; the session gives the resource the change.
		exercise.setEstimatedMinutes(5);
		
		assertEquals(Integer.valueOf(lessonMinutes + 5), get("course/" + COURSE).get("estimatedMinutes"));
	}
	
	@Test
	public void create_shouldSaveTheNamesAndLaterReplaceThem() throws Exception {
		SimpleObject created = post("course", "{\"names\":{\"en\":\"Forms\"}}");
		assertEquals("Forms", created.get("display"));
		
		post("course/" + created.get("uuid"), "{\"names\":{\"en\":\"Form design\",\"fr\":\"Formulaires\"}}");
		
		Map<String, Object> names = get("course/" + created.get("uuid") + "?v=full").get("names");
		assertEquals(2, names.size());
		assertEquals("Form design", names.get("en"));
		assertEquals("Formulaires", names.get("fr"));
	}
	
	@Test
	public void create_shouldRejectANameInALocaleThatAnArchiveCannotHold() {
		for (String locale : new String[] { "es_419", "zh_Hans", "pt-br", "sr_RS_Latn" }) {
			assertThrows(ConversionException.class, () -> post("course", "{\"names\":{\"" + locale + "\":\"Forms\"}}"),
			    locale);
		}
	}
	
	@Test
	public void create_shouldRejectTwoNamesForTheSameLocale() {
		assertThrows(ConversionException.class,
		    () -> post("course", "{\"names\":{\"en\":\"Forms\",\"pt_BR\":\"Formulários\",\"pt-BR\":\"Fichas\"}}"));
	}
	
	@Test
	public void create_shouldTakeLanguageTagsOrJavaLocalesAndGiveLanguageTags() throws Exception {
		SimpleObject created = post("course", "{\"names\":{\"en\":\"Forms\",\"pt_BR\":\"Formulários\","
		        + "\"he\":\"טפסים\",\"fr-CA\":\"\u00a0Formulaires\u3000\",\"es\":\"\u00a0\"}}");
		
		Map<String, Object> names = get("course/" + created.get("uuid") + "?v=full").get("names");
		
		assertEquals(Arrays.asList("en", "fr-CA", "he", "pt-BR"), new ArrayList<>(names.keySet()));
		assertEquals("Formulaires", names.get("fr-CA"));
		assertEquals("Formulários", names.get("pt-BR"));
		
		post("course/" + created.get("uuid"), "{\"names\":{\"en\":\"Forms\",\"pt-BR\":\"Formulários do Brasil\"}}");
		
		names = get("course/" + created.get("uuid") + "?v=full").get("names");
		assertEquals(Arrays.asList("en", "pt-BR"), new ArrayList<>(names.keySet()));
		assertEquals("Formulários do Brasil", names.get("pt-BR"));
	}
	
	@Test
	public void create_shouldRejectANullPublishedFlagAsABadRequest() {
		IllegalRequestException invalid = assertThrows(IllegalRequestException.class,
		    () -> post("course", "{\"names\":{\"en\":\"Forms\"},\"published\":null}"));
		
		assertEquals("Whether the course is published must be set.", invalid.getMessage());
	}
	
	@Test
	public void create_shouldGiveEveryReasonARequestIsInvalidForInTheUsersLanguage() {
		Context.setLocale(Locale.FRENCH);
		String longName = StringUtils.repeat("x", 256);
		
		IllegalRequestException invalid = assertThrows(IllegalRequestException.class,
		    () -> post("course", "{\"names\":{\"fr\":\"" + longName + "\"},\"passMark\":0}"));
		
		assertEquals("La note de passage doit être un pourcentage de 1 à 100. Le texte en français dépasse 255 caractères.",
		    invalid.getMessage());
	}
	
	@Test
	public void getModule_shouldRejectPropertyPathsButKeepNestedRepresentationsChecked() {
		Context.becomeUser(STUDENT);
		String module = "course/" + COURSE + "/module/m0000000-0000-0000-0000-000000000004";
		assertThrows(ConversionException.class, () -> get(module + "?v=custom:(exercise.validation)"));
		assertThrows(ConversionException.class, () -> get(module + "?v=custom:(uuid,course.creator.person.birthdate)"));
		assertThrows(ConversionException.class, () -> get(module + "?v=custom:(uuid,exercise:(validation))"));
	}
	
	@Test
	public void getAll_shouldGiveStudentsOnlyThePublishedCoursesThatAreNotRetired() throws Exception {
		Context.becomeUser(STUDENT);
		List<Map<String, Object>> results = get("course?includeAll=true").get("results");
		assertEquals(1, results.size());
		assertEquals(COURSE, results.get(0).get("uuid"));
	}
	
	@Test
	public void delete_shouldRejectAReasonLongerThanItsColumnAsABadRequest() {
		String reason = StringUtils.repeat("x", 256);
		assertThrows(IllegalRequestException.class, () -> delete("course/" + COURSE + "?reason=" + reason));
		assertThrows(IllegalRequestException.class,
		    () -> delete("course/" + COURSE + "/module/m0000000-0000-0000-0000-000000000004?reason=" + reason));
	}
	
	@Test
	public void module_shouldNotBeFoundUnderAnotherCourse() {
		String module = "course/c0000000-0000-0000-0000-000000000002/module/m0000000-0000-0000-0000-000000000004";
		
		assertThrows(ObjectMismatchException.class, () -> get(module));
		assertThrows(ObjectMismatchException.class, () -> post(module, "{\"sortWeight\":9}"));
		assertThrows(ObjectMismatchException.class, () -> delete(module + "?reason=Removed"));
		CourseModule unchanged = Context.getService(TrainingCourseService.class)
		        .getCourseModuleByUuid("m0000000-0000-0000-0000-000000000004");
		assertFalse(unchanged.getVoided());
		assertEquals(3, unchanged.getSortWeight());
	}
	
	@Test
	public void purge_shouldDeleteACourseNobodyEnrolledIn() throws Exception {
		String uuid = post("course", "{\"names\":{\"en\":\"Forms\"}}").get("uuid");
		
		delete("course/" + uuid + "?purge=true");
		
		assertThrows(ObjectNotFoundException.class, () -> get("course/" + uuid));
	}
	
	@Test
	public void purge_shouldRejectWhatIsInUseAsABadRequest() {
		assertThrows(IllegalRequestException.class, () -> delete("course/" + COURSE + "?purge=true"));
		assertThrows(IllegalRequestException.class,
		    () -> delete("exercise/e0000000-0000-0000-0000-000000000001?purge=true"));
	}
	
	@Test
	public void purge_shouldDeleteALessonNoCourseShows() throws Exception {
		delete("lesson/l0000000-0000-0000-0000-000000000002?purge=true");
		
		assertThrows(ObjectNotFoundException.class, () -> get("lesson/l0000000-0000-0000-0000-000000000002"));
	}
	
	@Test
	public void undelete_shouldUnretireTheCourse() throws Exception {
		delete("course/" + COURSE + "?reason=Outdated");
		assertEquals(true, get("course/" + COURSE).get("retired"));
		
		SimpleObject course = post("course/" + COURSE, "{\"deleted\":\"false\"}");
		
		assertEquals(false, course.get("retired"));
	}
	
	@Test
	public void uploadMedia_shouldRejectATypeThatIsNotAllowedAsABadRequest() {
		MockMultipartFile page = new MockMultipartFile("file", "page.html", "text/html", "<p>Hi</p>".getBytes());
		assertThrows(IllegalRequestException.class, () -> upload("media", page));
	}
	
	@Test
	@SuppressWarnings("unchecked")
	public void getCustom_shouldEmbedModulesWithTheirLessonsAndExercises() throws Exception {
		Context.becomeUser(STUDENT);
		SimpleObject course = get("course/" + COURSE + "?v=custom:(uuid,display,name,description,modules:(uuid,display,"
		        + "moduleType,required,lesson:(uuid,display,name,description,estimatedMinutes),"
		        + "exercise:(uuid,display,name,exerciseType,allowRetry)))");
		
		List<Map<String, Object>> modules = course.get("modules");
		assertEquals(3, modules.size());
		Map<String, Object> exercise = (Map<String, Object>) modules.get(0).get("exercise");
		assertEquals("e0000000-0000-0000-0000-000000000001", exercise.get("uuid"));
		assertEquals("TRUE_FALSE", exercise.get("exerciseType"));
		assertFalse(exercise.containsKey("content"));
		Map<String, Object> lesson = (Map<String, Object>) modules.get(1).get("lesson");
		assertEquals("l0000000-0000-0000-0000-000000000001", lesson.get("uuid"));
		assertEquals(10, lesson.get("estimatedMinutes"));
		
		assertThrows(ConversionException.class, () -> get("course/" + COURSE + "?v=custom:(uuid,modules.lesson)"));
	}
	
	@Test
	public void createLesson_shouldReportContentThatBreaksTheSchemaWithTheSchemaErrorAsABadRequest() {
		IllegalRequestException e = assertThrows(IllegalRequestException.class,
		    () -> post("lesson", "{\"names\":{\"en\":\"Empty\"},\"content\":[]}"));
		Map<String, Object> error = RestUtil.wrapErrorResponse(e, null).get("error");
		String message = (String) error.get("message");
		assertTrue(message.startsWith("[Lesson content format is invalid: JSON validation failed: /: "), message);
		assertFalse(message.contains("{0}"), message);
		assertFalse(message.contains("hashCode"), message);
	}
	
	@Test
	public void createModule_shouldRejectAnUnknownModuleTypeAsABadRequest() {
		assertThrows(ConversionException.class, () -> post("course/" + COURSE + "/module",
		    "{\"moduleType\":\"QUIZ\",\"lesson\":\"l0000000-0000-0000-0000-000000000001\",\"sortWeight\":9}"));
	}
	
	@Test
	public void modules_shouldNotFindTheModulesOfACourseThatDoesNotExist() {
		assertThrows(ObjectNotFoundException.class, () -> get("course/missing/module"));
	}
}
