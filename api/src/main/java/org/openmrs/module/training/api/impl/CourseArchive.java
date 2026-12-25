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

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.NoSuchFileException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.StringUtils;
import org.openmrs.BaseOpenmrsData;
import org.openmrs.api.APIException;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.api.CourseAlreadyImportedException;
import org.openmrs.module.training.api.TrainingCourseService;
import org.openmrs.module.training.api.TrainingExerciseService;
import org.openmrs.module.training.api.TrainingLessonService;
import org.openmrs.module.training.api.TrainingMediaService;
import org.openmrs.module.training.api.TrainingRuleException;
import org.openmrs.module.training.api.util.LocalizedTextUtil;
import org.openmrs.module.training.api.util.TrainingJsonUtil;
import org.openmrs.module.training.api.validator.TrainingJsonSchemaValidator;
import org.openmrs.module.training.model.Course;
import org.openmrs.module.training.model.CourseCategory;
import org.openmrs.module.training.model.CourseDescription;
import org.openmrs.module.training.model.CourseModule;
import org.openmrs.module.training.model.CourseModuleType;
import org.openmrs.module.training.model.CourseName;
import org.openmrs.module.training.model.Exercise;
import org.openmrs.module.training.model.ExerciseName;
import org.openmrs.module.training.model.ExerciseType;
import org.openmrs.module.training.model.Lesson;
import org.openmrs.module.training.model.LessonDescription;
import org.openmrs.module.training.model.LessonName;
import org.openmrs.module.training.model.TrainingMedia;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Writes a course to a course archive and creates a course from one. An archive is a ZIP file whose
 * first entry, course.json, holds the course with its modules, lessons and exercises, followed by
 * each media file the lessons and exercises show as media/&lt;uuid&gt;. A course.json on its own is
 * accepted too, for a course without media files.
 */
final class CourseArchive {
	
	private static final String COURSE_ENTRY = "course.json";
	
	private static final String MEDIA_FOLDER = "media/";
	
	private static final int FORMAT_VERSION = 1;
	
	private static final long MAX_COURSE_JSON_SIZE = 10L * 1024 * 1024;
	
	/**
	 * The media of an archive may together be this many times the largest file size. A ZIP file can
	 * hold far more than its own size, so without a limit a small archive could fill the disk.
	 */
	private static final int MAX_MEDIA_SIZE_IN_FILES = 20;
	
	private static final byte[] ZIP_SIGNATURE = { 'P', 'K', 3, 4 };
	
	private static final List<String> MEDIA_BLOCK_TYPES = Arrays.asList("image", "video", "audio", "file");
	
	private static final ObjectMapper MAPPER = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
	
	private CourseArchive() {
	}
	
	/**
	 * Writes the course and the media files its lessons and exercises show. A lesson or exercise that
	 * shows media which is voided or no longer exists keeps its reference, without a file.
	 *
	 * @throws IOException if a media file cannot be read from the disk
	 */
	static void write(Course course, List<CourseModule> modules, OutputStream out) throws IOException {
		Map<String, TrainingMedia> media = new LinkedHashMap<>();
		ObjectNode root = toCourseNode(course, modules, media);
		ArrayNode mediaNodes = root.putArray("media");
		for (TrainingMedia file : media.values()) {
			mediaNodes.addObject().put("uuid", file.getUuid()).put("filename", file.getFilename()).put("contentType",
			    file.getContentType());
		}
		
		ZipOutputStream zip = new ZipOutputStream(out);
		zip.putNextEntry(new ZipEntry(COURSE_ENTRY));
		zip.write(MAPPER.writeValueAsBytes(root));
		zip.closeEntry();
		TrainingMediaService mediaService = Context.getService(TrainingMediaService.class);
		for (TrainingMedia file : media.values()) {
			zip.putNextEntry(new ZipEntry(MEDIA_FOLDER + file.getUuid()));
			try (InputStream content = mediaService.getTrainingMediaContent(file)) {
				IOUtils.copy(content, zip);
			}
			catch (NoSuchFileException e) {
				throw new APIException("training.media.fileMissing", new Object[] { file.getFilename(), file.getUuid() }, e);
			}
			zip.closeEntry();
		}
		zip.finish();
	}
	
