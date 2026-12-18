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
import org.openmrs.module.webservices.rest.web.response.ConversionException;
import org.openmrs.util.LocaleUtility;

/**
 * Converts the localized names and descriptions of courses, lessons and exercises to and from the
 * locale-to-text objects the REST API uses, such as {@code {"en": "Forms", "fr": "Formulaires"}}.
 */
final class LocalizedTexts {
	
	private static final String REMOVED_REASON = "Removed through the REST API";
	
	/**
	 * The locales a course archive can hold, so that every course can be exported and imported again.
	 */
	private static final Pattern LOCALE = Pattern.compile("^[a-z]{2,3}(_[A-Z]{2})?$");
	
	private LocalizedTexts() {
	}
	
	/**
	 * @return the text of each unvoided item by its locale
	 */
	static <T extends BaseOpenmrsData> Map<String, String> toMap(Set<T> items, Function<T, Locale> locale,
	        Function<T, String> text) {
		Map<String, String> map = new TreeMap<>();
		for (T item : items) {
			if (!item.getVoided()) {
				map.put(locale.apply(item).toString(), text.apply(item));
			}
		}
		return map;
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
		for (Map.Entry<?, ?> entry : ((Map<?, ?>) value).entrySet()) {
			String key = String.valueOf(entry.getKey());
			if (!LOCALE.matcher(key).matches()) {
				throw new ConversionException(
				        "Invalid locale " + key + ": use a language with an optional region, such as en or pt_BR");
			}
			Locale textLocale = LocaleUtility.fromSpecification(key);
			if (textLocale == null || !(entry.getValue() == null || entry.getValue() instanceof String)) {
				throw new ConversionException("Invalid text for locale " + entry.getKey());
			}
			if (StringUtils.isNotBlank((String) entry.getValue())) {
				texts.put(textLocale, ((String) entry.getValue()).trim());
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
