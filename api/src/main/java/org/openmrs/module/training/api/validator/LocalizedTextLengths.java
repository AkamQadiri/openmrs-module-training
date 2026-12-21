/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.training.api.validator;

import java.util.Collection;
import java.util.Locale;
import java.util.function.Function;

import org.openmrs.BaseOpenmrsData;
import org.openmrs.api.AdministrationService;
import org.openmrs.api.context.Context;
import org.springframework.validation.Errors;

/**
 * Checks the localized names and descriptions that an object saves along with itself against the
 * lengths of their columns. {@code ValidateUtil.validateFieldLengths} covers only the object's own
 * string fields.
 */
final class LocalizedTextLengths {
	
	private LocalizedTextLengths() {
	}
	
	/**
	 * Rejects the field if the text or the locale of one of the items is longer than its column.
	 *
	 * @param field the owner's field that holds the items, such as {@code names}
	 * @param itemClass the class of the items, whose mapping gives the column lengths
	 * @param textProperty the property of the item that holds the text, such as {@code name}
	 */
	static <T extends BaseOpenmrsData> void validate(Errors errors, String field, Collection<T> items, Class<T> itemClass,
	        String textProperty, Function<T, String> text, Function<T, Locale> locale) {
		if (items == null) {
			return;
		}
		AdministrationService administrationService = Context.getAdministrationService();
		int maxTextLength = administrationService.getMaximumPropertyLength(itemClass, textProperty);
		int maxLocaleLength = administrationService.getMaximumPropertyLength(itemClass, "locale");
		for (T item : items) {
			String itemLocale = String.valueOf(locale.apply(item));
			String itemText = text.apply(item);
			if (itemLocale.length() > maxLocaleLength) {
				errors.rejectValue(field, "training.localizedText.locale.tooLong",
				    new Object[] { itemLocale, maxLocaleLength }, null);
			} else if (itemText != null && itemText.length() > maxTextLength) {
				errors.rejectValue(field, "training.localizedText.tooLong",
				    new Object[] { locale.apply(item).getDisplayName(Context.getLocale()), maxTextLength }, null);
			}
		}
	}
}