	/**
	 * Creates an unpublished copy of the course, with copies of its lessons and exercises under new
	 * uuids. The copy's names add the word for a copy in each language; its lessons show the same media
	 * files.
	 *
	 * @throws org.openmrs.api.ValidationException if the copy is invalid, such as when a name with the
	 *             added word is too long
	 */
	static Course copy(Course course, List<CourseModule> modules) {
		ObjectNode root = toCourseNodeWithNewUuids(course, modules);
		addCopyToNames(root);
		return save(new Course(), root, Collections.emptyMap());
	}
	
	/**
	 * Creates an unpublished revision of the course, which copies the lessons and exercises as
	 * {@link #copy} does and keeps the names.
	 */
	static Course revise(Course course, List<CourseModule> modules, int revision) {
		Course next = new Course();
		next.setSeriesUuid(course.getSeriesUuid());
		next.setRevision(revision);
		return save(next, toCourseNodeWithNewUuids(course, modules), Collections.emptyMap());
	}
	
	private static void addCopyToNames(ObjectNode course) {
		ObjectNode names = (ObjectNode) course.get("name");
		names.fields()
		        .forEachRemaining(name -> names.put(name.getKey(),
		            Context.getMessageSourceService().getMessage("training.course.copyName",
		                new Object[] { LocalizedTextUtil.strip(name.getValue().asText()) },
		                LocalizedTextUtil.toLocale(name.getKey()))));
	}
	
	/**
	 * Whether a course that is not retired has one of the course's names in the same language, so that
	 * students would see two courses of that name.
	 */
	private static boolean sharesANameWithAnOpenCourse(JsonNode course) {
		Map<Locale, String> names = new HashMap<>();
		course.get("name").fields().forEachRemaining(
		    name -> names.put(LocalizedTextUtil.toLocale(name.getKey()), LocalizedTextUtil.strip(name.getValue().asText())));
		return Context.getService(TrainingCourseService.class).getAllCourses(false).stream()
		        .flatMap(openCourse -> openCourse.getNames().stream())
		        .anyMatch(name -> !name.getVoided() && name.getName().equals(names.get(name.getLocale())));
	}
	
	/**
	 * Gives the course, its modules, lessons and exercises new uuids. A lesson in two modules stays one
	 * lesson.
	 */
	private static void giveNewUuids(ObjectNode course) {
		Map<String, String> newUuids = new HashMap<>();
		course.put("uuid", UUID.randomUUID().toString());
		for (JsonNode module : course.get("modules")) {
			((ObjectNode) module).put("uuid", UUID.randomUUID().toString());
			ObjectNode item = (ObjectNode) (module.has("lesson") ? module.get("lesson") : module.get("exercise"));
			item.put("uuid", newUuids.computeIfAbsent(item.get("uuid").asText(), uuid -> UUID.randomUUID().toString()));
		}
	}
	
	private static ObjectNode toCourseNodeWithNewUuids(Course course, List<CourseModule> modules) {
		ObjectNode root = toCourseNode(course, modules, new HashMap<>());
		giveNewUuids(root);
		return root;
	}
	
