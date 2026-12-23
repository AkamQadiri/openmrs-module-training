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

import java.util.Arrays;
import java.util.Collections;
import java.util.Locale;

import org.junit.jupiter.api.Test;
import org.openmrs.module.training.model.Course;
import org.openmrs.module.training.model.CourseModule;
import org.openmrs.module.training.model.CourseName;
import org.openmrs.module.training.model.Exercise;
import org.openmrs.module.training.model.ExerciseName;
import org.openmrs.module.training.model.Lesson;
import org.openmrs.module.training.model.LessonName;

public class CourseLanguagesTest {
	
	@Test
	public void of_shouldGiveTheLanguagesThatEveryTextOfTheCourseIsIn() {
		Course course = course("en", "fr", "es");
		Lesson lesson = new Lesson();
		lesson.getNames().add(lessonName(Locale.ENGLISH));
		lesson.getNames().add(lessonName(Locale.FRENCH));
		lesson.getNames().add(lessonName(new Locale("es")));
		lesson.setContent("[{\"type\":\"paragraph\",\"text\":{\"en\":\"Hello\",\"fr\":\"Bonjour\",\"es\":\" \"}},"
		        + "{\"type\":\"table\",\"rows\":[[{},{\"en\":\"\",\"es\":\"\"}]]}]");
		CourseModule module = new CourseModule();
		module.setLesson(lesson);
		
		assertEquals(Arrays.asList("en", "fr"), CourseLanguages.of(course, Collections.singletonList(module)));
	}
	
	@Test
	public void of_shouldKeepHebrewAndIndonesianWhoseLocalesHaveLegacyCodesBeforeJava17() {
		Course course = course("en", "he", "id");
		Lesson lesson = new Lesson();
		lesson.getNames().add(lessonName(Locale.ENGLISH));
		lesson.getNames().add(lessonName(new Locale("he")));
		lesson.getNames().add(lessonName(new Locale("id")));
		lesson.setContent("[{\"type\":\"paragraph\",\"text\":{\"en\":\"Hello\",\"he\":\"שלום\",\"id\":\"Halo\"}}]");
		CourseModule module = new CourseModule();
		module.setLesson(lesson);
		
		assertEquals(Arrays.asList("en", "he", "id"), CourseLanguages.of(course, Collections.singletonList(module)));
	}
	
	@Test
	public void of_shouldLeaveOutTheDictionaryNamesAndQuestionIdsThatStudentsFindOrType() {
		Course course = course("en", "ar");
		Exercise concept = exercise(
		    "{\"requirements\":{\"name\":{\"primary\":{\"en\":\"Blood Type\",\"ar\":\"فصيلة الدم\"}},"
		            + "\"codedProperties\":[{\"conceptName\":{\"en\":\"Ab negative\",\"fr\":\"AB negatif\"}}],"
		            + "\"setMembers\":[{\"conceptName\":{\"en\":\"Weight (kg)\"}}]}}");
		Exercise form = exercise("{\"requirements\":{\"pages\":[{\"sections\":[{\"questions\":[{\"id\":{\"en\":\"weight\"},"
		        + "\"label\":{\"en\":\"Weight (kg)\",\"ar\":\"الوزن (كغ)\"},"
		        + "\"questionOptions\":{\"concept\":{\"id\":\"5089AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA\",\"name\":{\"en\":\"Weight (kg)\"}}}}]}]}]}}");
		
		assertEquals(Arrays.asList("en", "ar"), CourseLanguages.of(course, Arrays.asList(module(concept), module(form))));
	}
	
	@Test
	public void of_shouldPutEnglishFirst() {
		assertEquals(Arrays.asList("en", "ar", "fr"), CourseLanguages.of(course("fr", "en", "ar"), Collections.emptyList()));
	}
	
	private static Course course(String... languages) {
		Course course = new Course();
		for (String language : languages) {
			CourseName name = new CourseName();
			name.setLocale(new Locale(language));
			name.setName("Forms");
			course.getNames().add(name);
		}
		return course;
	}
	
	private static Exercise exercise(String content) {
		Exercise exercise = new Exercise();
		for (String language : new String[] { "en", "ar" }) {
			ExerciseName name = new ExerciseName();
			name.setLocale(new Locale(language));
			name.setName("Practice");
			exercise.getNames().add(name);
		}
		exercise.setContent(content);
		return exercise;
	}
	
	private static CourseModule module(Exercise exercise) {
		CourseModule module = new CourseModule();
		module.setExercise(exercise);
		return module;
	}
	
	private static LessonName lessonName(Locale locale) {
		LessonName name = new LessonName();
		name.setLocale(locale);
		name.setName("Registration");
		return name;
	}
}
