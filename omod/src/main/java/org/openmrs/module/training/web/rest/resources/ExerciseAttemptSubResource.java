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

import java.util.Map;

import org.openmrs.api.context.Context;
import org.openmrs.module.training.api.TrainingExerciseService;
import org.openmrs.module.training.api.util.TrainingJsonUtil;
import org.openmrs.module.training.model.CourseEnrollment;
import org.openmrs.module.training.model.ExerciseAttempt;
import org.openmrs.module.training.model.ExerciseAttemptStatus;
import org.openmrs.module.training.model.ExerciseSubmissionResult;
import org.openmrs.module.webservices.docs.swagger.core.property.EnumProperty;
import org.openmrs.module.webservices.rest.SimpleObject;
import org.openmrs.module.webservices.rest.web.ConversionUtil;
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
import org.openmrs.module.webservices.rest.web.response.IllegalRequestException;
import org.openmrs.module.webservices.rest.web.response.ObjectNotFoundException;
import org.openmrs.module.webservices.rest.web.response.ResourceDoesNotSupportOperationException;
import org.openmrs.module.webservices.rest.web.response.ResponseException;

import com.fasterxml.jackson.databind.JsonNode;

import io.swagger.models.Model;
import io.swagger.models.ModelImpl;
import io.swagger.models.properties.BooleanProperty;
import io.swagger.models.properties.DateProperty;
import io.swagger.models.properties.IntegerProperty;
import io.swagger.models.properties.ObjectProperty;
import io.swagger.models.properties.RefProperty;
import io.swagger.models.properties.StringProperty;

/**
 * {@link ExerciseAttempt} at {@code training/enrollment/{uuid}/attempt}. Creating one starts an
 * attempt at the given exercise; updating it with a {@code response} submits the answer, and the
 * reply then also lists any {@code evaluationErrors}.
 */
@SubResource(parent = CourseEnrollmentResource.class, path = "attempt", supportedClass = ExerciseAttempt.class, supportedOpenmrsVersions = {
        "2.6.* - 2.*" })
public class ExerciseAttemptSubResource extends DelegatingSubResource<ExerciseAttempt, CourseEnrollment, CourseEnrollmentResource> {
	
	@Override
	public ExerciseAttempt getByUniqueId(String uniqueId) {
		return getService().getExerciseAttemptByUuid(uniqueId);
	}
	
	@Override
	public ExerciseAttempt newDelegate() {
		return new ExerciseAttempt();
	}
	
	@Override
	public ExerciseAttempt save(ExerciseAttempt attempt) {
		// REST turns an unknown uuid into null.
		if (attempt.getExercise() == null) {
			throw new IllegalRequestException(
			        Context.getMessageSourceService().getMessage("training.attempt.exercise.required"));
		}
		return TrainingResources
		        .asBadRequest(() -> getService().startExerciseAttempt(attempt.getEnrollment(), attempt.getExercise()));
	}
	
	@Override
	public Object update(String parentUniqueId, String uuid, SimpleObject propertiesToUpdate, RequestContext context)
	        throws ResponseException {
		ExerciseAttempt attempt = getByUniqueId(uuid);
		if (attempt == null || !attempt.getEnrollment().getUuid().equals(parentUniqueId)) {
			throw new ObjectNotFoundException();
		}
		Object response = propertiesToUpdate.get("response");
		String responseJson = TrainingJsonUtil.toJson(response);
		
		ExerciseSubmissionResult result = TrainingResources
		        .asBadRequest(() -> getService().submitExerciseAttempt(attempt, responseJson));
		SimpleObject representation = (SimpleObject) ConversionUtil.convertToRepresentation(result.getAttempt(),
		    Representation.DEFAULT);
		representation.add("evaluationErrors", result.getEvaluationResult().getErrors());
		return representation;
	}
	
	@Override
	protected void delete(ExerciseAttempt attempt, String reason, RequestContext context) {
		throw new ResourceDoesNotSupportOperationException();
	}
	
	@Override
	public void purge(ExerciseAttempt attempt, RequestContext context) {
		throw new ResourceDoesNotSupportOperationException();
	}
	
	@Override
	public CourseEnrollment getParent(ExerciseAttempt instance) {
		return instance.getEnrollment();
	}
	
	@Override
	public void setParent(ExerciseAttempt instance, CourseEnrollment parent) {
		instance.setEnrollment(parent);
	}
	
	@Override
	public PageableResult doGetAll(CourseEnrollment parent, RequestContext context) {
		return new NeedsPaging<>(getService().getExerciseAttempts(TrainingResources.requireParent(parent)), context);
	}
	
	@Override
	public DelegatingResourceDescription getRepresentationDescription(Representation rep) {
		DelegatingResourceDescription description = new DelegatingResourceDescription();
		if (rep instanceof RefRepresentation) {
			description.addProperty("uuid");
			description.addProperty("display");
			description.addProperty("status");
			description.addSelfLink();
		} else if (rep instanceof DefaultRepresentation) {
			addAttemptProperties(description, Representation.REF);
			description.addSelfLink();
			description.addLink("full", ".?v=" + RestConstants.REPRESENTATION_FULL);
		} else if (rep instanceof FullRepresentation) {
			addAttemptProperties(description, Representation.DEFAULT);
			description.addProperty("response");
			description.addProperty("enrollment", Representation.DEFAULT);
			description.addProperty("auditInfo");
			description.addSelfLink();
		} else {
			return null;
		}
		return description;
	}
	