	private static ObjectNode toCourseNode(Course course, List<CourseModule> modules, Map<String, TrainingMedia> media) {
		ObjectNode root = MAPPER.createObjectNode();
		root.put("formatVersion", FORMAT_VERSION);
		root.put("uuid", course.getUuid());
		root.set("name", toTexts(course.getNames(), CourseName::getLocale, CourseName::getName));
		putTexts(root, "description",
		    toTexts(course.getDescriptions(), CourseDescription::getLocale, CourseDescription::getDescription));
		if (course.getPassMark() != null) {
			root.put("passMark", course.getPassMark());
		}
		if (course.getValidMonths() != null) {
			root.put("validMonths", course.getValidMonths());
		}
		if (course.getObjectives() != null) {
			root.set("objectives", TrainingJsonUtil.parseJsonNode(course.getObjectives()));
		}
		if (course.getAudience() != null) {
			root.set("audience", TrainingJsonUtil.parseJsonNode(course.getAudience()));
		}
		if (!course.getCategories().isEmpty()) {
			ArrayNode categoryNodes = root.putArray("categories");
			course.getCategories().stream().sorted(Comparator.comparing(CourseCategory::getUuid))
			        .forEach(category -> categoryNodes.addObject().put("uuid", category.getUuid()).set("name",
			            TrainingJsonUtil.parseJsonNode(category.getNames())));
		}
		ArrayNode moduleNodes = root.putArray("modules");
		for (CourseModule module : modules) {
			ObjectNode moduleNode = moduleNodes.addObject();
			moduleNode.put("uuid", module.getUuid());
			moduleNode.put("required", module.getRequired());
			if (module.getModuleType() == CourseModuleType.LESSON) {
				moduleNode.set("lesson", toLessonNode(module.getLesson(), media));
			} else {
				moduleNode.set("exercise", toExerciseNode(module.getExercise(), media));
			}
		}
		return root;
	}
	
	private static ObjectNode toLessonNode(Lesson lesson, Map<String, TrainingMedia> media) {
		ObjectNode node = MAPPER.createObjectNode();
		node.put("uuid", lesson.getUuid());
		node.set("name", toTexts(lesson.getNames(), LessonName::getLocale, LessonName::getName));
		putTexts(node, "description",
		    toTexts(lesson.getDescriptions(), LessonDescription::getLocale, LessonDescription::getDescription));
		if (lesson.getEstimatedMinutes() != null) {
			node.put("estimatedMinutes", lesson.getEstimatedMinutes());
		}
		JsonNode content = TrainingJsonUtil.parseJsonNode(lesson.getContent());
		addMedia(mediaProperties(content), media);
		node.set("content", content);
		return node;
	}
	
	private static void addMedia(List<ObjectNode> mediaProperties, Map<String, TrainingMedia> media) {
		TrainingMediaService mediaService = Context.getService(TrainingMediaService.class);
		for (ObjectNode properties : mediaProperties) {
			TrainingMedia file = mediaService.getTrainingMediaByUuid(properties.get("uuid").asText());
			if (file != null && !file.getVoided()) {
				media.put(file.getUuid(), file);
			}
		}
	}
	
	private static ObjectNode toExerciseNode(Exercise exercise, Map<String, TrainingMedia> media) {
		ObjectNode node = MAPPER.createObjectNode();
		node.put("uuid", exercise.getUuid());
		node.set("name", toTexts(exercise.getNames(), ExerciseName::getLocale, ExerciseName::getName));
		node.put("exerciseType", exercise.getExerciseType().name());
		JsonNode content = TrainingJsonUtil.parseJsonNode(exercise.getContent());
		addMedia(exerciseImages(content), media);
		node.set("content", content);
		if (StringUtils.isNotBlank(exercise.getValidation())) {
			node.set("validation", TrainingJsonUtil.parseJsonNode(exercise.getValidation()));
		}
		if (StringUtils.isNotBlank(exercise.getFeedback())) {
			node.set("feedback", TrainingJsonUtil.parseJsonNode(exercise.getFeedback()));
		}
		node.put("allowRetry", exercise.getAllowRetry());
		if (exercise.getEstimatedMinutes() != null) {
			node.put("estimatedMinutes", exercise.getEstimatedMinutes());
		}
		return node;
	}
	
