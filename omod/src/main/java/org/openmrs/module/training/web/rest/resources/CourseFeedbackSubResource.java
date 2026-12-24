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
import java.util.Map;

import org.openmrs.api.context.Context;
import org.openmrs.module.training.api.TrainingCourseService;
import org.openmrs.module.training.model.CourseEnrollment;
import org.openmrs.module.training.model.CourseFeedback;
import org.openmrs.module.webservices.rest.web.RequestContext;
import org.openmrs.module.webservices.rest.web.RestConstants;
import org.openmrs.module.webservices.rest.web.annotation.PropertyGetter;
import org.openmrs.module.webservices.rest.web.annotation.SubResource;
import org.openmrs.module.webservices.rest.web.representation.DefaultRepresentation;
import org.openmrs.module.webservices.rest.web.representation.FullRepresentation;
import org.openmrs.module.webservices.rest.web.representation.RefRepresentation;
import org.openmrs.module.webservices.rest.web.representation.Representation;
import org.openmrs.module.webservices.rest.web.resource.api.PageableResult;
import org.openmrs.module.webservices.rest.web.resource.impl.DelegatingResourceDescription;
import org.openmrs.module.webservices.rest.web.resource.impl.DelegatingSubResource;
import org.openmrs.module.webservices.rest.web.resource.impl.NeedsPaging;
import org.openmrs.module.webservices.rest.web.response.ConversionException;
import org.openmrs.module.webservices.rest.web.response.ResourceDoesNotSupportOperationException;

import io.swagger.models.Model;
import io.swagger.models.ModelImpl;
import io.swagger.models.properties.IntegerProperty;
import io.swagger.models.properties.RefProperty;
import io.swagger.models.properties.StringProperty;

/**
 * {@link CourseFeedback} at {@code training/enrollment/{uuid}/feedback}: the student's ratings of a
 * completed course. An enrollment has at most one.
 */
@SubResource(parent = CourseEnrollmentResource.class, path = "feedback", supportedClass = CourseFeedback.class, supportedOpenmrsVersions = {
        "2.6.* - 2.*" })
public class CourseFeedbackSubResource extends DelegatingSubResource<CourseFeedback, CourseEnrollment, CourseEnrollmentResource> {
	
	private static final String[] RATINGS = { "clarityRating", "difficultyRating", "usefulnessRating", "overallRating" };
	
	@Override
	public CourseFeedback getByUniqueId(String uniqueId) {
		return getService().getCourseFeedbackByUuid(uniqueId);
	}
	
	@Override
	public CourseFeedback newDelegate() {
		return new CourseFeedback();
	}
	
	@Override
	public CourseFeedback save(CourseFeedback feedback) {
		return TrainingResources.asBadRequest(() -> getService().saveCourseFeedback(feedback));
	}
	
	@Override
	protected void delete(CourseFeedback feedback, String reason, RequestContext context) {
		throw new ResourceDoesNotSupportOperationException();
	}
	
	@Override
	public void purge(CourseFeedback feedback, RequestContext context) {
		throw new ResourceDoesNotSupportOperationException();
	}
	
	@Override
	public CourseEnrollment getParent(CourseFeedback instance) {
		return instance.getEnrollment();
	}
	
	@Override
	public void setParent(CourseFeedback instance, CourseEnrollment parent) {
		instance.setEnrollment(parent);
	}
	
	@Override
	public PageableResult doGetAll(CourseEnrollment parent, RequestContext context) {
		CourseFeedback feedback = getService().getCourseFeedbackByEnrollment(TrainingResources.requireParent(parent));
		return new NeedsPaging<>(feedback != null ? Collections.singletonList(feedback) : Collections.emptyList(), context);
	}
	
	@Override
	public DelegatingResourceDescription getRepresentationDescription(Representation rep) {
		DelegatingResourceDescription description = new DelegatingResourceDescription();
		if (rep instanceof RefRepresentation) {
			description.addProperty("uuid");
			description.addProperty("display");
			description.addSelfLink();
		} else if (rep instanceof DefaultRepresentation) {
			addFeedbackProperties(description);
			description.addSelfLink();
			description.addLink("full", ".?v=" + RestConstants.REPRESENTATION_FULL);
		} else if (rep instanceof FullRepresentation) {
			addFeedbackProperties(description);
			description.addProperty("enrollment", Representation.DEFAULT);
			description.addProperty("auditInfo");
			description.addSelfLink();
		} else {
			return null;
		}
		return description;
	}
	
	private static void addFeedbackProperties(DelegatingResourceDescription description) {
		description.addProperty("uuid");
		description.addProperty("display");
		for (String rating : RATINGS) {
			description.addProperty(rating);
		}
		description.addProperty("comment");
	}
	
	@Override
	public DelegatingResourceDescription getCreatableProperties() {
		DelegatingResourceDescription description = new DelegatingResourceDescription();
		for (String rating : RATINGS) {
			description.addRequiredProperty(rating);
		}
		description.addProperty("comment");
		return description;
	}
	
	@Override
	public DelegatingResourceDescription getUpdatableProperties() {
		throw new ResourceDoesNotSupportOperationException();
	}
	
	@Override
	public void setConvertedProperties(CourseFeedback delegate, Map<String, Object> propertyMap,
	        DelegatingResourceDescription description, boolean mustIncludeRequiredProperties) throws ConversionException {
		TrainingResources.requireNoNestedObjects(propertyMap);
		super.setConvertedProperties(delegate, propertyMap, description, mustIncludeRequiredProperties);
	}
	
	@Override
	public Object getProperty(CourseFeedback feedback, String propertyName) throws ConversionException {
		TrainingResources.requireSingleProperty(propertyName);
		return super.getProperty(feedback, propertyName);
	}
	
	@PropertyGetter("display")
	public String getDisplay(CourseFeedback feedback) {
		return feedback.getEnrollment().getCourse().getName();
	}
	
	@Override
	public Model getGETModel(Representation rep) {
		ModelImpl model = (ModelImpl) super.getGETModel(rep);
		model.property("uuid", new StringProperty()).property("display", new StringProperty());
		if (rep instanceof DefaultRepresentation || rep instanceof FullRepresentation) {
			addRatings(model).property("comment", new StringProperty());
		}
		if (rep instanceof FullRepresentation) {
			model.property("enrollment", new RefProperty("#/definitions/TrainingEnrollmentGet"));
		}
		return model;
	}
	
	@Override
	public Model getCREATEModel(Representation rep) {
		ModelImpl model = addRatings(new ModelImpl()).property("comment", new StringProperty());
		for (String rating : RATINGS) {
			model.required(rating);
		}
		return model;
	}
	
	private static ModelImpl addRatings(ModelImpl model) {
		for (String rating : RATINGS) {
			model.property(rating, new IntegerProperty());
		}
		return model;
	}
	
	private TrainingCourseService getService() {
		return Context.getService(TrainingCourseService.class);
	}
}
