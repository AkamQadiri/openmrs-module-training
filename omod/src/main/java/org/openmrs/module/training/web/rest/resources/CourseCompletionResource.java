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

import java.util.Collections;

import org.openmrs.User;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.api.TrainingEnrollmentService;
import org.openmrs.module.training.model.CertificateStatus;
import org.openmrs.module.training.model.CourseCompletion;
import org.openmrs.module.webservices.docs.swagger.core.property.EnumProperty;
import org.openmrs.module.webservices.rest.SimpleObject;
import org.openmrs.module.webservices.rest.web.ConversionUtil;
import org.openmrs.module.webservices.rest.web.RequestContext;
import org.openmrs.module.webservices.rest.web.RestConstants;
import org.openmrs.module.webservices.rest.web.annotation.PropertyGetter;
import org.openmrs.module.webservices.rest.web.annotation.Resource;
import org.openmrs.module.webservices.rest.web.representation.DefaultRepresentation;
import org.openmrs.module.webservices.rest.web.representation.FullRepresentation;
import org.openmrs.module.webservices.rest.web.representation.RefRepresentation;
import org.openmrs.module.webservices.rest.web.representation.Representation;
import org.openmrs.module.webservices.rest.web.resource.api.PageableResult;
import org.openmrs.module.webservices.rest.web.resource.impl.DelegatingCrudResource;
import org.openmrs.module.webservices.rest.web.resource.impl.DelegatingResourceDescription;
import org.openmrs.module.webservices.rest.web.resource.impl.EmptySearchResult;
import org.openmrs.module.webservices.rest.web.resource.impl.NeedsPaging;
import org.openmrs.module.webservices.rest.web.response.ConversionException;
import org.openmrs.module.webservices.rest.web.response.IllegalRequestException;
import org.openmrs.module.webservices.rest.web.response.ObjectNotFoundException;
import org.openmrs.module.webservices.rest.web.response.ResourceDoesNotSupportOperationException;
import org.openmrs.module.webservices.rest.web.response.ResponseException;

import io.swagger.models.Model;
import io.swagger.models.ModelImpl;
import io.swagger.models.properties.BooleanProperty;
import io.swagger.models.properties.DateProperty;
import io.swagger.models.properties.IntegerProperty;
import io.swagger.models.properties.RefProperty;
import io.swagger.models.properties.StringProperty;

/**
 * {@link CourseCompletion} at {@code training/completion}: the module adds a record each time a
 * student completes a course, and a course manager can only revoke its certificate, with
 * {@code revoked: true} and a {@code revokeReason}, or restore it with {@code revoked: false}.
 * Search with {@code user} (a uuid) for a user's records, newest first, or with {@code code} for
 * the record with a certificate's verification code. Users read their own records; reading or
 * looking up other users' needs the analytics or the course manager privilege.
 */
@Resource(name = RestConstants.VERSION_1
        + "/training/completion", supportedClass = CourseCompletion.class, supportedOpenmrsVersions = { "2.6.* - 2.*" })
public class CourseCompletionResource extends DelegatingCrudResource<CourseCompletion> {
	
	@Override
	public CourseCompletion getByUniqueId(String uniqueId) {
		return getService().getCourseCompletionByUuid(uniqueId);
	}
	
	@Override
	public CourseCompletion newDelegate() {
		throw new ResourceDoesNotSupportOperationException();
	}
	
	@Override
	public CourseCompletion save(CourseCompletion completion) {
		throw new ResourceDoesNotSupportOperationException();
	}
	
	@Override
	public Object update(String uuid, SimpleObject propertiesToUpdate, RequestContext context) throws ResponseException {
		CourseCompletion completion = getByUniqueId(uuid);
		if (completion == null) {
			throw new ObjectNotFoundException();
		}
		Object revoked = propertiesToUpdate.get("revoked");
		Object reason = propertiesToUpdate.get("revokeReason");
		CourseCompletion updated;
		if (Boolean.TRUE.equals(revoked) && reason instanceof String && propertiesToUpdate.size() == 2) {
			updated = TrainingResources.asBadRequest(() -> getService().revokeCertificate(completion, (String) reason));
		} else if (Boolean.FALSE.equals(revoked) && propertiesToUpdate.size() == 1) {
			updated = getService().restoreCertificate(completion);
		} else {
			throw new IllegalRequestException(
			        Context.getMessageSourceService().getMessage("training.completion.update.invalid"));
		}
		return ConversionUtil.convertToRepresentation(updated, context.getRepresentation());
	}
	
