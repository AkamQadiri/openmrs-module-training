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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.openmrs.module.training.api.TrainingCourseServiceTest.DAO_DATASET;
import static org.openmrs.module.training.api.TrainingCourseServiceTest.SERVICE_DATASET;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import org.apache.commons.io.IOUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openmrs.api.APIException;
import org.openmrs.api.ValidationException;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.api.util.TrainingMediaConstants;
import org.openmrs.module.training.model.Course;
import org.openmrs.module.training.model.CourseModule;
import org.openmrs.module.training.model.CourseModuleType;
import org.openmrs.module.training.model.CourseName;
import org.openmrs.module.training.model.Exercise;
import org.openmrs.module.training.model.ExerciseName;
import org.openmrs.module.training.model.ExerciseType;
import org.openmrs.module.training.model.Lesson;
import org.openmrs.module.training.model.LessonName;
import org.openmrs.module.training.model.TrainingMedia;
import org.openmrs.test.jupiter.BaseModuleContextSensitiveTest;
import org.openmrs.util.OpenmrsUtil;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.ObjectMapper;

public class TrainingCourseArchiveTest extends BaseModuleContextSensitiveTest {
	
	private static final byte[] IMAGE = { (byte) 0x89, 'P', 'N', 'G', 1, 2, 3 };
	
	private static final ObjectMapper MAPPER = new ObjectMapper();
	
	private TrainingCourseService courseService;
	
	private TrainingMediaService mediaService;
	
	@AfterEach
	public void resetLocale() {
		Context.setLocale(Locale.ENGLISH);
	}
	
	@BeforeEach
	public void setUp() {
		executeDataSet(DAO_DATASET);
		executeDataSet(SERVICE_DATASET);
		courseService = Context.getService(TrainingCourseService.class);
		mediaService = Context.getService(TrainingMediaService.class);
	}
	
	@Test
	public void exportCourse_shouldWriteTheCourseFirstThenTheMediaItsLessonsShow() throws IOException {
		String mediaUuid = mediaService.uploadTrainingMedia(IMAGE, "chart.png", "image/png").getUuid();
		Course course = createCourse(mediaUuid);
		
		Map<String, byte[]> entries = export(course);
		
		assertEquals(Arrays.asList("course.json", "media/" + mediaUuid), new ArrayList<>(entries.keySet()));
		assertArrayEquals(IMAGE, entries.get("media/" + mediaUuid));
		JsonNode json = MAPPER.readTree(entries.get("course.json"));
		assertEquals("Registering patients", json.get("name").get("en").asText());
		assertEquals("chart.png", json.get("media").get(0).get("filename").asText());
		assertEquals("image/png", json.get("media").get(0).get("contentType").asText());
		JsonNode modules = json.get("modules");
		assertEquals("Why it matters", modules.get(0).get("lesson").get("name").get("en").asText());
		assertEquals(true, modules.get(1).get("exercise").get("validation").get("correctAnswer").asBoolean());
		assertFalse(modules.get(1).get("required").asBoolean());
	}
	
	@Test
	public void importCourse_shouldCreateAnUnpublishedDraftThatShowsItsMediaStoredAgain() throws IOException {
		String mediaUuid = mediaService.uploadTrainingMedia(IMAGE, "chart.png", "image/png").getUuid();
		Course course = createCourse(mediaUuid);
		Map<String, byte[]> entries = export(course);
		entries.put("course.json", withNewUuids(entries.get("course.json")));
		courseService.retireCourse(course, "Moved to another server");
		
		Course imported = courseService.importCourse(new ByteArrayInputStream(zip(entries)), false);
		
		assertEquals("Registering patients", imported.getName());
		assertFalse(imported.getPublished());
		List<CourseModule> modules = courseService.getCourseModulesByCourse(imported);
		assertEquals(Arrays.asList(CourseModuleType.LESSON, CourseModuleType.EXERCISE),
		    modules.stream().map(CourseModule::getModuleType).collect(Collectors.toList()));
		assertFalse(modules.get(1).getRequired());
		assertEquals("{\"correctAnswer\":true}", modules.get(1).getExercise().getValidation());
		String newMediaUuid = MAPPER.readTree(modules.get(0).getLesson().getContent()).get(0).get("properties").get("uuid")
		        .asText();
		assertNotEquals(mediaUuid, newMediaUuid);
		try (InputStream content = mediaService.getTrainingMediaContent(mediaService.getTrainingMediaByUuid(newMediaUuid))) {
			assertArrayEquals(IMAGE, IOUtils.toByteArray(content));
		}
	}
	
