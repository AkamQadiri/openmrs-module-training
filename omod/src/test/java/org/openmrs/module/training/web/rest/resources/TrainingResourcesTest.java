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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.web.rest.BaseTrainingResourceTest;
import org.openmrs.module.webservices.rest.SimpleObject;
import org.openmrs.module.webservices.rest.web.response.IllegalRequestException;

public class TrainingResourcesTest extends BaseTrainingResourceTest {
	
	private static final String COURSE = "course/c0000000-0000-0000-0000-000000000001";
	
	private static final String ENROLLMENT = "enrollment/n0000000-0000-0000-0000-000000000005";
	
	/** What has a version: each path to post to, and a new item for it. */
	private static final String[] ITEMS = { "course", "{\"names\": {\"en\": \"Course\"}}", "lesson",
	        "{\"names\": {\"en\": \"Lesson\"}, \"content\": [{\"type\": \"paragraph\", \"content\": {\"en\": \"Text\"}}]}",
	        "exercise", "{\"names\": {\"en\": \"Exercise\"}, \"exerciseType\": \"TRUE_FALSE\","
	                + " \"content\": {\"statement\": {\"en\": \"True\"}}, \"validation\": {\"correctAnswer\": true}}" };
	
	/** A path to post to, and a property that names another object. */
	private static final String[][] REFERENCES = { { "course", "creator" }, { COURSE, "creator" },
	        { COURSE + "/module", "exercise" }, { "lesson", "creator" }, { "exercise", "creator" },
	        { "enrollment", "course" }, { ENROLLMENT + "/attempt", "exercise" }, { ENROLLMENT + "/attempt", "enrollment" },
	        { ENROLLMENT + "/progress", "courseModule" }, { ENROLLMENT + "/feedback", "enrollment" } };
	
	@Test
	public void setConvertedProperties_shouldRefuseAnObjectInPlaceOfAUuid() {
		for (String[] reference : REFERENCES) {
			for (String value : new String[] { "{\"uuid\": \"x\"}", "[{\"uuid\": \"x\"}]" }) {
				String body = "{\"" + reference[1] + "\": " + value + "}";
				IllegalRequestException refused = assertThrows(IllegalRequestException.class, () -> post(reference[0], body),
				    reference[0] + " " + body);
				assertEquals(reference[1] + " must be a uuid or a plain value", refused.getMessage());
			}
		}
	}
	
	@Test
	public void update_shouldRecordWhoChangedOnlyTheNameAndWhen() throws Exception {
		for (int i = 0; i < ITEMS.length; i += 2) {
			String path = ITEMS[i] + "/" + post(ITEMS[i], ITEMS[i + 1]).get("uuid");
			Context.flushSession();
			
			post(path, "{\"names\": {\"en\": \"Changed\"}}");
			Context.flushSession();
			Context.clearSession();
			
			SimpleObject changed = get(path + "?v=custom:(dateChanged,changedBy:(uuid,person:(display)))");
			assertEquals(Context.getAuthenticatedUser().getUuid(), ((Map<?, ?>) changed.get("changedBy")).get("uuid"), path);
			assertNotNull(changed.get("dateChanged"), path);
		}
	}
	
	@Test
	public void update_shouldKeepTheVersionInStepWithTheDatabaseInSavesWithinASecond() throws Exception {
		for (int i = 0; i < ITEMS.length; i += 2) {
			String path = ITEMS[i] + "/" + post(ITEMS[i], ITEMS[i + 1]).get("uuid");
			Context.flushSession();
			for (int save = 0; save < 4; save++) {
				Context.clearSession();
				post(path, "{\"names\": {\"en\": \"Save " + save + "\"}}");
				Context.flushSession();
				Object version = get(path).get("version");
				Context.clearSession();
				
				assertEquals(get(path).get("version"), version, path);
			}
		}
	}
	
