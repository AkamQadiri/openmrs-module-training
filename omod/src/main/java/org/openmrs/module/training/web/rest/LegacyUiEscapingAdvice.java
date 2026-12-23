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

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Type;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.servlet.ServletRequest;
import javax.servlet.ServletRequestWrapper;

import org.springframework.core.MethodParameter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.util.StreamUtils;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdviceAdapter;

/**
 * Undoes the HTML escaping that the Legacy UI module's XSS filter applies to the JSON body of every
 * request, so that the training REST resources store text as it was typed. Without it,
 * {@code A &amp; B} would be saved for {@code A & B} and escaped again on every save, and an answer
 * key imported from a course archive, which the filter leaves alone, would not match the same
 * answer typed by a student. The training app shows this text as text, never as HTML. Only a body
 * that the filter escaped is decoded, before it is parsed, so that the escaping of &amp;, &lt; and
 * &gt; is undone exactly. The few control and noncharacters that the filter replaces with a space
 * stay spaces.
 */
@ControllerAdvice(basePackages = "org.openmrs.module.training.web.rest")
public class LegacyUiEscapingAdvice extends RequestBodyAdviceAdapter {
	
	/** The request wrapper with which the Legacy UI module's XSS filter escapes a request body. */
	static final String ESCAPING_REQUEST = "org.openmrs.web.xss.XSSRequestWrapper";
	
	private static final Pattern ENTITY = Pattern.compile("&(amp|lt|gt);");
	
	@Override
	public boolean supports(MethodParameter methodParameter, Type targetType,
	        Class<? extends HttpMessageConverter<?>> converterType) {
		return true;
	}
	
	@Override
	public HttpInputMessage beforeBodyRead(HttpInputMessage inputMessage, MethodParameter parameter, Type targetType,
	        Class<? extends HttpMessageConverter<?>> converterType) throws IOException {
		ServletRequestAttributes attributes = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
		if (attributes == null || !wasEscaped(attributes.getRequest())) {
			return inputMessage;
		}
		// The filter reads the body as UTF-8 and gives it back in the platform's default charset.
		String escaped = StreamUtils.copyToString(inputMessage.getBody(), Charset.defaultCharset());
		byte[] body = unescape(escaped).getBytes(StandardCharsets.UTF_8);
		HttpHeaders headers = new HttpHeaders();
		headers.putAll(inputMessage.getHeaders());
		headers.setContentLength(body.length);
		MediaType contentType = headers.getContentType();
		if (contentType != null) {
			headers.setContentType(new MediaType(contentType, StandardCharsets.UTF_8));
		}
		return new HttpInputMessage() {
			
			@Override
			public InputStream getBody() {
				return new ByteArrayInputStream(body);
			}
			
			@Override
			public HttpHeaders getHeaders() {
				return headers;
			}
		};
	}
	
	static boolean wasEscaped(ServletRequest request) {
		for (ServletRequest current = request; current != null; current = current instanceof ServletRequestWrapper
		        ? ((ServletRequestWrapper) current).getRequest()
		        : null) {
			if (ESCAPING_REQUEST.equals(current.getClass().getName())) {
				return true;
			}
		}
		return false;
	}
	
	static String unescape(String text) {
		Matcher matcher = ENTITY.matcher(text);
		StringBuffer decoded = new StringBuffer();
		while (matcher.find()) {
			String character = "amp".equals(matcher.group(1)) ? "&" : "lt".equals(matcher.group(1)) ? "<" : ">";
			matcher.appendReplacement(decoded, Matcher.quoteReplacement(character));
		}
		return matcher.appendTail(decoded).toString();
	}
}
