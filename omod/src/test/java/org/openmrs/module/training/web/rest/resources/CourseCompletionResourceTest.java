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

import org.openmrs.module.webservices.rest.SimpleObject;
import org.openmrs.module.webservices.rest.web.response.IllegalRequestException;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openmrs.api.APIAuthenticationException;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.api.dao.TrainingEnrollmentDao;
import org.openmrs.module.training.model.CourseCompletion;
import org.openmrs.module.training.model.CourseEnrollment;
import org.openmrs.module.training.web.rest.BaseTrainingResourceTest;
import org.openmrs.module.webservices.rest.web.response.ResourceDoesNotSupportOperationException;
import org.openmrs.util.OpenmrsConstants;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletRequest;

public class CourseCompletionResourceTest extends BaseTrainingResourceTest {
	
	private static final String ENROLLMENT = "n0000000-0000-0000-0000-000000000005";
	
	@Autowired
	private TrainingEnrollmentDao enrollmentDao;
	
	@BeforeEach
	public void completeTheStudentsCourse() throws Exception {
		executeDataSet("org/openmrs/module/training/include/TrainingCompletedPrerequisitesDataset.xml");
		Context.becomeUser(STUDENT);
		String attemptPath = "enrollment/" + ENROLLMENT + "/attempt";
		String attempt = post(attemptPath, "{\"exercise\":\"e0000000-0000-0000-0000-000000000003\"}").get("uuid");
		post(attemptPath + "/" + attempt, "{\"response\":{\"answer\":true}}");
	}
	
	@Test
	public void search_shouldFindTheStudentsCompletionByCodeInAnyCaseAndByUser() throws Exception {
		String code = get("enrollment/" + ENROLLMENT + "?v=custom:(verificationCode)").get("verificationCode");
		assertEquals(10, code.length());
		
		List<Map<String, Object>> byCode = get("completion?v=default&code=" + code.toLowerCase(Locale.ROOT)).get("results");
		String userUuid = Context.getAuthenticatedUser().getUuid();
		List<Map<String, Object>> byUser = get("completion?v=default&user=" + userUuid).get("results");
		
		assertEquals(1, byCode.size());
		assertEquals(byCode, byUser);
		Map<String, Object> completion = byCode.get(0);
		assertEquals(code, completion.get("verificationCode"));
		assertEquals(userUuid, ((Map<?, ?>) completion.get("user")).get("uuid"));
		assertNotNull(((Map<?, ?>) completion.get("user")).get("display"));
		assertEquals("c0000000-0000-0000-0000-000000000001", ((Map<?, ?>) completion.get("course")).get("uuid"));
		assertEquals("Introduction to OpenMRS", ((Map<?, ?>) completion.get("course")).get("display"));
		assertNotNull(completion.get("dateCompleted"));
		assertEquals(50, completion.get("score"));
		assertEquals(code, get("completion/" + completion.get("uuid")).get("verificationCode"));
	}
	
	@Test
	public void get_shouldRefuseAnotherUsersCompletionToAStudent() throws Exception {
		CourseCompletion other = completeEnrollmentThree();
		
		assertThrows(APIAuthenticationException.class, () -> get("completion/" + other.getUuid()));
		assertThrows(APIAuthenticationException.class, () -> get("completion?user=" + other.getUser().getUuid()));
		assertThrows(APIAuthenticationException.class, () -> get("completion?code=" + other.getVerificationCode()));
		
		authenticate();
		List<Map<String, Object>> results = get("completion?code=" + other.getVerificationCode()).get("results");
		assertEquals(other.getUuid(), results.get(0).get("uuid"));
	}
	
	@Test
	public void certificatePage_shouldShowAnyoneThatTheCertificateWasRevokedButNotWhy() throws Exception {
		String code = get("enrollment/" + ENROLLMENT + "?v=custom:(verificationCode)").get("verificationCode");
		String completion = "completion/"
		        + ((Map<?, ?>) ((List<?>) get("completion?code=" + code).get("results")).get(0)).get("uuid");
		assertThrows(APIAuthenticationException.class,
		    () -> post(completion, "{\"revoked\":true,\"revokeReason\":\"Cheated\"}"));
		authenticate();
		assertThrows(IllegalRequestException.class, () -> post(completion, "{\"revoked\":true}"));
		SimpleObject revoked = post(completion, "{\"revoked\":true,\"revokeReason\":\"Cheated\"}");
		assertEquals("REVOKED", revoked.get("status"));
		assertEquals("Cheated", revoked.get("revokeReason"));
		assertNotNull(revoked.get("revokedBy"));
		
		Context.logout();
		String page = download("certificate?code=" + code).getContentAsString();
		assertTrue(page.contains("This certificate was revoked"));
		assertTrue(page.contains("Introduction to OpenMRS"));
		assertFalse(page.contains("Cheated"));
		
		authenticate();
		assertEquals("VALID", post(completion, "{\"revoked\":false}").get("status"));
	}
	
	@Test
	public void certificatePage_shouldEscapeTheCodeOfACertificateThatDoesNotExist() throws Exception {
		Context.logout();
		String page = download("certificate?code=\"><script>").getContentAsString();
		assertTrue(page.contains("There is no certificate with this code."));
		assertFalse(page.contains("<script>"));
	}
	
	@Test
	public void certificatePage_shouldUseTheFirstLanguageOfTheBrowserThatTheServerHas() throws Exception {
		authenticate();
		Context.getAdministrationService().setGlobalProperty(OpenmrsConstants.GLOBAL_PROPERTY_LOCALE_ALLOWED_LIST,
		    "en_GB, ar, fr");
		Context.logout();
		MockHttpServletRequest request = new MockHttpServletRequest("GET", "/rest/v1/training/certificate");
		request.setPreferredLocales(Arrays.asList(new Locale("nb"), new Locale("ar", "EG"), Locale.FRENCH));
		
		String page = respond(request).getContentAsString();
		
		assertTrue(page.contains("<html lang=\"ar\" dir=\"rtl\">"), page);
	}
	
	@Test
	public void create_shouldNotBeSupported() {
		assertThrows(ResourceDoesNotSupportOperationException.class, () -> post("completion", "{}"));
	}
	
	/** Completes the enrollment of user 501 in course 1 and adds its completion record. */
	private CourseCompletion completeEnrollmentThree() {
		CourseEnrollment other = enrollmentDao.getCourseEnrollmentByUuid("n0000000-0000-0000-0000-000000000003");
		other.setDateCompleted(new Date());
		CourseCompletion completion = new CourseCompletion();
		completion.setEnrollment(other);
		completion.setDateCompleted(other.getDateCompleted());
		completion.setVerificationCode("3333333333");
		return enrollmentDao.saveCourseCompletion(completion);
	}
}
