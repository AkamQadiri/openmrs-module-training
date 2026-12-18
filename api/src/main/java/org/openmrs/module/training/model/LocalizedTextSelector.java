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
	 * @return the unvoided item in the user's locale, else one in the user's language, else one in
	 *         English, else any unvoided item, or null if there is none
	 */
	static <T extends BaseOpenmrsData> T select(Set<T> items, Function<T, Locale> locale) {
		Locale userLocale = Context.getLocale();
		T best = null;
		int bestRank = Integer.MAX_VALUE;
		for (T item : items) {
			if (item.getVoided()) {
				continue;
			}
			int rank = rank(locale.apply(item), userLocale);
			if (rank < bestRank) {
				best = item;
				bestRank = rank;
			}
		}
		return best;
	}
	
	private static int rank(Locale itemLocale, Locale userLocale) {
		if (itemLocale.equals(userLocale)) {
			return 0;
		}
		if (itemLocale.getLanguage().equals(userLocale.getLanguage())) {
			return 1;
		}
		return itemLocale.getLanguage().equals(Locale.ENGLISH.getLanguage()) ? 2 : 3;
	}
}