	private static void addAttemptProperties(DelegatingResourceDescription description, Representation exerciseRep) {
		description.addProperty("uuid");
		description.addProperty("display");
		description.addProperty("exercise", exerciseRep);
		description.addProperty("attemptNumber");
		description.addProperty("status");
		description.addProperty("dateStarted");
		description.addProperty("dateCompleted");
		description.addProperty("correct");
		description.addProperty("feedback");
		description.addProperty("canRetry");
		description.addProperty("correctAnswer");
	}
	
	@Override
	public DelegatingResourceDescription getCreatableProperties() {
		DelegatingResourceDescription description = new DelegatingResourceDescription();
		description.addRequiredProperty("exercise");
		return description;
	}
	
	@Override
	public DelegatingResourceDescription getUpdatableProperties() {
		DelegatingResourceDescription description = new DelegatingResourceDescription();
		description.addRequiredProperty("response");
		return description;
	}
	
	@Override
	public void setConvertedProperties(ExerciseAttempt delegate, Map<String, Object> propertyMap,
	        DelegatingResourceDescription description, boolean mustIncludeRequiredProperties) throws ConversionException {
		TrainingResources.requireNoNestedObjects(propertyMap);
		super.setConvertedProperties(delegate, propertyMap, description, mustIncludeRequiredProperties);
	}
	
	@Override
	public Object getProperty(ExerciseAttempt attempt, String propertyName) throws ConversionException {
		TrainingResources.requireSingleProperty(propertyName);
		return super.getProperty(attempt, propertyName);
	}
	
	@PropertyGetter("display")
	public String getDisplay(ExerciseAttempt attempt) {
		return attempt.getExercise().getName();
	}
	
	@PropertyGetter("response")
	public Object getResponse(ExerciseAttempt attempt) {
		return TrainingJsonUtil.fromJson(attempt.getResponse(), Object.class);
	}
	
	/**
	 * @return the exercise's message for a correct or incorrect answer in the user's language, falling
	 *         back to English, or null before the attempt is completed
	 */
	@PropertyGetter("feedback")
	public String getFeedback(ExerciseAttempt attempt) {
		JsonNode feedback = TrainingJsonUtil.parseJsonNode(attempt.getExercise().getFeedback());
		if (feedback == null || attempt.getStatus() != ExerciseAttemptStatus.COMPLETED) {
			return null;
		}
		JsonNode messages = feedback.path(Boolean.TRUE.equals(attempt.getCorrect()) ? "correct" : "incorrect");
		for (String key : TrainingJsonUtil.localeKeys()) {
			if (messages.hasNonNull(key)) {
				return messages.get(key).asText();
			}
		}
		return null;
	}
	
	/**
	 * @return whether the student can try again after this attempt
	 */
	@PropertyGetter("canRetry")
	public boolean getCanRetry(ExerciseAttempt attempt) {
		return attempt.getStatus() == ExerciseAttemptStatus.COMPLETED && attempt.getExercise().getAllowRetry()
		        && !Boolean.TRUE.equals(attempt.getCorrect());
	}
	
	/**
	 * @return the correct answer in the shape of a response, or null while the student can still try
	 *         again
	 */
	@PropertyGetter("correctAnswer")
	public Object getCorrectAnswer(ExerciseAttempt attempt) {
		return TrainingJsonUtil.fromJson(getService().getCorrectAnswer(attempt), Object.class);
	}
	
	@Override
	public Model getGETModel(Representation rep) {
		ModelImpl model = (ModelImpl) super.getGETModel(rep);
		model.property("uuid", new StringProperty()).property("display", new StringProperty()).property("status",
		    new EnumProperty(ExerciseAttemptStatus.class));
		if (rep instanceof DefaultRepresentation || rep instanceof FullRepresentation) {
			model.property("exercise",
			    new RefProperty(rep instanceof FullRepresentation ? "#/definitions/TrainingExerciseGet"
			            : "#/definitions/TrainingExerciseGetRef"))
			        .property("attemptNumber", new IntegerProperty()).property("dateStarted", new DateProperty())
			        .property("dateCompleted", new DateProperty()).property("correct", new BooleanProperty())
			        .property("feedback", new StringProperty()).property("canRetry", new BooleanProperty())
			        .property("correctAnswer", new ObjectProperty());
		}
		if (rep instanceof FullRepresentation) {
			model.property("response", new ObjectProperty()).property("enrollment",
			    new RefProperty("#/definitions/TrainingEnrollmentGet"));
		}
		return model;
	}
	
	@Override
	public Model getCREATEModel(Representation rep) {
		return new ModelImpl().property("exercise", new StringProperty().example("uuid")).required("exercise");
	}
	
	@Override
	public Model getUPDATEModel(Representation rep) {
		return new ModelImpl().property("response", new ObjectProperty()).required("response");
	}
	
	private TrainingExerciseService getService() {
		return Context.getService(TrainingExerciseService.class);
	}
}