	@Test
	public void exportCourse_shouldLeaveOutTheFileOfVoidedMedia() throws IOException {
		TrainingMedia media = mediaService.uploadTrainingMedia(IMAGE, "chart.png", "image/png");
		Course course = createCourse(media.getUuid());
		mediaService.voidTrainingMedia(media, "Replaced");
		
		Map<String, byte[]> entries = export(course);
		
		assertEquals(Collections.singletonList("course.json"), new ArrayList<>(entries.keySet()));
		assertEquals(0, MAPPER.readTree(entries.get("course.json")).get("media").size());
	}
	
	@Test
	public void exportCourse_shouldNameMediaWhoseFileIsMissing() throws IOException {
		TrainingMedia media = mediaService.uploadTrainingMedia(IMAGE, "chart.png", "image/png");
		Course course = createCourse(media.getUuid());
		Files.delete(Paths.get(OpenmrsUtil.getApplicationDataDirectory(), "training", "media", media.getUuid()));
		
		APIException exception = assertThrows(APIException.class, () -> export(course));
		
		assertTrue(exception.getMessage().contains("chart.png"), exception.getMessage());
	}
	
	@Test
	public void importCourse_shouldRejectACourseThatWasImportedBefore() throws IOException {
		byte[] archive = zip(export(createCourse(null)));
		
		assertThrows(CourseAlreadyImportedException.class,
		    () -> courseService.importCourse(new ByteArrayInputStream(archive), false));
	}
	
	@Test
	public void importCourse_shouldImportACourseThatWasImportedBeforeAsACopyUnderNewUuids() throws IOException {
		Course course = createCourse(null);
		List<CourseModule> modules = courseService.getCourseModulesByCourse(course);
		byte[] archive = zip(export(course));
		
		Course copy = courseService.importCourse(new ByteArrayInputStream(archive), true);
		
		assertNotEquals(course.getUuid(), copy.getUuid());
		assertFalse(copy.getPublished());
		List<CourseModule> copiedModules = courseService.getCourseModulesByCourse(copy);
		assertEquals(modules.size(), copiedModules.size());
		assertNotEquals(modules.get(0).getUuid(), copiedModules.get(0).getUuid());
		assertNotEquals(modules.get(0).getLesson().getUuid(), copiedModules.get(0).getLesson().getUuid());
		assertNotEquals(modules.get(1).getExercise().getUuid(), copiedModules.get(1).getExercise().getUuid());
		assertEquals(modules.size(), courseService.getCourseModulesByCourse(course).size());
	}
	
	@Test
	public void importCourse_shouldAddTheWordForACopyToTheNamesWhenACourseThatIsNotRetiredHasOne() throws IOException {
		Course course = createCourse(null);
		addName(course, Locale.FRENCH, "Enregistrer des patients");
		courseService.saveCourse(course);
		byte[] archive = zip(export(course));
		
		Course copy = courseService.importCourse(new ByteArrayInputStream(archive), true);
		
		assertEquals("Registering patients (copy)", copy.getName());
		Context.setLocale(Locale.FRENCH);
		assertEquals("Enregistrer des patients (copie)", copy.getName());
	}
	
	@Test
	public void importCourse_shouldKeepTheNamesThatOnlyARetiredCourseHas() throws IOException {
		Course course = createCourse(null);
		byte[] archive = zip(export(course));
		courseService.retireCourse(course, "Replaced");
		
		Course copy = courseService.importCourse(new ByteArrayInputStream(archive), true);
		
		assertEquals("Registering patients", copy.getName());
	}
	
