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

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Locale;

import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.Test;
import org.openmrs.api.ValidationException;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.model.Lesson;
import org.openmrs.module.training.model.LessonDescription;
import org.openmrs.module.training.model.LessonName;
import org.openmrs.test.jupiter.BaseModuleContextSensitiveTest;

public class TrainingLessonServiceTest extends BaseModuleContextSensitiveTest {
	
	@Test
	public void saveLesson_shouldSaveADescriptionAsLongAsItsColumnButRejectALongerName() {
		Lesson lesson = new Lesson();
		lesson.setContent("[{\"type\":\"heading\",\"content\":{\"en\":\"Forms\"},\"properties\":{\"level\":1}}]");
		LessonName name = new LessonName();
		name.setLesson(lesson);
		name.setLocale(Locale.ENGLISH);
		name.setName("Forms");
		lesson.getNames().add(name);
		LessonDescription description = new LessonDescription();
		description.setLesson(lesson);
		description.setLocale(Locale.ENGLISH);
		description.setDescription(StringUtils.repeat("x", 1024));
		lesson.getDescriptions().add(description);
		
		TrainingLessonService service = Context.getService(TrainingLessonService.class);
		assertNotNull(service.saveLesson(lesson).getId());
		Context.flushSession();
		
		name.setName(StringUtils.repeat("x", 256));
		assertThrows(ValidationException.class, () -> service.saveLesson(lesson));
	}
	
	@Test
	public void saveLesson_shouldSaveContentLongerThanTheDefaultColumnLength() {
		Lesson lesson = new Lesson();
		lesson.setContent("[{\"type\":\"paragraph\",\"content\":{\"en\":\"" + StringUtils.repeat("x", 5000) + "\"}}]");
		LessonName name = new LessonName();
		name.setLesson(lesson);
		name.setLocale(Locale.ENGLISH);
		name.setName("Forms");
		lesson.getNames().add(name);
		
		assertNotNull(Context.getService(TrainingLessonService.class).saveLesson(lesson).getId());
	}
}