	/**
	 * Creates the course as an unpublished draft. Its modules, lessons and exercises keep their uuids,
	 * unless it is read as a copy; its media files are stored again, under new uuids that the lessons
	 * and exercises then show. Its names add the word for a copy, as a duplicate's do, when a course
	 * that is not retired has one of them in the same language.
	 *
	 * @param asCopy whether to give the course, its modules, lessons and exercises new uuids
	 * @throws CourseAlreadyImportedException if a uuid in the file is taken and it is not read as a
	 *             copy
	 * @throws TrainingRuleException if the file is not a course archive, or a media file is missing,
	 *             too large or of a type that is not allowed
	 * @throws org.openmrs.api.ValidationException if course.json, or something in it, is invalid
	 */
	static Course read(InputStream in, TrainingJsonSchemaValidator validator, boolean asCopy) throws IOException {
		BufferedInputStream buffered = new BufferedInputStream(in);
		if (!startsWithZipSignature(buffered)) {
			JsonNode course = readCourseJson(buffered, validator, asCopy);
			requireNoMedia(course);
			return save(new Course(), course, new HashMap<>());
		}
		
		ZipInputStream zip = new ZipInputStream(buffered);
		ZipEntry entry = nextEntry(zip);
		if (entry == null || !COURSE_ENTRY.equals(entry.getName())) {
			throw new TrainingRuleException("training.course.archive.firstEntry");
		}
		JsonNode course = readCourseJson(zip, validator, asCopy);
		
		Map<String, JsonNode> mediaNodes = new HashMap<>();
		for (JsonNode media : course.path("media")) {
			mediaNodes.put(media.get("uuid").asText(), media);
		}
		// Each file is stored as soon as it is read, so that only one is in memory at a time.
		Map<String, String> newMediaUuids = new HashMap<>();
		TrainingMediaService mediaService = Context.getService(TrainingMediaService.class);
		long maxFileSize = mediaService.getMaxFileSize();
		long maxTotalSize = maxFileSize * MAX_MEDIA_SIZE_IN_FILES;
		long totalSize = 0;
		while ((entry = nextEntry(zip)) != null) {
			// Zip tools add the media folder itself when an archive is put together by hand.
			if (entry.isDirectory()) {
				continue;
			}
			String name = entry.getName();
			String uuid = name.startsWith(MEDIA_FOLDER) ? name.substring(MEDIA_FOLDER.length()) : null;
			JsonNode media = mediaNodes.get(uuid);
			// Anything else would be read for nothing, and could hide a mistake in the archive.
			if (media == null || newMediaUuids.containsKey(uuid)) {
				throw new TrainingRuleException("training.course.archive.unexpectedEntry",
				        StringUtils.abbreviate(name, 100));
			}
			byte[] data = readAtMost(zip, maxFileSize,
			    () -> new TrainingRuleException("training.media.file.tooLarge", maxFileSize));
			totalSize += data.length;
			if (totalSize > maxTotalSize) {
				throw new TrainingRuleException("training.course.archive.mediaTooLarge", maxTotalSize);
			}
			String filename = media.get("filename").asText();
			String contentType = media.get("contentType").asText();
			newMediaUuids.put(uuid, mediaService.uploadTrainingMedia(data, filename, contentType).getUuid());
		}
		for (String uuid : mediaNodes.keySet()) {
			if (!newMediaUuids.containsKey(uuid)) {
				throw new TrainingRuleException("training.course.archive.mediaMissing", uuid);
			}
		}
		return save(new Course(), course, newMediaUuids);
	}
	
	/**
	 * Reads the next entry's header, skipping the files that macOS adds when it compresses a folder. A
	 * malformed entry name is a broken archive, like any other read error.
	 */
	private static ZipEntry nextEntry(ZipInputStream zip) throws IOException {
		try {
			ZipEntry entry;
			do {
				entry = zip.getNextEntry();
			} while (entry != null && isAddedByMacOS(entry.getName()));
			return entry;
		}
		catch (IllegalArgumentException e) {
			throw new IOException("an entry name is malformed", e);
		}
	}
	
	private static boolean isAddedByMacOS(String name) {
		return name.startsWith("__MACOSX/") || name.equals(".DS_Store") || name.endsWith("/.DS_Store");
	}
	
	private static boolean startsWithZipSignature(BufferedInputStream in) throws IOException {
		in.mark(ZIP_SIGNATURE.length);
		byte[] start = new byte[ZIP_SIGNATURE.length];
		int read = 0;
		while (read < start.length) {
			int count = in.read(start, read, start.length - read);
			if (count < 0) {
				break;
			}
			read += count;
		}
		in.reset();
		return read == start.length && Arrays.equals(start, ZIP_SIGNATURE);
	}
	
