/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.training.api.util;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import org.apache.commons.lang3.StringUtils;
import org.openmrs.api.APIException;
import org.openmrs.api.context.Context;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.MissingNode;

/**
 * Converts between JSON text, which the module stores in text columns, and Java objects.
 */
public final class TrainingJsonUtil {
	
	private static final ObjectMapper MAPPER = new ObjectMapper();
	
	private TrainingJsonUtil() {
	}
	
	/**
	 * @return the object as compact JSON, or null if the object is null
	 * @throws APIException if the object cannot be serialized
	 */
	public static String toJson(Object object) {
		if (object == null) {
			return null;
		}
		try {
			return MAPPER.writeValueAsString(object);
		}
		catch (JsonProcessingException e) {
			throw new APIException("training.json.serializeFailed", new Object[] { e.getMessage() }, e);
		}
	}
	
	/**
	 * @return the parsed value, or null if the text is blank
	 * @throws APIException if the text is not valid JSON for the class
	 */
	public static <T> T fromJson(String json, Class<T> type) {
		if (StringUtils.isBlank(json)) {
			return null;
		}
		try {
			return MAPPER.readValue(json, type);
		}
		catch (JsonProcessingException e) {
			throw new APIException("training.json.parseFailed", new Object[] { e.getMessage() }, e);
		}
	}
	
	/**
	 * @return the parsed tree, or null if the text is blank
	 * @throws APIException if the text is not valid JSON
	 */
	public static JsonNode parseJsonNode(String json) {
		if (StringUtils.isBlank(json)) {
			return null;
		}
		try {
			return MAPPER.readTree(json);
		}
		catch (JsonProcessingException e) {
			throw new APIException("training.json.parseFailed", new Object[] { e.getMessage() }, e);
		}
	}
	
	/**
	 * @return the parsed tree, or a missing node if the text is blank
	 * @throws APIException if the text is not valid JSON
	 */
	public static JsonNode parseOrMissing(String json) {
		JsonNode node = parseJsonNode(json);
		return node == null ? MissingNode.getInstance() : node;
	}
	
	/**
	 * @throws APIException if the stream cannot be read or does not hold valid JSON
	 */
	public static JsonNode parseJsonNode(InputStream inputStream) {
		try {
			return MAPPER.readTree(inputStream);
		}
		catch (IOException e) {
			throw new APIException("training.json.parseFailed", new Object[] { e.getMessage() }, e);
		}
	}
	
	/**
	 * Returns the keys locale-keyed content is looked up by for the user's locale, as the frontend
	 * shows it: the language tag, such as "fr-CA", its language, then English.
	 */
	public static List<String> localeKeys() {
		return localeKeys(Context.getLocale());
	}
	
	/**
	 * @return the keys locale-keyed content is looked up by for the locale, as {@link #localeKeys()}
	 */
	public static List<String> localeKeys(Locale locale) {
		// The language from the tag, because Java 8's getLanguage() gives legacy codes such as "iw" for Hebrew.
		String languageTag = locale.toLanguageTag();
		return Arrays.asList(languageTag, languageTag.split("-")[0], "en");
	}
	
	/**
	 * @return the text in the user's language, falling back to English, or an empty string if the node
	 *         is missing or not localized text
	 */
	public static String getLocalizedText(JsonNode localizedNode, List<String> userLocales) {
		if (localizedNode == null || !localizedNode.isObject()) {
			return "";
		}
		
		for (String locale : userLocales) {
			String text = localizedNode.path(locale).asText("");
			if (!text.isEmpty()) {
				return text.trim();
			}
		}
		return "";
	}
}
