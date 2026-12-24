/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.training.api.dao.impl;

import java.util.Locale;

import org.apache.commons.lang3.ArrayUtils;
import org.apache.commons.lang3.StringUtils;

/**
 * Builds LIKE patterns that match their text literally. The escape character is {@code !} because a
 * backslash would have to be written differently for MySQL and for H2.
 */
final class LikePattern {
	
	/** Goes after each {@code like}, so that the pattern's escapes take effect. */
	static final String ESCAPE = " escape '!'";
	
	/**
	 * More than a name has. Each word adds subqueries, and Hibernate keeps the plan of each query it
	 * has not seen.
	 */
	private static final int MAX_WORDS = 10;
	
	private LikePattern() {
	}
	
	/**
	 * @param query the text a user searches with, or null for none
	 * @return its words in lower case, without those after the tenth
	 */
	static String[] words(String query) {
		String[] words = StringUtils.split(StringUtils.defaultString(query).toLowerCase(Locale.ROOT));
		return ArrayUtils.subarray(words, 0, MAX_WORDS);
	}
	
	/**
	 * @return a pattern that matches any text that contains the given text
	 */
	static String containing(String text) {
		return "%" + text.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
	}
}