	@Override
	protected void delete(CourseCompletion completion, String reason, RequestContext context) {
		throw new ResourceDoesNotSupportOperationException();
	}
	
	@Override
	public void purge(CourseCompletion completion, RequestContext context) {
		throw new ResourceDoesNotSupportOperationException();
	}
	
	@Override
	public DelegatingResourceDescription getRepresentationDescription(Representation rep) {
		DelegatingResourceDescription description = new DelegatingResourceDescription();
		if (rep instanceof RefRepresentation) {
			description.addProperty("uuid");
			description.addProperty("display");
			description.addSelfLink();
		} else if (rep instanceof DefaultRepresentation) {
			addCompletionProperties(description);
			description.addSelfLink();
			description.addLink("full", ".?v=" + RestConstants.REPRESENTATION_FULL);
		} else if (rep instanceof FullRepresentation) {
			addCompletionProperties(description);
			description.addProperty("auditInfo");
			description.addSelfLink();
		} else {
			return null;
		}
		return description;
	}
	
	private static void addCompletionProperties(DelegatingResourceDescription description) {
		description.addProperty("uuid");
		description.addProperty("display");
		description.addProperty("verificationCode");
		description.addProperty("user", Representation.REF);
		description.addProperty("course", Representation.REF);
		description.addProperty("dateCompleted");
		description.addProperty("score");
		description.addProperty("passMark");
		description.addProperty("passed");
		description.addProperty("status");
		description.addProperty("dateExpires");
		description.addProperty("dateRevoked");
		description.addProperty("revokedBy", Representation.REF);
		description.addProperty("revokeReason");
	}
	
	@Override
	public DelegatingResourceDescription getUpdatableProperties() {
		DelegatingResourceDescription description = new DelegatingResourceDescription();
		description.addProperty("revoked");
		description.addProperty("revokeReason");
		return description;
	}
	
	@Override
	public Object getProperty(CourseCompletion completion, String propertyName) throws ConversionException {
		TrainingResources.requireSingleProperty(propertyName);
		return super.getProperty(completion, propertyName);
	}
	
	@PropertyGetter("dateExpires")
	public String getDateExpires(CourseCompletion completion) {
		return completion.getDateExpires() == null ? null : completion.getDateExpires().toString();
	}
	
	@PropertyGetter("display")
	public String getDisplay(CourseCompletion completion) {
		return completion.getVerificationCode();
	}
	
	@Override
	protected PageableResult doSearch(RequestContext context) {
		String userUuid = context.getParameter("user");
		String code = context.getParameter("code");
		if (code != null && userUuid == null) {
			CourseCompletion completion = getService().getCourseCompletionByVerificationCode(code);
			return completion == null ? new EmptySearchResult()
			        : new NeedsPaging<>(Collections.singletonList(completion), context);
		}
		if (userUuid != null && code == null) {
			User user = Context.getUserService().getUserByUuid(userUuid);
			return user == null ? new EmptySearchResult()
			        : new NeedsPaging<>(getService().getCourseCompletions(user), context);
		}
		return new EmptySearchResult();
	}
	
	@Override
	public Model getGETModel(Representation rep) {
		ModelImpl model = (ModelImpl) super.getGETModel(rep);
		model.property("uuid", new StringProperty()).property("display", new StringProperty());
		if (rep instanceof DefaultRepresentation || rep instanceof FullRepresentation) {
			model.property("verificationCode", new StringProperty())
			        .property("user", new RefProperty("#/definitions/UserGetRef"))
			        .property("course", new RefProperty("#/definitions/TrainingCourseGetRef"))
			        .property("dateCompleted", new DateProperty()).property("score", new IntegerProperty())
			        .property("passMark", new IntegerProperty()).property("passed", new BooleanProperty())
			        .property("status", new EnumProperty(CertificateStatus.class))
			        .property("dateExpires", new DateProperty()).property("dateRevoked", new DateProperty())
			        .property("revokedBy", new RefProperty("#/definitions/UserGetRef"))
			        .property("revokeReason", new StringProperty());
		}
		return model;
	}
	
	@Override
	public Model getUPDATEModel(Representation rep) {
		return new ModelImpl().property("revoked", new BooleanProperty()).property("revokeReason", new StringProperty());
	}
	
	private TrainingEnrollmentService getService() {
		return Context.getService(TrainingEnrollmentService.class);
	}
}
