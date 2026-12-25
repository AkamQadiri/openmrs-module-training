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

import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Pattern;

import org.apache.commons.lang3.StringUtils;
import org.openmrs.BaseOpenmrsData;
import org.openmrs.module.training.api.util.LocalizedTextUtil;
import org.openmrs.module.training.api.util.TrainingJsonUtil;
import org.openmrs.module.webservices.rest.web.response.ConversionException;

/**
 * Updates the localized names and descriptions of courses, lessons and exercises from the
 * locale-to-text objects the REST API uses, such as {@code {"en": "Forms", "fr": "Formulaires"}}.
 */
final class LocalizedTexts {
	
	private static final String REMOVED_REASON = "Removed through the REST API";
	
	/**
	 * The locales a course archive can hold, so that every course can be exported and imported again: a
	 * language with an optional region, as a language tag such as pt-BR or a Java locale such as pt_BR.
	 */
	private static final Pattern LOCALE = Pattern.compile("^[a-z]{2,3}([-_][A-Z]{2})?$");
	
	private LocalizedTexts() {
	}
	
	/**
	 * @param value the locale-to-text object from the request, or null
	 * @return the texts that are not blank as JSON, or null if there are none
	 */
	static String toJson(Object value) {
		if (value == null) {
			return null;
		}
		if (!(value instanceof Map)) {
			throw new ConversionException("Expected an object of texts by locale, such as {\"en\": \"...\"}");
		}
		Map<String, Object> texts = new TreeMap<>();
		((Map<?, ?>) value).forEach((locale, text) -> {
			Object stripped = text instanceof String ? LocalizedTextUtil.strip((String) text) : text;
			if (stripped != null && !"".equals(stripped)) {
				texts.put(String.valueOf(locale), stripped);
			}
		});
		return texts.isEmpty() ? null : TrainingJsonUtil.toJson(texts);
	}
	
	/**
	 * Makes the unvoided items match the given texts: it changes the text of a locale that has an item,
	 * adds an item for a new locale and voids the items of locales that are missing or blank.
	 *
	 * @param value the locale-to-text object from the request
	 * @param newItem creates an item already linked to its owner
	 */
	static <T extends BaseOpenmrsData> void update(Set<T> items, Object value, Supplier<T> newItem,
	        Function<T, Locale> locale, BiConsumer<T, Locale> setLocale, BiConsumer<T, String> setText) {
		if (!(value instanceof Map)) {
			throw new ConversionException("Expected an object of texts by locale, such as {\"en\": \"...\"}");
		}
		Map<Locale, String> texts = new TreeMap<>((a, b) -> a.toString().compareTo(b.toString()));
		// pt-BR and pt_BR are the same locale.
		Set<Locale> locales = new HashSet<>();
		for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
			String key = String.valueOf(entry.getKey());
			if (!LOCALE.matcher(key).matches()) {
				throw new ConversionException(
				        "Invalid locale " + key + ": use a language with an optional region, such as en or pt-BR");
			}
			if (!(entry.getValue() == null || entry.getValue() instanceof String)) {
				throw new ConversionException("Invalid text for locale " + entry.getKey());
			}
			Locale textLocale = LocalizedTextUtil.toLocale(key);
			if (!locales.add(textLocale)) {
				throw new ConversionException("Locale " + key + " is given twice, such as both pt-BR and pt_BR");
			}
			String text = LocalizedTextUtil.strip((String) entry.getValue());
			if (StringUtils.isNotEmpty(text)) {
				texts.put(textLocale, text);
			}
		}
		
		for (T item : items) {
			if (item.getVoided()) {
				continue;
			}
			String text = texts.remove(locale.apply(item));
			if (text != null) {
				setText.accept(item, text);
			} else {
				item.setVoided(true);
				item.setVoidReason(REMOVED_REASON);
			}
		}
		for (Map.Entry<Locale, String> text : texts.entrySet()) {
			T item = newItem.get();
			setLocale.accept(item, text.getKey());
			setText.accept(item, text.getValue());
			items.add(item);
		}
	}
}
