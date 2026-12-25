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

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import javax.persistence.OptimisticLockException;

import org.apache.commons.lang3.StringUtils;
import org.hibernate.StaleStateException;
import org.openmrs.api.APIAuthenticationException;
import org.openmrs.api.PasswordException;
import org.openmrs.api.ValidationException;
import org.openmrs.api.context.Context;
import org.openmrs.messagesource.MessageSourceService;
import org.openmrs.module.training.api.AssignedEnrollmentCriteria;
import org.openmrs.module.training.api.TrainingCourseService;
import org.openmrs.module.training.api.TrainingRuleException;
import org.openmrs.module.training.api.util.TrainingPrivilegeConstants;
import org.openmrs.module.webservices.rest.web.response.ConversionException;
import org.openmrs.module.webservices.rest.web.response.IllegalRequestException;
import org.openmrs.module.webservices.rest.web.response.ObjectNotFoundException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.validation.Errors;

/**
 * Checks and error translations that all training resources share.
 */
public final class TrainingResources {
	
	private static final Pattern DATE = Pattern.compile("\\d{4}-\\d{2}-\\d{2}");
	
	/** What the server adds to every representation, which REST ignores in an update. */
	private static final List<String> IGNORED_PROPERTIES = Arrays.asList("links", "auditInfo");
	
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
	 * Requires a request to name other objects by uuid, so that they change only through their own
	 * resources.
	 * 
	 * @param properties the properties of the request, including any that are not allowed
	 * @param jsonProperties the names of the properties that hold JSON and not another object
	 * @throws IllegalRequestException if another property holds an object or a list
	 */
	static void requireNoNestedObjects(Map<String, Object> properties, String... jsonProperties) {
		properties.forEach((name, value) -> {
			if ((value instanceof Map || value instanceof Collection) && !Arrays.asList(jsonProperties).contains(name)
			        && !IGNORED_PROPERTIES.contains(name)) {
				throw new IllegalRequestException(name + " must be a uuid or a plain value");
			}
		});
	}
	
	/**
	 * Requires an update that gives the {@code version} it was made from to give the current one. REST
	 * then takes the property as unchanged.
	 * 
	 * @param currentVersion the version of the item, or null for a new one
	 * @throws IllegalRequestException if the version is not an integer
	 * @throws ConflictException if someone saved the item since
	 */
	static void requireCurrentVersion(Map<String, Object> properties, Integer currentVersion) {
		Object version = properties.get("version");
		if (version == null || currentVersion == null) {
			return;
		}
		if (!(version instanceof Integer)) {
			throw new IllegalRequestException("version must be an integer");
		}
		if (!currentVersion.equals(version)) {
			throw new ConflictException();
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
	 * Reads a day such as 2026-12-31. Due dates and the days a report covers are days, not moments, so
	 * that they do not move with the time zone of whoever sends them.
	 * 
	 * @return the day, or null if the value is null
	 * @throws IllegalRequestException if the value is not such a day
	 */
	public static LocalDate parseDate(Object value) {
		if (value == null) {
			return null;
		}
		// A four-digit year, as LocalDate.parse also takes years such as +999999999 that overflow later.
		if (!(value instanceof String) || !DATE.matcher((String) value).matches()) {
			throw invalidDate(value);
		}
		try {
			return LocalDate.parse((String) value);
		}
		catch (DateTimeParseException e) {
			throw invalidDate(value);
		}
	}
	
	private static IllegalRequestException invalidDate(Object value) {
		return new IllegalRequestException(Context.getMessageSourceService().getMessage("training.enrollment.date.invalid",
		    new Object[] { value }, Context.getLocale()));
	}
	
	/**
	 * Reads the filters that the report of assigned training and its counts by status share:
	 * {@code course}, {@code role}, {@code location}, {@code q} and {@code completedLate=true}, and
	 * {@code completedFrom} and {@code completedTo} as days such as 2026-12-31.
	 * 
	 * @return the criteria, or null if the course, role or location named is not found, which nothing
	 *         matches
	 * @throws APIAuthenticationException if the user may not view training analytics, checked first so
	 *             that a user without the privilege cannot tell which courses exist
	 */
	public static AssignedEnrollmentCriteria assignedCriteria(UnaryOperator<String> parameter) {
		if (!Context.hasPrivilege(TrainingPrivilegeConstants.VIEW_ANALYTICS)) {
			throw new APIAuthenticationException(Context.getMessageSourceService().getMessage("error.privilegesRequired",
			    new Object[] { TrainingPrivilegeConstants.VIEW_ANALYTICS }, Context.getLocale()));
		}
		AssignedEnrollmentCriteria criteria = new AssignedEnrollmentCriteria();
		String courseUuid = parameter.apply("course");
		if (courseUuid != null) {
			criteria.setCourse(Context.getService(TrainingCourseService.class).getCourseByUuid(courseUuid));
			if (criteria.getCourse() == null) {
				return null;
			}
		}
		String roleUuid = parameter.apply("role");
		if (roleUuid != null) {
			criteria.setRole(Context.getUserService().getRoleByUuid(roleUuid));
			if (criteria.getRole() == null) {
				return null;
			}
		}
		String locationUuid = parameter.apply("location");
		if (locationUuid != null) {
			criteria.setLocation(Context.getLocationService().getLocationByUuid(locationUuid));
			if (criteria.getLocation() == null) {
				return null;
			}
		}
		criteria.setCompletedLate(Boolean.parseBoolean(parameter.apply("completedLate")));
		criteria.setQuery(parameter.apply("q"));
		criteria.setCompletedFrom(parseDate(parameter.apply("completedFrom")));
		criteria.setCompletedTo(parseDate(parameter.apply("completedTo")));
		return criteria;
	}
	
	/**
	 * Runs a call and reports a broken training rule, invalid data or a password that the password
	 * policy rejects as a bad request (HTTP 400) whose message gives the reasons with their arguments
	 * filled in. Without this, REST 2.x reports a {@link TrainingRuleException}, a core
	 * {@link ValidationException} or a {@link PasswordException} as a server error, and reports the
	 * REST {@link org.openmrs.module.webservices.validation.ValidationException}, which it throws
	 * itself before a create or update reaches the service, without the arguments of its messages. The
	 * bad request does not keep the exception as its cause, because REST would append the cause's
	 * message, which starts with a dump of the object, to the response. An item that another request
	 * saved while this one ran is reported as a conflict (HTTP 409).
	 */
	public static <T> T asBadRequest(Supplier<T> call) {
		try {
			return call.get();
		}
		catch (TrainingRuleException e) {
			throw new IllegalRequestException(e.getMessage());
		}
		catch (OptimisticLockException | OptimisticLockingFailureException | StaleStateException e) {
			throw new ConflictException();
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