	@Test
	public void importCourse_shouldRejectAnExerciseThatTheFileRepeatsWhenImportingAsACopy() throws IOException {
		ObjectNode course = (ObjectNode) MAPPER.readTree(export(createCourse(null)).get("course.json"));
		ObjectNode exerciseRepeat = course.get("modules").get(1).deepCopy();
		exerciseRepeat.put("uuid", UUID.randomUUID().toString());
		((ArrayNode) course.get("modules")).add(exerciseRepeat);
		byte[] courseJson = MAPPER.writeValueAsBytes(course);
		
		assertThrows(TrainingRuleException.class,
		    () -> courseService.importCourse(new ByteArrayInputStream(courseJson), true));
	}
	
	@Test
	public void importCourse_shouldRejectAnArchiveWithoutAMediaFileThatALessonShows() throws IOException {
		String mediaUuid = mediaService.uploadTrainingMedia(IMAGE, "chart.png", "image/png").getUuid();
		Map<String, byte[]> entries = export(createCourse(mediaUuid));
		entries.put("course.json", withNewUuids(entries.get("course.json")));
		entries.remove("media/" + mediaUuid);
		byte[] archive = zip(entries);
		
		assertThrows(TrainingRuleException.class,
		    () -> courseService.importCourse(new ByteArrayInputStream(archive), false));
	}
	
	@Test
	public void importCourse_shouldAcceptCourseJsonOnItsOwnForACourseWithoutMedia() throws IOException {
		byte[] courseJson = withNewUuids(export(createCourse(null)).get("course.json"));
		
		Course imported = courseService.importCourse(new ByteArrayInputStream(courseJson), false);
		
		assertEquals(2, courseService.getCourseModulesByCourse(imported).size());
	}
	
	@Test
	public void importCourse_shouldRejectAFileThatIsNotACourseArchive() {
		byte[] text = "Not a course".getBytes(StandardCharsets.UTF_8);
		assertThrows(TrainingRuleException.class, () -> courseService.importCourse(new ByteArrayInputStream(text), false));
		
		byte[] brokenZip = { 'P', 'K', 3, 4, 0, 0 };
		assertThrows(TrainingRuleException.class,
		    () -> courseService.importCourse(new ByteArrayInputStream(brokenZip), false));
		
		byte[] otherJson = "{\"formatVersion\": 2}".getBytes(StandardCharsets.UTF_8);
		assertThrows(ValidationException.class,
		    () -> courseService.importCourse(new ByteArrayInputStream(otherJson), false));
	}
	
	@Test
	public void importCourse_shouldGiveTheReasonAFileIsNotACourseArchiveInTheUsersLanguage() throws IOException {
		Context.setLocale(Locale.FRENCH);
		byte[] mediaFirst = zip(Collections.singletonMap("media/chart.png", IMAGE));
		TrainingRuleException firstEntry = assertThrows(TrainingRuleException.class,
		    () -> courseService.importCourse(new ByteArrayInputStream(mediaFirst), false));
		assertEquals("Le fichier n'est pas une archive de cours, car sa première entrée n'est pas course.json.",
		    firstEntry.getMessage());
		
		// Cut off in the name of the first entry.
		byte[] brokenZip = Arrays.copyOf(zip(Collections.singletonMap("course.json", new byte[0])), 35);
		TrainingRuleException unreadable = assertThrows(TrainingRuleException.class,
		    () -> courseService.importCourse(new ByteArrayInputStream(brokenZip), false));
		assertEquals("Le fichier n'est pas une archive de cours, ou il est endommagé.", unreadable.getMessage());
		assertTrue(unreadable.getCause() instanceof IOException);
	}
	