	private static JsonNode readCourseJson(InputStream in, TrainingJsonSchemaValidator validator, boolean asCopy)
	        throws IOException {
		byte[] json = readAtMost(in, MAX_COURSE_JSON_SIZE,
		    () -> new TrainingRuleException("training.course.archive.courseJsonTooLarge", MAX_COURSE_JSON_SIZE));
		JsonNode course;
		try {
			course = MAPPER.readTree(json);
		}
		catch (JsonProcessingException e) {
			throw new TrainingRuleException("training.course.archive.courseJsonInvalid");
		}
		if (course == null) {
			throw new TrainingRuleException("training.course.archive.courseJsonEmpty");
		}
		validator.validateCourseArchive(course);
		requireUnusedUuids(course, !asCopy);
		if (asCopy) {
			giveNewUuids((ObjectNode) course);
		}
		if (sharesANameWithAnOpenCourse(course)) {
			addCopyToNames((ObjectNode) course);
		}
		return course;
	}
	
	private static void requireNoMedia(JsonNode course) {
		if (course.path("media").size() > 0) {
			throw new TrainingRuleException("training.course.archive.mediaNeedsZip");
		}
	}
	
	/**
	 * Requires each uuid to be used once in the file and, if asked, to be new to the server. A lesson
	 * that several modules share, as an export writes it, is the same object each time it appears, so
	 * it may repeat. An exercise may not, because a course can hold each exercise once.
	 */
	private static void requireUnusedUuids(JsonNode course, boolean newToServer) {
		TrainingCourseService courseService = Context.getService(TrainingCourseService.class);
		Map<String, JsonNode> seen = new HashMap<>();
		requireUnused(course, false, seen, newToServer, courseService::getCourseByUuid);
		for (JsonNode module : course.get("modules")) {
			requireUnused(module, false, seen, newToServer, courseService::getCourseModuleByUuid);
			if (module.has("lesson")) {
				requireUnused(module.get("lesson"), true, seen, newToServer,
				    Context.getService(TrainingLessonService.class)::getLessonByUuid);
			} else {
				requireUnused(module.get("exercise"), false, seen, newToServer,
				    Context.getService(TrainingExerciseService.class)::getExerciseByUuid);
			}
		}
	}
	
	private static void requireUnused(JsonNode node, boolean mayRepeat, Map<String, JsonNode> seen, boolean newToServer,
	        Function<String, ?> lookUp) {
		String uuid = node.get("uuid").asText();
		// The database compares uuids without regard to case.
		JsonNode earlier = seen.putIfAbsent(uuid.toLowerCase(Locale.ROOT), node);
		if (earlier != null) {
			if (mayRepeat && earlier.equals(node)) {
				return;
			}
			throw new TrainingRuleException("training.course.archive.uuidRepeated", uuid);
		}
		if (newToServer && lookUp.apply(uuid) != null) {
			throw new CourseAlreadyImportedException(uuid);
		}
	}
	
