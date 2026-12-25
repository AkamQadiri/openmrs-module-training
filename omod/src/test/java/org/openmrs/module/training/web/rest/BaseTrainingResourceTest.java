/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.training.web.rest;

import java.nio.charset.StandardCharsets;
import java.util.List;

import javax.servlet.http.HttpServletRequest;

import org.junit.jupiter.api.BeforeEach;
import org.openmrs.api.context.Context;
import org.openmrs.module.webservices.rest.SimpleObject;
import org.openmrs.web.test.jupiter.BaseModuleWebContextSensitiveTest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.mock.web.MockMultipartHttpServletRequest;
import org.springframework.web.servlet.HandlerExecutionChain;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerAdapter;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Sends requests through the REST module's controllers, with the api module's test data loaded.
 */
public abstract class BaseTrainingResourceTest extends BaseModuleWebContextSensitiveTest {
	
	/** The system id of user 502, a student in the service dataset. */
	protected static final String STUDENT = "3-4";
	
	@Autowired
	private RequestMappingHandlerAdapter handlerAdapter;
	
	@Autowired
	private List<RequestMappingHandlerMapping> handlerMappings;
	
	@BeforeEach
	public void loadTrainingData() {
		executeDataSet("org/openmrs/module/training/include/TrainingDaoTestDataset.xml");
		executeDataSet("org/openmrs/module/training/include/TrainingServiceTestDataset.xml");
	}
	
	/** Lets the modules and pass marks of the courses change, which students' enrollments prevent. */
	protected static void makeEveryEnrollmentATryOut() {
		Context.getAdministrationService().executeSQL("update training_course_enrollment set test = true", false);
	}
	
	protected SimpleObject get(String path) throws Exception {
		return handle(new MockHttpServletRequest("GET", "/rest/v1/training/" + path));
	}
	
	protected SimpleObject post(String path, String json) throws Exception {
		MockHttpServletRequest request = new MockHttpServletRequest("POST", "/rest/v1/training/" + path);
		request.setContentType("application/json");
		request.setContent(json.getBytes("UTF-8"));
		return handle(request);
	}
	
	protected SimpleObject delete(String path) throws Exception {
		return handle(new MockHttpServletRequest("DELETE", "/rest/v1/training/" + path));
	}
	
	protected SimpleObject upload(String path, MockMultipartFile file) throws Exception {
		MockMultipartHttpServletRequest request = new MockMultipartHttpServletRequest();
		request.setRequestURI("/rest/v1/training/" + path);
		request.addFile(file);
		return handle(request);
	}
	
	protected MockHttpServletResponse download(String path) throws Exception {
		return respond(new MockHttpServletRequest("GET", "/rest/v1/training/" + path));
	}
	
	protected MockHttpServletResponse download(String path, String range) throws Exception {
		MockHttpServletRequest request = new MockHttpServletRequest("GET", "/rest/v1/training/" + path);
		request.addHeader("Range", range);
		return respond(request);
	}
	
	protected SimpleObject handle(MockHttpServletRequest request) throws Exception {
		String body = respond(request).getContentAsString(StandardCharsets.UTF_8);
		return body.isEmpty() ? null : new ObjectMapper().readValue(body, SimpleObject.class);
	}
	
	protected MockHttpServletResponse respond(MockHttpServletRequest request) throws Exception {
		if (request.getRequestURI().contains("?")) {
			String[] parts = request.getRequestURI().split("\\?", 2);
			request.setRequestURI(parts[0]);
			for (String parameter : parts[1].split("&")) {
				String[] pair = parameter.split("=", 2);
				request.addParameter(pair[0], pair[1]);
			}
		}
		MockHttpServletResponse response = new MockHttpServletResponse();
		handlerAdapter.handle(request, response, getHandler(request).getHandler());
		return response;
	}
	
	private HandlerExecutionChain getHandler(HttpServletRequest request) throws Exception {
		for (RequestMappingHandlerMapping mapping : handlerMappings) {
			HandlerExecutionChain chain = mapping.getHandler(request);
			if (chain != null) {
				return chain;
			}
		}
		throw new IllegalArgumentException("No handler for " + request.getRequestURI());
	}
}