	@Test
	public void exportCourse_shouldKeyTextsByLanguageTagAndImportShouldAlsoReadJavaLocales() throws IOException {
		Course course = createCourse(null);
		addName(course, new Locale("pt", "BR"), "Cadastro de pacientes");
		addName(course, new Locale("he"), "רישום מטופלים");
		courseService.saveCourse(course);
		
		byte[] courseJson = export(course).get("course.json");
		courseService.retireCourse(course, "Moved to another server");
		
		assertEquals(Arrays.asList("en", "he", "pt-BR"), fieldNames(MAPPER.readTree(courseJson).get("name")));
		for (String json : new String[] { new String(courseJson, StandardCharsets.UTF_8),
		        new String(courseJson, StandardCharsets.UTF_8).replace("\"pt-BR\"", "\"pt_BR\"") }) {
			Course imported = courseService
			        .importCourse(new ByteArrayInputStream(withNewUuids(json.getBytes(StandardCharsets.UTF_8))), false);
			Context.setLocale(new Locale("pt", "BR"));
			assertEquals("Cadastro de pacientes", imported.getName());
			Context.setLocale(new Locale("he"));
			assertEquals("רישום מטופלים", imported.getName());
			Context.setLocale(Locale.ENGLISH);
			courseService.retireCourse(imported, "Imported again");
		}
	}
	
	@Test
	public void importCourse_shouldRejectTwoTextsForTheSameLocale() throws IOException {
		Course course = createCourse(null);
		addName(course, new Locale("pt", "BR"), "Cadastro de pacientes");
		courseService.saveCourse(course);
		String json = new String(export(course).get("course.json"), StandardCharsets.UTF_8).replaceFirst("\"pt-BR\"\\s*:",
		    "\"pt_BR\":\"Registro de pacientes\",\"pt-BR\":");
		
		TrainingRuleException rejected = assertThrows(TrainingRuleException.class, () -> courseService
		        .importCourse(new ByteArrayInputStream(withNewUuids(json.getBytes(StandardCharsets.UTF_8))), false));
		assertEquals("The course.json file gives two texts for the locale pt-BR in one place.", rejected.getMessage());
	}
	
	@Test
	public void importCourse_shouldAcceptALessonThatTwoModulesShareButNoOtherRepeatedUuid() throws IOException {
		ObjectNode course = (ObjectNode) MAPPER.readTree(withNewUuids(export(createCourse(null)).get("course.json")));
		ArrayNode modules = (ArrayNode) course.get("modules");
		ObjectNode repeat = modules.get(0).deepCopy();
		repeat.put("uuid", UUID.randomUUID().toString());
		modules.add(repeat);
		
		Course imported = courseService.importCourse(new ByteArrayInputStream(MAPPER.writeValueAsBytes(course)), false);
		
		List<CourseModule> importedModules = courseService.getCourseModulesByCourse(imported);
		assertEquals(importedModules.get(0).getLesson(), importedModules.get(2).getLesson());
		
		ObjectNode otherLesson = (ObjectNode) MAPPER.readTree(withNewUuids(MAPPER.writeValueAsBytes(course)));
		ObjectNode changedRepeat = (ObjectNode) otherLesson.get("modules").get(2);
		((ObjectNode) changedRepeat.get("lesson")).put("estimatedMinutes", 9);
		changedRepeat.put("uuid", UUID.randomUUID().toString());
		assertThrows(TrainingRuleException.class,
		    () -> courseService.importCourse(new ByteArrayInputStream(MAPPER.writeValueAsBytes(otherLesson)), false));
		
		ObjectNode repeatedExercise = (ObjectNode) MAPPER.readTree(withNewUuids(MAPPER.writeValueAsBytes(course)));
		ObjectNode exerciseRepeat = repeatedExercise.get("modules").get(1).deepCopy();
		exerciseRepeat.put("uuid", UUID.randomUUID().toString());
		((ArrayNode) repeatedExercise.get("modules")).add(exerciseRepeat);
		assertThrows(TrainingRuleException.class,
		    () -> courseService.importCourse(new ByteArrayInputStream(MAPPER.writeValueAsBytes(repeatedExercise)), false));
		
		ObjectNode sameModule = (ObjectNode) MAPPER.readTree(withNewUuids(MAPPER.writeValueAsBytes(course)));
		((ArrayNode) sameModule.get("modules")).add(sameModule.get("modules").get(0).deepCopy());
		assertThrows(TrainingRuleException.class,
		    () -> courseService.importCourse(new ByteArrayInputStream(MAPPER.writeValueAsBytes(sameModule)), false));
	}
	