	private static Course save(Course course, JsonNode node, Map<String, String> newMediaUuids) {
		course.setUuid(node.get("uuid").asText());
		course.setNames(toItems(node.get("name"), () -> {
			CourseName name = new CourseName();
			name.setCourse(course);
			return name;
		}, CourseName::setLocale, CourseName::setName));
		course.setDescriptions(toItems(node.path("description"), () -> {
			CourseDescription description = new CourseDescription();
			description.setCourse(course);
			return description;
		}, CourseDescription::setLocale, CourseDescription::setDescription));
		if (node.has("passMark")) {
			course.setPassMark(node.get("passMark").asInt());
		}
		if (node.has("validMonths")) {
			course.setValidMonths(node.get("validMonths").asInt());
		}
		if (node.has("objectives")) {
			course.setObjectives(node.get("objectives").toString());
		}
		if (node.has("audience")) {
			course.setAudience(node.get("audience").toString());
		}
		for (JsonNode category : node.path("categories")) {
			course.getCategories().add(findOrSaveCategory(category));
		}
		TrainingCourseService courseService = Context.getService(TrainingCourseService.class);
		courseService.saveCourse(course);
		
		// A lesson may be in more than one module of the course.
		Map<String, Lesson> lessons = new HashMap<>();
		int sortWeight = 0;
		for (JsonNode moduleNode : node.get("modules")) {
			CourseModule module = new CourseModule();
			module.setUuid(moduleNode.get("uuid").asText());
			module.setCourse(course);
			module.setRequired(moduleNode.get("required").asBoolean());
			module.setSortWeight(sortWeight++);
			if (moduleNode.has("lesson")) {
				JsonNode lessonNode = moduleNode.get("lesson");
				module.setModuleType(CourseModuleType.LESSON);
				module.setLesson(
				    lessons.computeIfAbsent(lessonNode.get("uuid").asText(), uuid -> saveLesson(lessonNode, newMediaUuids)));
			} else {
				JsonNode exerciseNode = moduleNode.get("exercise");
				module.setModuleType(CourseModuleType.EXERCISE);
				module.setExercise(saveExercise(exerciseNode, newMediaUuids));
			}
			courseService.saveCourseModule(module);
		}
		return course;
	}
	
	/**
	 * Uses the server's category with the same uuid or the same English name, so that courses from
	 * another server join the categories used here.
	 */
	private static CourseCategory findOrSaveCategory(JsonNode node) {
		TrainingCourseService courseService = Context.getService(TrainingCourseService.class);
		String uuid = node.get("uuid").asText();
		CourseCategory existing = courseService.getCourseCategoryByUuid(uuid);
		if (existing != null) {
			return existing;
		}
		String englishName = node.get("name").get("en").asText();
		for (CourseCategory category : courseService.getCourseCategories()) {
			if (englishName.equalsIgnoreCase(TrainingJsonUtil.parseJsonNode(category.getNames()).get("en").asText())) {
				return category;
			}
		}
		CourseCategory category = new CourseCategory();
		category.setUuid(uuid);
		category.setNames(node.get("name").toString());
		return courseService.saveCourseCategory(category);
	}
	
	private static Lesson saveLesson(JsonNode node, Map<String, String> newMediaUuids) {
		Lesson lesson = new Lesson();
		lesson.setUuid(node.get("uuid").asText());
		lesson.setNames(toItems(node.get("name"), () -> {
			LessonName name = new LessonName();
			name.setLesson(lesson);
			return name;
		}, LessonName::setLocale, LessonName::setName));
		lesson.setDescriptions(toItems(node.path("description"), () -> {
			LessonDescription description = new LessonDescription();
			description.setLesson(lesson);
			return description;
		}, LessonDescription::setLocale, LessonDescription::setDescription));
		if (node.has("estimatedMinutes")) {
			lesson.setEstimatedMinutes(node.get("estimatedMinutes").asInt());
		}
		JsonNode content = node.get("content").deepCopy();
		useNewMediaUuids(mediaProperties(content), newMediaUuids);
		lesson.setContent(content.toString());
		return Context.getService(TrainingLessonService.class).saveLesson(lesson);
	}
	
	private static void useNewMediaUuids(List<ObjectNode> mediaProperties, Map<String, String> newMediaUuids) {
		for (ObjectNode properties : mediaProperties) {
			String newUuid = newMediaUuids.get(properties.get("uuid").asText());
			if (newUuid != null) {
				properties.put("uuid", newUuid);
			}
		}
	}
	
