/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.training.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Locale;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.openmrs.api.context.Context;
import org.openmrs.test.jupiter.BaseModuleContextSensitiveTest;

public class CourseTest extends BaseModuleContextSensitiveTest {
	
	@AfterEach
	public void resetLocale() {
		Context.setLocale(Locale.ENGLISH);
	}
	
	@Test
	public void getName_shouldPreferTheUsersLocaleThenEnglishThenAnyUnvoidedName() {
		Course course = new Course();
		addName(course, "Formulaires", Locale.FRENCH, false);
		addName(course, "Forms", Locale.ENGLISH, false);
		addName(course, "Skjemaer", new Locale("nb"), true);
		
		Context.setLocale(Locale.FRENCH);
		assertEquals("Formulaires", course.getName());
		
		Context.setLocale(Locale.GERMAN);
		assertEquals("Forms", course.getName());
		
		course.getNames().removeIf(name -> name.getLocale().equals(Locale.ENGLISH));
		assertEquals("Formulaires", course.getName());
		
		Context.setLocale(new Locale("nb"));
		course.getNames().removeIf(name -> name.getLocale().equals(Locale.FRENCH));
		assertNull(course.getName());
	}
	
	@Test
	public void getName_shouldFallBackToANameInTheLanguageOfTheUsersLocale() {
		Course course = new Course();
		addName(course, "Forms", Locale.ENGLISH, false);
		addName(course, "Formulaires", Locale.FRENCH, false);
		
		Context.setLocale(Locale.FRANCE);
		assertEquals("Formulaires", course.getName());
		
		addName(course, "Formulaires de France", Locale.FRANCE, false);
		assertEquals("Formulaires de France", course.getName());
	}
	
	@Test
	public void getName_shouldPreferTheLanguageWithoutARegionThenAnotherRegionThenEnglish() {
		Course course = new Course();
		addName(course, "Forms", Locale.ENGLISH, false);
		addName(course, "Formulários de Portugal", new Locale("pt", "PT"), false);
		Context.setLocale(new Locale("pt", "BR"));
		assertEquals("Formulários de Portugal", course.getName());
		
		addName(course, "Formulários", new Locale("pt"), false);
		assertEquals("Formulários", course.getName());
	}
	
	@Test
	public void getName_shouldPickTheSameNameEveryTimeAmongNamesThatFitEquallyWell() {
		Context.setLocale(new Locale("vi"));
		for (int i = 0; i < 20; i++) {
			Course course = new Course();
			// A different uuid each time gives the names another place in the course's hash set.
			addName(course, "Formulaires", Locale.FRENCH, false);
			addName(course, "Formularios", new Locale("es"), false);
			addName(course, "Formulare", Locale.GERMAN, false);
			assertEquals("Formulare", course.getName());
		}
	}
	
	@Test
	public void getName_shouldFindAHebrewNameForAHebrewUser() {
		Course course = new Course();
		addName(course, "Forms", Locale.ENGLISH, false);
		addName(course, "טפסים", new Locale("he"), false);
		Context.setLocale(new Locale("he", "IL"));
		assertEquals("טפסים", course.getName());
	}
	
	private static void addName(Course course, String text, Locale locale, boolean voided) {
		CourseName name = new CourseName();
		name.setCourse(course);
		name.setName(text);
		name.setLocale(locale);
		name.setVoided(voided);
		course.getNames().add(name);
	}
}
