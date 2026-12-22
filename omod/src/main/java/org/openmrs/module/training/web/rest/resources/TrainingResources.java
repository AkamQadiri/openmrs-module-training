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

import java.util.function.Supplier;
import java.util.stream.Collectors;

import org.apache.commons.lang3.StringUtils;
import org.openmrs.api.PasswordException;
import org.openmrs.api.ValidationException;
import org.openmrs.api.context.Context;
import org.openmrs.messagesource.MessageSourceService;
import org.openmrs.module.training.api.TrainingRuleException;
import org.openmrs.module.webservices.rest.web.response.ConversionException;
import org.openmrs.module.webservices.rest.web.response.IllegalRequestException;
import org.openmrs.module.webservices.rest.web.response.ObjectNotFoundException;
import org.springframework.validation.Errors;

/**
 * Checks and error translations that all training resources share.
 */
public final class TrainingResources {
	
	private TrainingResources() {
	}
	
	/**
	 * Rejects property paths such as {@code exercise.validation} in custom representations. REST would
	 * read them as nested bean properties of the delegate, which skips the representation and the
	 * checks of the resource that owns the nested object. The nested form {@code exercise:(validation)}
	 * goes through that resource and stays allowed.
	 * 
	 * @throws ConversionException if the name is a path rather than a single property
	 */
	static void requireSingleProperty(String propertyName) {
		if (StringUtils.containsAny(propertyName, '.', '[', '(')) {
			throw new ConversionException(propertyName + " is not a property of this resource");
		}
	}
	
	/**
	 * REST lists a subresource with a null parent when the parent's uuid is not found.
	 * 
	 * @throws ObjectNotFoundException if the parent is null
	 */
	static <P> P requireParent(P parent) {
		if (parent == null) {
			throw new ObjectNotFoundException();
		}
		return parent;
	}
	
	/**
	 * Runs a call and reports a broken training rule, invalid data or a password that the password
	 * policy rejects as a bad request (HTTP 400) whose message gives the reasons with their arguments
	 * filled in. Without this, REST 2.x reports a {@link TrainingRuleException}, a core
	 * {@link ValidationException} or a {@link PasswordException} as a server error, and reports the
	 * REST {@link org.openmrs.module.webservices.validation.ValidationException}, which it throws
	 * itself before a create or update reaches the service, without the arguments of its messages. The
	 * bad request does not keep the exception as its cause, because REST would append the cause's
	 * message, which starts with a dump of the object, to the response.
	 */
	public static <T> T asBadRequest(Supplier<T> call) {
		try {
			return call.get();
		}
		catch (TrainingRuleException e) {
			throw new IllegalRequestException(e.getMessage());
		}
		catch (ValidationException e) {
			throw new IllegalRequestException(describe(e.getErrors(), e.getMessage()));
		}
		catch (org.openmrs.module.webservices.validation.ValidationException e) {
			throw new IllegalRequestException(describe(e.getErrors(), e.getMessage()));
		}
		catch (PasswordException e) {
			// Core gives some of these exceptions a message key in place of the message.
			throw new IllegalRequestException(
			        Context.getMessageSourceService().getMessage(e.getMessage(), null, e.getMessage(), Context.getLocale()));
		}
	}
	
	/**
	 * @return the localized messages of the errors, with their arguments filled in, or the fallback if
	 *         there are none. The messages are sentences that end in punctuation, so a space separates
	 *         them.
	 */
	private static String describe(Errors errors, String fallback) {
		if (errors == null || !errors.hasErrors()) {
			return fallback;
		}
		MessageSourceService messages = Context.getMessageSourceService();
		return errors.getAllErrors().stream().map(error -> messages.getMessage(error.getCode(), error.getArguments(),
		    error.getDefaultMessage(), Context.getLocale())).distinct().collect(Collectors.joining(" "));
	}
}
