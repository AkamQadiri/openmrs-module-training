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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.apache.commons.lang3.StringUtils;
import org.openmrs.module.training.api.util.LocalizedTextUtil;
import org.openmrs.module.training.api.util.TrainingJsonUtil;
import org.openmrs.module.training.model.Course;
import org.openmrs.module.training.model.CourseDescription;
import org.openmrs.module.training.model.CourseModule;
import org.openmrs.module.training.model.CourseName;
import org.openmrs.module.training.model.Exercise;
import org.openmrs.module.training.model.ExerciseName;
import org.openmrs.module.training.model.Lesson;
import org.openmrs.module.training.model.LessonDescription;
import org.openmrs.module.training.model.LessonName;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * Finds the languages that a course is translated into: those that every text of the course has,
 * from its names to the texts inside its lessons and exercises. A text without English, such as an
 * empty table cell, needs no translation. Nor do the texts that students find or type rather than
 * read: the names of a dictionary's concepts, which the dictionary may have in a few languages only
 * and which grading accepts in any language, and the IDs of form questions.
 */
final class CourseLanguages {
	
	private static final Pattern LANGUAGE_KEY = Pattern.compile("[a-z]{2,3}(-[A-Z]{2})?");
	
	/** The fields that hold a concept of the dictionary with its name. */
	private static final List<String> CONCEPT_FIELDS = Arrays.asList("concept", "answer", "severity");
	
	private Set<String> common;
	
	private CourseLanguages() {
	}
	
	/**
	 * @return the languages, English first and the others in alphabetical order
	 */
	static List<String> of(Course course, List<CourseModule> modules) {
		CourseLanguages languages = new CourseLanguages();
		languages.add(LocalizedTextUtil.toMap(course.getNames(), CourseName::getLocale, CourseName::getName));
		languages.add(LocalizedTextUtil.toMap(course.getDescriptions(), CourseDescription::getLocale,
		    CourseDescription::getDescription));
		languages.addJson(course.getObjectives());
		languages.addJson(course.getAudience());
		for (CourseModule module : modules) {
			Lesson lesson = module.getLesson();
			if (lesson != null) {
				languages.add(LocalizedTextUtil.toMap(lesson.getNames(), LessonName::getLocale, LessonName::getName));
				languages.add(LocalizedTextUtil.toMap(lesson.getDescriptions(), LessonDescription::getLocale,
				    LessonDescription::getDescription));
				languages.addJson(lesson.getContent());
			} else {
				Exercise exercise = module.getExercise();
				languages.add(LocalizedTextUtil.toMap(exercise.getNames(), ExerciseName::getLocale, ExerciseName::getName));
				languages.addJson(exercise.getContent());
				languages.addJson(exercise.getFeedback());
			}
		}
		List<String> result = new ArrayList<>();
		// Every text that counts has English.
		if (languages.common != null) {
			languages.common.remove("en");
			result.add("en");
			result.addAll(languages.common);
		}
		return result;
	}
	
	private void add(Map<String, String> text) {
		Set<String> languages = text.entrySet().stream().filter(entry -> StringUtils.isNotBlank(entry.getValue()))
		        .map(entry -> entry.getKey().split("[-_]")[0]).collect(Collectors.toCollection(TreeSet::new));
		if (!languages.contains("en")) {
			return;
		}
		if (common == null) {
			common = languages;
		} else {
			common.retainAll(languages);
		}
	}
	
	private void addJson(String json) {
		if (StringUtils.isNotBlank(json)) {
			addNode(TrainingJsonUtil.parseJsonNode(json), null, null);
		}
	}
	
	/**
	 * Finds the localized texts in the JSON: the objects keyed by language only.
	 *
	 * @param field the name of the field that holds the node, or of the array that holds it
	 * @param parentField the name of the field that holds that field's object
	 */
	private void addNode(JsonNode node, String field, String parentField) {
		if ("conceptName".equals(field) || "id".equals(field)
		        || "name".equals(field) && CONCEPT_FIELDS.contains(parentField)) {
			return;
		}
		if (node.isObject() && isLocalizedText(node)) {
			Map<String, String> text = new HashMap<>();
			node.fields().forEachRemaining(entry -> text.put(entry.getKey(), entry.getValue().asText()));
			add(text);
		} else if (node.isObject()) {
			node.fields().forEachRemaining(entry -> addNode(entry.getValue(), entry.getKey(), field));
		} else {
			node.elements().forEachRemaining(element -> addNode(element, field, parentField));
		}
	}
	
	private static boolean isLocalizedText(JsonNode node) {
		for (Iterator<Map.Entry<String, JsonNode>> fields = node.fields(); fields.hasNext();) {
			Map.Entry<String, JsonNode> field = fields.next();
			if (!LANGUAGE_KEY.matcher(field.getKey()).matches() || !field.getValue().isTextual()) {
				return false;
			}
		}
		return true;
	}
}
