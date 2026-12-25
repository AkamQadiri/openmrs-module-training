/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.training.model;

import java.util.Locale;
import java.util.Set;
import java.util.function.Function;

import org.openmrs.BaseOpenmrsData;
import org.openmrs.api.context.Context;

/**
 * Picks the localized name or description to show the authenticated user.
 */
final class LocalizedTextSelector {
	
	private LocalizedTextSelector() {
	}
	
	/**
	 * @return the item that {@link #select(Set, Function, Locale)} picks for the user's locale
	 */
	static <T extends BaseOpenmrsData> T select(Set<T> items, Function<T, Locale> locale) {
		return select(items, locale, Context.getLocale());
	}
	
	/**
	 * @return the unvoided item in the user's locale, else one in the user's language without a region,
	 *         else one in another region of the user's language, else one in English, else any unvoided
	 *         item, or null if there is none. Of the items that fit equally well, the one whose
	 *         language tag comes first alphabetically, so that the choice does not change between
	 *         requests.
	 */
	static <T extends BaseOpenmrsData> T select(Set<T> items, Function<T, Locale> locale, Locale userLocale) {
		String userTag = userLocale.toLanguageTag();
		T best = null;
		int bestRank = Integer.MAX_VALUE;
		String bestTag = null;
		for (T item : items) {
			if (item.getVoided()) {
				continue;
			}
			String tag = locale.apply(item).toLanguageTag();
			int rank = rank(tag, userTag);
			if (rank < bestRank || rank == bestRank && tag.compareTo(bestTag) < 0) {
				best = item;
				bestRank = rank;
				bestTag = tag;
			}
		}
		return best;
	}
	
	/**
	 * Compares language tags, because before Java 17 a locale's language is a legacy code such as "iw"
	 * for Hebrew.
	 */
	private static int rank(String itemTag, String userTag) {
		if (itemTag.equals(userTag)) {
			return 0;
		}
		String itemLanguage = language(itemTag);
		if (itemLanguage.equals(language(userTag))) {
			return itemTag.equals(itemLanguage) ? 1 : 2;
		}
		return itemLanguage.equals("en") ? 3 : 4;
	}
	
	private static String language(String tag) {
		return tag.split("-")[0];
	}
}
