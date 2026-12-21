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

import java.text.Normalizer;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.regex.Pattern;

import org.openmrs.BaseOpenmrsData;
import org.openmrs.util.LocaleUtility;

/**
 * Converts the localized names and descriptions of courses, lessons and exercises to locale-to-text
 * maps, such as {@code {"en": "Forms", "pt-BR": "Formulários"}}, which the REST API and course
 * archives use, and back. The maps are keyed by language tag, as the content of lessons and
 * exercises is.
 */
public final class LocalizedTextUtil {
	
	private static final Pattern SURROUNDING_SPACE = Pattern.compile("^[\\s\\p{Z}\\uFEFF]+|[\\s\\p{Z}\\uFEFF]+$");
	
	private LocalizedTextUtil() {
	}
	
	/**
	 * @return the text of each unvoided item by the language tag of its locale, such as {@code pt-BR},
	 *         sorted by tag
	 */
	public static <T extends BaseOpenmrsData> Map<String, String> toMap(Set<T> items, Function<T, Locale> locale,
	        Function<T, String> text) {
		Map<String, String> map = new TreeMap<>();
		for (T item : items) {
			if (!item.getVoided()) {
				// The tag, because before Java 17 toString() gives legacy codes such as "iw" for Hebrew.
				map.put(locale.apply(item).toLanguageTag(), text.apply(item));
			}
		}
		return map;
	}
	
	/**
	 * @param key a language with an optional region, as a language tag such as {@code pt-BR} or as a
	 *            Java locale such as {@code pt_BR}
	 * @return the locale of the key
	 */
	public static Locale toLocale(String key) {
		return LocaleUtility.fromSpecification(key.replace('-', '_'));
	}
	
	/**
	 * @return the text without the white space at its start and end, including no-break and ideographic
	 *         spaces, which {@link String#trim()} keeps, and a byte order mark left from pasting, or
	 *         null if the text is null
	 */
	public static String strip(String text) {
		return text == null ? null : SURROUNDING_SPACE.matcher(text).replaceAll("");
	}
	
	/**
	 * @return the text as fill-in-blank answers are compared: composed (NFC), stripped and in
	 *         lowercase, so that an answer matches its option however it was typed or stored
	 */
	public static String toAnswerKey(String text) {
		return strip(Normalizer.normalize(text, Normalizer.Form.NFC)).toLowerCase(Locale.ROOT);
	}
}