	@Test
	public void importCourse_shouldRejectMediaLargerTogetherThanTwentyOfTheLargestFiles() throws IOException {
		Context.getAdministrationService().setGlobalProperty(TrainingMediaConstants.GP_MAX_FILE_SIZE,
		    String.valueOf(IMAGE.length));
		Map<String, byte[]> entries = export(createCourse(null));
		ObjectNode course = (ObjectNode) MAPPER.readTree(withNewUuids(entries.get("course.json")));
		ArrayNode media = course.putArray("media");
		Map<String, byte[]> files = new LinkedHashMap<>();
		for (int i = 0; i < 21; i++) {
			String uuid = UUID.randomUUID().toString();
			media.addObject().put("uuid", uuid).put("filename", "chart" + i + ".png").put("contentType", "image/png");
			files.put("media/" + uuid, IMAGE);
		}
		entries.put("course.json", MAPPER.writeValueAsBytes(course));
		entries.putAll(files);
		byte[] archive = zip(entries);
		
		assertThrows(TrainingRuleException.class,
		    () -> courseService.importCourse(new ByteArrayInputStream(archive), false));
	}
	
	@Test
	public void importCourse_shouldRejectAMediaFilenameThatHoldsAPath() throws IOException {
		String mediaUuid = mediaService.uploadTrainingMedia(IMAGE, "chart.png", "image/png").getUuid();
		Map<String, byte[]> entries = export(createCourse(mediaUuid));
		String courseJson = new String(withNewUuids(entries.get("course.json")), StandardCharsets.UTF_8);
		entries.put("course.json",
		    courseJson.replace("\"chart.png\"", "\"../../chart.png\"").getBytes(StandardCharsets.UTF_8));
		byte[] archive = zip(entries);
		
		assertThrows(ValidationException.class, () -> courseService.importCourse(new ByteArrayInputStream(archive), false));
	}
	
	@Test
	public void importCourse_shouldAcceptAMediaFilenameWithCharactersThatPathsCannotHold() throws IOException {
		TrainingMedia media = mediaService.uploadTrainingMedia(IMAGE, "Step 2: register?.png", "image/png");
		
		assertEquals("Step 2: register?.png", roundTrip(media).getFilename());
	}
	
	@Test
	public void importCourse_shouldKeepTheContentTypeTheMediaWasUploadedWith() throws IOException {
		TrainingMedia image = mediaService.uploadTrainingMedia(IMAGE, "blob", "image/png");
		TrainingMedia audio = mediaService.uploadTrainingMedia(IMAGE, "note.webm", "audio/webm");
		
		assertEquals("image/png", roundTrip(image).getContentType());
		assertEquals("audio/webm", roundTrip(audio).getContentType());
	}
	
	@Test
	public void exportCourse_shouldWriteTheMediaOfAudioAndFileBlocks() throws IOException {
		String audioUuid = mediaService.uploadTrainingMedia(IMAGE, "note.mp3", "audio/mpeg").getUuid();
		String pdfUuid = mediaService.uploadTrainingMedia(IMAGE, "guide.pdf", "application/pdf").getUuid();
		Course course = createCourse(null);
		Lesson lesson = courseService.getCourseModulesByCourse(course).get(0).getLesson();
		lesson.setContent("[{\"type\":\"audio\",\"properties\":{\"uuid\":\"" + audioUuid + "\"}},"
		        + "{\"type\":\"file\",\"properties\":{\"uuid\":\"" + pdfUuid + "\",\"title\":{\"en\":\"Guide\"}}}]");
		Context.getService(TrainingLessonService.class).saveLesson(lesson);
		
		assertEquals(Arrays.asList("course.json", "media/" + audioUuid, "media/" + pdfUuid),
		    new ArrayList<>(export(course).keySet()));
	}
	
