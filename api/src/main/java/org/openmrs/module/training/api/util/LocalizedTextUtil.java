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

import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;

import org.openmrs.BaseOpenmrsData;

/**
 * Converts the localized names and descriptions of courses, lessons and exercises to locale-to-text
 * maps, such as {@code {"en": "Forms", "fr": "Formulaires"}}, which the REST API and course
 * archives use.
 */
public final class LocalizedTextUtil {
	
	private LocalizedTextUtil() {
	}
	
	/**
	 * @return the text of each unvoided item by its locale, sorted by locale
	 */
	public static <T extends BaseOpenmrsData> Map<String, String> toMap(Set<T> items, Function<T, Locale> locale,
	        Function<T, String> text) {
		Map<String, String> map = new TreeMap<>();
		for (T item : items) {
			if (!item.getVoided()) {
				map.put(locale.apply(item).toString(), text.apply(item));
			}
		}
		return map;
	}
}
