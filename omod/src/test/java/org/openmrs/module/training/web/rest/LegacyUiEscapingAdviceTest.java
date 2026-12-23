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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

import javax.servlet.http.HttpServletRequestWrapper;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.openmrs.web.xss.XSSRequestWrapper;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.MediaType;
import org.springframework.mock.http.MockHttpInputMessage;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.util.StreamUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

public class LegacyUiEscapingAdviceTest {
	
	private final LegacyUiEscapingAdvice advice = new LegacyUiEscapingAdvice();
	
	@AfterEach
	public void resetRequest() {
		RequestContextHolder.resetRequestAttributes();
	}
	
	@Test
	public void beforeBodyRead_shouldGiveBackTheBodyThatTheLegacyUiFilterEscaped() throws IOException {
		// The filter's wrapper sits under the ones that later filters add.
		RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(
		        new HttpServletRequestWrapper(new XSSRequestWrapper(new MockHttpServletRequest()))));
		// What the filter makes of {"name":"A & B <i>é</i>","typed":"&lt; \u0026amp;"}, in the default charset.
		MockHttpInputMessage escaped = new MockHttpInputMessage(
		        "{\"name\":\"A &amp; B &lt;i&gt;é&lt;/i&gt;\",\"typed\":\"&amp;lt; \\u0026amp;\"}"
		                .getBytes(Charset.defaultCharset()));
		escaped.getHeaders().setContentType(MediaType.APPLICATION_JSON);
		
		HttpInputMessage read = advice.beforeBodyRead(escaped, null, null, null);
		
		assertEquals("{\"name\":\"A & B <i>é</i>\",\"typed\":\"&lt; \\u0026amp;\"}",
		    StreamUtils.copyToString(read.getBody(), StandardCharsets.UTF_8));
		assertEquals(StandardCharsets.UTF_8, read.getHeaders().getContentType().getCharset());
	}
	
	@Test
	public void beforeBodyRead_shouldLeaveTheBodyOfARequestThatWasNotEscapedAsItIs() throws IOException {
		RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest()));
		MockHttpInputMessage body = new MockHttpInputMessage("{\"name\":\"A &amp; B\"}".getBytes(StandardCharsets.UTF_8));
		
		assertSame(body, advice.beforeBodyRead(body, null, null, null));
	}
}