	@Test
	public void importCourse_shouldStoreTheImageOfAnExerciseQuestionAgainAndShowIt() throws IOException {
		String imageUuid = mediaService.uploadTrainingMedia(IMAGE, "screen.png", "image/png").getUuid();
		String frenchImageUuid = mediaService.uploadTrainingMedia(IMAGE, "ecran.png", "image/png").getUuid();
		Course course = createCourse(null);
		Exercise exercise = courseService.getCourseModulesByCourse(course).get(1).getExercise();
		exercise.setContent("{\"statement\":{\"en\":\"The screen shows a patient.\"},\"image\":{\"uuid\":\"" + imageUuid
		        + "\",\"alt\":{\"en\":\"A patient chart\"},\"languages\":{\"fr\":{\"uuid\":\"" + frenchImageUuid + "\"}}}}");
		Context.getService(TrainingExerciseService.class).saveExercise(exercise);
		Map<String, byte[]> entries = export(course);
		assertEquals(Arrays.asList("course.json", "media/" + imageUuid, "media/" + frenchImageUuid),
		    new ArrayList<>(entries.keySet()));
		
		Course copy = courseService.importCourse(new ByteArrayInputStream(zip(entries)), true);
		
		Exercise copied = courseService.getCourseModulesByCourse(copy).get(1).getExercise();
		String newImageUuid = MAPPER.readTree(copied.getContent()).get("image").get("uuid").asText();
		assertNotEquals(imageUuid, newImageUuid);
		assertNotNull(mediaService.getTrainingMediaByUuid(newImageUuid));
		String newFrenchUuid = MAPPER.readTree(copied.getContent()).at("/image/languages/fr/uuid").asText();
		assertNotEquals(frenchImageUuid, newFrenchUuid);
		assertEquals("ecran.png", mediaService.getTrainingMediaByUuid(newFrenchUuid).getFilename());
	}
	
	@Test
	public void exportCourse_shouldWriteTheCaptionFilesOfAVideo() throws IOException {
		String videoUuid = mediaService.uploadTrainingMedia(IMAGE, "talk.mp4", "video/mp4").getUuid();
		String captionsUuid = mediaService
		        .uploadTrainingMedia("WEBVTT\n".getBytes(StandardCharsets.UTF_8), "talk.fr.vtt", "text/vtt").getUuid();
		Course course = createCourse(null);
		Lesson lesson = courseService.getCourseModulesByCourse(course).get(0).getLesson();
		lesson.setContent("[{\"type\":\"video\",\"properties\":{\"uuid\":\"" + videoUuid
		        + "\",\"captionFiles\":[{\"language\":\"fr\",\"uuid\":\"" + captionsUuid + "\"}]}}]");
		Context.getService(TrainingLessonService.class).saveLesson(lesson);
		
		assertEquals(Arrays.asList("course.json", "media/" + videoUuid, "media/" + captionsUuid),
		    new ArrayList<>(export(course).keySet()));
	}
	
	@Test
	public void importCourse_shouldRejectAnEntryThatIsNotAMediaFileOfTheCourseOrAFolder() throws IOException {
		String mediaUuid = mediaService.uploadTrainingMedia(IMAGE, "chart.png", "image/png").getUuid();
		Map<String, byte[]> entries = export(createCourse(mediaUuid));
		entries.put("course.json", withNewUuids(entries.get("course.json")));
		
		Map<String, byte[]> withNotes = new LinkedHashMap<>(entries);
		withNotes.put("notes.txt", IMAGE);
		byte[] archiveWithNotes = zip(withNotes);
		assertThrows(TrainingRuleException.class,
		    () -> courseService.importCourse(new ByteArrayInputStream(archiveWithNotes), false));
		
		Map<String, byte[]> withUnlistedMedia = new LinkedHashMap<>(entries);
		withUnlistedMedia.put("media/" + UUID.randomUUID(), IMAGE);
		byte[] archiveWithUnlistedMedia = zip(withUnlistedMedia);
		assertThrows(TrainingRuleException.class,
		    () -> courseService.importCourse(new ByteArrayInputStream(archiveWithUnlistedMedia), false));
		
		Map<String, byte[]> withFolder = new LinkedHashMap<>();
		withFolder.put("course.json", entries.get("course.json"));
		withFolder.put("media/", new byte[0]);
		withFolder.put("media/" + mediaUuid, entries.get("media/" + mediaUuid));
		assertNotNull(courseService.importCourse(new ByteArrayInputStream(zip(withFolder)), false));
	}
	