	@Test
	public void update_shouldRefuseAVersionThatSomeoneChangedSince() throws Exception {
		for (int i = 0; i < ITEMS.length; i += 2) {
			String path = ITEMS[i] + "/" + post(ITEMS[i], ITEMS[i + 1]).get("uuid");
			// Outside a test, a save commits before the response is made.
			Context.flushSession();
			Object read = get(path).get("version");
			post(path, "{\"names\": {\"en\": \"First\"}, \"version\": " + read + "}");
			Context.flushSession();
			Context.clearSession();
			
			assertThrows(ConflictException.class,
			    () -> post(path, "{\"names\": {\"en\": \"Second\"}, \"version\": " + read + "}"), path);
			assertEquals("First", get(path).get("display"));
			// Without a version, a request saves over whatever is there.
			Object first = get(path).get("version");
			post(path, "{\"names\": {\"en\": \"Second\"}}");
			Context.flushSession();
			assertEquals("Second", get(path).get("display"));
			// Also within the second of the save before it, which the date of the change cannot tell apart.
			assertNotEquals(first, get(path).get("version"), path);
		}
	}
	
	@Test
	public void update_shouldRefuseAChangeSavedAtTheSameTime() throws Exception {
		// The session has read the course when another request changes it.
		get(COURSE);
		Context.getAdministrationService().executeSQL("update training_course set version = version + 1", false);
		
		assertThrows(ConflictException.class, () -> post(COURSE, "{\"names\": {\"en\": \"Late\"}}"));
	}
	
	@Test
	public void create_shouldKeepTheVersionOfTheCourseThatAModuleIsAddedTo() throws Exception {
		makeEveryEnrollmentATryOut();
		Object version = get(COURSE).get("version");
		post(COURSE + "/module", "{\"moduleType\": \"LESSON\", \"lesson\": \"l0000000-0000-0000-0000-000000000002\","
		        + " \"sortWeight\": 9, \"required\": true}");
		Context.flushSession();
		Context.clearSession();
		
		assertEquals(version, get(COURSE).get("version"));
	}
	
	@Test
	public void regrade_shouldKeepTheVersionOfTheExercise() throws Exception {
		String exercise = "exercise/e0000000-0000-0000-0000-000000000001";
		Object version = get(exercise).get("version");
		post(exercise + "/regrade", "{}");
		Context.flushSession();
		
		assertEquals(version, get(exercise).get("version"));
	}
	
	@Test
	public void update_shouldKeepARegradeSavedAtTheSameTime() throws Exception {
		String exercise = "exercise/e0000000-0000-0000-0000-000000000001";
		// The session has read the exercise when another request regrades it.
		get(exercise);
		Context.getAdministrationService().executeSQL(
		    "update training_exercise set regraded_by = 1, date_regraded = '2026-01-01 00:00:00' where exercise_id = 1",
		    false);
		post(exercise, "{\"names\": {\"en\": \"New\"}, \"content\": {\"statement\": {\"en\": \"True\"}},"
		        + " \"validation\": {\"correctAnswer\": true}}");
		Context.flushSession();
		Context.clearSession();
		
		assertNotNull(get(exercise).get("dateRegraded"));
	}
	
	@Test
	public void undelete_shouldRefuseAChangeSavedAtTheSameTime() throws Exception {
		String course = "course/c0000000-0000-0000-0000-000000000003";
		get(course);
		Context.getAdministrationService().executeSQL("update training_course set version = version + 1", false);
		
		assertThrows(ConflictException.class, () -> post(course, "{\"deleted\": \"false\"}"));
	}
	
	@Test
	public void update_shouldTakeBackWhatARequestRead() throws Exception {
		SimpleObject course = get(COURSE);
		course.removeProperty("resourceVersion");
		assertTrue(course.containsKey("links"));
		
		post(COURSE, new ObjectMapper().writeValueAsString(course));
	}
	
	@Test
	public void update_shouldRefuseAVersionThatIsNotAnInteger() {
		assertThrows(IllegalRequestException.class, () -> post(COURSE, "{\"version\": \"0\"}"));
	}
}