	private static Exercise saveExercise(JsonNode node, Map<String, String> newMediaUuids) {
		Exercise exercise = new Exercise();
		exercise.setUuid(node.get("uuid").asText());
		exercise.setNames(toItems(node.get("name"), () -> {
			ExerciseName name = new ExerciseName();
			name.setExercise(exercise);
			return name;
		}, ExerciseName::setLocale, ExerciseName::setName));
		exercise.setExerciseType(ExerciseType.valueOf(node.get("exerciseType").asText()));
		JsonNode content = node.get("content").deepCopy();
		useNewMediaUuids(exerciseImages(content), newMediaUuids);
		exercise.setContent(content.toString());
		if (node.has("validation")) {
			exercise.setValidation(node.get("validation").toString());
		}
		if (node.has("feedback")) {
			exercise.setFeedback(node.get("feedback").toString());
		}
		if (node.has("allowRetry")) {
			exercise.setAllowRetry(node.get("allowRetry").asBoolean());
		}
		if (node.has("estimatedMinutes")) {
			exercise.setEstimatedMinutes(node.get("estimatedMinutes").asInt());
		}
		return Context.getService(TrainingExerciseService.class).saveExercise(exercise);
	}
	
	/**
	 * @return the objects that name a stored media file by its uuid: the properties of the blocks that
	 *         show one, their caption files and their media in other languages
	 */
	private static List<ObjectNode> mediaProperties(JsonNode content) {
		List<ObjectNode> properties = new ArrayList<>();
		for (JsonNode block : content) {
			String type = block.path("type").asText();
			JsonNode blockProperties = block.path("properties");
			if (MEDIA_BLOCK_TYPES.contains(type)) {
				addStoredMedia(properties, blockProperties);
			}
			for (JsonNode captionFile : blockProperties.path("captionFiles")) {
				properties.add((ObjectNode) captionFile);
			}
		}
		return properties;
	}
	
	/**
	 * Adds the media and the ones shown instead in other languages, except those that are only linked.
	 */
	private static void addStoredMedia(List<ObjectNode> stored, JsonNode media) {
		if (media.hasNonNull("uuid")) {
			stored.add((ObjectNode) media);
		}
		for (JsonNode languageMedia : media.path("languages")) {
			addStoredMedia(stored, languageMedia);
		}
	}
	
	/**
	 * @return the stored images shown with the exercise and with each of its questions, in every
	 *         language
	 */
	private static List<ObjectNode> exerciseImages(JsonNode content) {
		List<ObjectNode> images = new ArrayList<>();
		addStoredMedia(images, content.path("image"));
		for (JsonNode question : content.path("questions")) {
			images.addAll(exerciseImages(question.path("content")));
		}
		return images;
	}
	
	private static <T extends BaseOpenmrsData> ObjectNode toTexts(Set<T> items, Function<T, Locale> locale,
	        Function<T, String> text) {
		return MAPPER.valueToTree(LocalizedTextUtil.toMap(items, locale, text));
	}
	
	private static void putTexts(ObjectNode node, String field, ObjectNode texts) {
		if (texts.size() > 0) {
			node.set(field, texts);
		}
	}
	
	private static <T> Set<T> toItems(JsonNode texts, Supplier<T> newItem, BiConsumer<T, Locale> setLocale,
	        BiConsumer<T, String> setText) {
		Set<T> items = new HashSet<>();
		// pt-BR and pt_BR are the same locale.
		Set<Locale> locales = new HashSet<>();
		Iterator<Map.Entry<String, JsonNode>> fields = texts.fields();
		while (fields.hasNext()) {
			Map.Entry<String, JsonNode> field = fields.next();
			Locale locale = LocalizedTextUtil.toLocale(field.getKey());
			if (!locales.add(locale)) {
				throw new TrainingRuleException("training.course.archive.localeRepeated", locale.toLanguageTag());
			}
			String text = LocalizedTextUtil.strip(field.getValue().asText());
			if (!text.isEmpty()) {
				T item = newItem.get();
				setLocale.accept(item, locale);
				setText.accept(item, text);
				items.add(item);
			}
		}
		return items;
	}
	
	private static byte[] readAtMost(InputStream in, long maxSize, Supplier<TrainingRuleException> tooLarge)
	        throws IOException {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		byte[] buffer = new byte[8192];
		int count;
		while ((count = in.read(buffer)) != -1) {
			if (out.size() + count > maxSize) {
				throw tooLarge.get();
			}
			out.write(buffer, 0, count);
		}
		return out.toByteArray();
	}
}