	@Test
	public void importCourse_shouldSkipTheFilesThatMacOSAddsToAnArchive() throws IOException {
		String mediaUuid = mediaService.uploadTrainingMedia(IMAGE, "chart.png", "image/png").getUuid();
		Map<String, byte[]> entries = export(createCourse(mediaUuid));
		Map<String, byte[]> withMacOSFiles = new LinkedHashMap<>();
		withMacOSFiles.put(".DS_Store", IMAGE);
		withMacOSFiles.put("course.json", withNewUuids(entries.get("course.json")));
		withMacOSFiles.put("__MACOSX/._course.json", IMAGE);
		withMacOSFiles.put("media/.DS_Store", IMAGE);
		withMacOSFiles.put("media/" + mediaUuid, entries.get("media/" + mediaUuid));
		withMacOSFiles.put("__MACOSX/media/._" + mediaUuid, IMAGE);
		
		assertNotNull(importMedia(withMacOSFiles));
	}
	
	/**
	 * Exports a course that shows the media and imports it as if on another server.
	 * 
	 * @return the media the imported course shows
	 */
	private TrainingMedia roundTrip(TrainingMedia media) throws IOException {
		Map<String, byte[]> entries = export(createCourse(media.getUuid()));
		entries.put("course.json", withNewUuids(entries.get("course.json")));
		return importMedia(entries);
	}
	
	private TrainingMedia importMedia(Map<String, byte[]> entries) throws IOException {
		Course imported = courseService.importCourse(new ByteArrayInputStream(zip(entries)), false);
		Lesson lesson = courseService.getCourseModulesByCourse(imported).get(0).getLesson();
		String uuid = MAPPER.readTree(lesson.getContent()).get(0).get("properties").get("uuid").asText();
		return mediaService.getTrainingMediaByUuid(uuid);
	}
	
	/**
	 * Creates a course with a lesson, which shows the media if one is given, and an optional exercise.
	 */
	@Test
	public void duplicateCourse_shouldCopyTheLessonsAndExercisesUnderNewUuidsShowingTheSameMedia() {
		String mediaUuid = mediaService.uploadTrainingMedia(IMAGE, "chart.png", "image/png").getUuid();
		Course course = createCourse(mediaUuid);
		course.setPublished(true);
		courseService.saveCourse(course);
		CourseModule sharedLesson = module(course, 2, courseService.getCourseModulesByCourse(course).get(0).getLesson(),
		    null, true);
		courseService.saveCourseModule(sharedLesson);
		
		Course copy = courseService.duplicateCourse(course);
		
		assertNotEquals(course.getUuid(), copy.getUuid());
		assertEquals("Registering patients (copy)", copy.getName());
		assertFalse(copy.getPublished());
		List<CourseModule> modules = courseService.getCourseModulesByCourse(course);
		List<CourseModule> copiedModules = courseService.getCourseModulesByCourse(copy);
		assertEquals(3, copiedModules.size());
		assertNotEquals(modules.get(0).getLesson(), copiedModules.get(0).getLesson());
		assertEquals(copiedModules.get(0).getLesson(), copiedModules.get(2).getLesson());
		assertNotEquals(modules.get(1).getExercise(), copiedModules.get(1).getExercise());
		assertEquals("{\"correctAnswer\":true}", copiedModules.get(1).getExercise().getValidation());
		assertFalse(copiedModules.get(1).getRequired());
		assertEquals(modules.get(0).getLesson().getContent(), copiedModules.get(0).getLesson().getContent());
	}
	
	private static void addName(Course course, Locale locale, String text) {
		CourseName name = new CourseName();
		name.setCourse(course);
		name.setLocale(locale);
		name.setName(text);
		course.getNames().add(name);
	}
	
	private static List<String> fieldNames(JsonNode node) {
		List<String> names = new ArrayList<>();
		node.fieldNames().forEachRemaining(names::add);
		return names;
	}
	
	private Course createCourse(String mediaUuid) {
		Lesson lesson = new Lesson();
		LessonName lessonName = new LessonName();
		lessonName.setLesson(lesson);
		lessonName.setLocale(Locale.ENGLISH);
		lessonName.setName("Why it matters");
		lesson.getNames().add(lessonName);
		lesson.setContent(mediaUuid == null ? "[{\"type\":\"paragraph\",\"content\":{\"en\":\"Text\"}}]"
		        : "[{\"type\":\"image\",\"properties\":{\"uuid\":\"" + mediaUuid + "\",\"alt\":{\"en\":\"Chart\"}}}]");
		Context.getService(TrainingLessonService.class).saveLesson(lesson);
		
		Exercise exercise = new Exercise();
		ExerciseName exerciseName = new ExerciseName();
		exerciseName.setExercise(exercise);
		exerciseName.setLocale(Locale.ENGLISH);
		exerciseName.setName("Check");
		exercise.getNames().add(exerciseName);
		exercise.setExerciseType(ExerciseType.TRUE_FALSE);
		exercise.setContent("{\"statement\":{\"en\":\"OpenMRS is open source.\"}}");
		exercise.setValidation("{\"correctAnswer\":true}");
		Context.getService(TrainingExerciseService.class).saveExercise(exercise);
		
		Course course = new Course();
		CourseName courseName = new CourseName();
		courseName.setCourse(course);
		courseName.setLocale(Locale.ENGLISH);
		courseName.setName("Registering patients");
		course.getNames().add(courseName);
		courseService.saveCourse(course);
		courseService.saveCourseModule(module(course, 0, lesson, null, true));
		courseService.saveCourseModule(module(course, 1, null, exercise, false));
		return course;
	}
	
	private static CourseModule module(Course course, int sortWeight, Lesson lesson, Exercise exercise, boolean required) {
		CourseModule module = new CourseModule();
		module.setCourse(course);
		module.setSortWeight(sortWeight);
		module.setLesson(lesson);
		module.setExercise(exercise);
		module.setModuleType(lesson != null ? CourseModuleType.LESSON : CourseModuleType.EXERCISE);
		module.setRequired(required);
		return module;
	}
	
	private Map<String, byte[]> export(Course course) throws IOException {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		courseService.exportCourse(course, out);
		Map<String, byte[]> entries = new LinkedHashMap<>();
		try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(out.toByteArray()))) {
			ZipEntry entry;
			while ((entry = zip.getNextEntry()) != null) {
				ByteArrayOutputStream data = new ByteArrayOutputStream();
				byte[] buffer = new byte[8192];
				int count;
				while ((count = zip.read(buffer)) != -1) {
					data.write(buffer, 0, count);
				}
				entries.put(entry.getName(), data.toByteArray());
			}
		}
		return entries;
	}
	
	private static byte[] zip(Map<String, byte[]> entries) throws IOException {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		try (ZipOutputStream zip = new ZipOutputStream(out)) {
			for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
				zip.putNextEntry(new ZipEntry(entry.getKey()));
				zip.write(entry.getValue());
				zip.closeEntry();
			}
		}
		return out.toByteArray();
	}
	
	/**
	 * Gives the course, its modules, lessons and exercises new uuids, as if they came from another
	 * server. The media keep theirs: an import stores them under new ones anyway.
	 */
	private static byte[] withNewUuids(byte[] courseJson) throws IOException {
		String json = new String(courseJson, StandardCharsets.UTF_8);
		JsonNode course = MAPPER.readTree(json);
		List<String> uuids = new ArrayList<>();
		uuids.add(course.get("uuid").asText());
		for (JsonNode module : course.get("modules")) {
			uuids.add(module.get("uuid").asText());
			uuids.add(module.path(module.has("lesson") ? "lesson" : "exercise").get("uuid").asText());
		}
		for (String uuid : uuids) {
			json = json.replace(uuid, UUID.randomUUID().toString());
		}
		return json.getBytes(StandardCharsets.UTF_8);
	}
}
