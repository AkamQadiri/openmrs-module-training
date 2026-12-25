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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.apache.commons.lang3.StringUtils;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.api.TrainingExerciseService;
import org.openmrs.module.training.api.util.ExerciseQuestion;
import org.openmrs.module.training.api.util.TrainingJsonUtil;
import org.openmrs.module.training.model.CourseEnrollment;
import org.openmrs.module.training.model.EvaluationResult;
import org.openmrs.module.training.model.ExerciseAttempt;
import org.openmrs.module.training.model.ExerciseAttemptStatus;
import org.openmrs.module.training.model.ExerciseType;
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
import io.swagger.models.properties.ArrayProperty;
import io.swagger.models.properties.BooleanProperty;
import io.swagger.models.properties.DateProperty;
import io.swagger.models.properties.IntegerProperty;
import io.swagger.models.properties.MapProperty;
import io.swagger.models.properties.ObjectProperty;
import io.swagger.models.properties.RefProperty;
import io.swagger.models.properties.StringProperty;

/**
 * {@link ExerciseAttempt} at {@code training/enrollment/{uuid}/attempt}. Creating one starts an
 * attempt at the given exercise. Updating it with a {@code response} submits the answer; updating
 * it with a {@code draft} instead keeps an unfinished one.
 */
@SubResource(parent = CourseEnrollmentResource.class, path = "attempt", supportedClass = ExerciseAttempt.class, supportedOpenmrsVersions = {
        "2.6.* - 2.*" })
public class ExerciseAttemptSubResource extends DelegatingSubResource<ExerciseAttempt, CourseEnrollment, CourseEnrollmentResource> {
	
	/** The custom representation of an attempt's grade with its messages. */
	public static final String GRADE = "correct,feedback,optionFeedback,evaluationErrors,questions";
	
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
		boolean isDraft = propertiesToUpdate.containsKey("draft");
		if (isDraft && propertiesToUpdate.containsKey("response")) {
			throw new IllegalRequestException(
			        Context.getMessageSourceService().getMessage("training.attempt.update.invalid"));
		}
		String response = TrainingJsonUtil.toJson(propertiesToUpdate.get(isDraft ? "draft" : "response"));
		ExerciseAttempt updated = TrainingResources
		        .asBadRequest(() -> isDraft ? getService().saveDraftResponse(attempt, response)
		                : getService().submitExerciseAttempt(attempt, response));
		return ConversionUtil.convertToRepresentation(updated, Representation.DEFAULT);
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
		description.addProperty("optionFeedback");
		description.addProperty("evaluationErrors");
		description.addProperty("questions");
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
		description.addProperty("response");
		description.addProperty("draft");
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
		return attempt.getCorrect() == null ? null
		        : getFeedback(TrainingJsonUtil.parseOrMissing(attempt.getExercise().getFeedback()), attempt.getCorrect());
	}
	
	/**
	 * @return the message of each option that a multiple choice answer chose, by option id, or null
	 *         before the attempt is completed and for another type of exercise
	 */
	@PropertyGetter("optionFeedback")
	public Map<String, String> getOptionFeedback(ExerciseAttempt attempt) {
		if (attempt.getCorrect() == null || attempt.getExercise().getExerciseType() != ExerciseType.MULTIPLE_CHOICE) {
			return null;
		}
		return getOptionFeedback(TrainingJsonUtil.parseOrMissing(attempt.getExercise().getFeedback()),
		    TrainingJsonUtil.parseOrMissing(attempt.getResponse()));
	}
	
	/**
	 * @return what was wrong in the answer, in the user's language, or null before the attempt is
	 *         completed
	 */
	@PropertyGetter("evaluationErrors")
	public List<String> getEvaluationErrors(ExerciseAttempt attempt) {
		return attempt.getEvaluation() == null ? null : toMessages(getEvaluation(attempt));
	}
	
	/**
	 * @return the grade of each question and its messages, as the attempt has them for the whole, or
	 *         null before the attempt is completed and unless the exercise has several questions
	 */
	@PropertyGetter("questions")
	public List<SimpleObject> getQuestions(ExerciseAttempt attempt) {
		if (attempt.getEvaluation() == null || attempt.getExercise().getExerciseType() != ExerciseType.QUESTION_SET) {
			return null;
		}
		Map<String, EvaluationResult> results = getEvaluation(attempt).getQuestions();
		JsonNode answers = TrainingJsonUtil.parseOrMissing(attempt.getResponse()).path("answers");
		List<SimpleObject> questions = new ArrayList<>();
		for (ExerciseQuestion question : ExerciseQuestion.of(attempt.getExercise())) {
			EvaluationResult result = results.get(question.getId());
			SimpleObject object = new SimpleObject().add("id", question.getId()).add("correct", result.isCorrect())
			        .add("feedback", getFeedback(question.getFeedback(), result.isCorrect()))
			        .add("evaluationErrors", toMessages(result));
			if (question.getType() == ExerciseType.MULTIPLE_CHOICE) {
				object.add("optionFeedback", getOptionFeedback(question.getFeedback(), answers.path(question.getId())));
			}
			questions.add(object);
		}
		return questions;
	}
	
	private static EvaluationResult getEvaluation(ExerciseAttempt attempt) {
		return TrainingJsonUtil.fromJson(attempt.getEvaluation(), EvaluationResult.class);
	}
	
	private static String getFeedback(JsonNode feedback, boolean correct) {
		return StringUtils.trimToNull(TrainingJsonUtil.getLocalizedText(feedback.path(correct ? "correct" : "incorrect"),
		    TrainingJsonUtil.localeKeys()));
	}
	
	private static Map<String, String> getOptionFeedback(JsonNode feedback, JsonNode response) {
		Map<String, String> messages = new LinkedHashMap<>();
		for (JsonNode option : response.path("selectedOptions")) {
			String message = TrainingJsonUtil.getLocalizedText(feedback.path("options").path(option.asText()),
			    TrainingJsonUtil.localeKeys());
			if (!message.isEmpty()) {
				messages.put(option.asText(), message);
			}
		}
		return messages;
	}
	
	private static List<String> toMessages(EvaluationResult result) {
		return result.getErrors().stream().map(EvaluationResult.EvaluationError::toMessage).collect(Collectors.toList());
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
			        .property("feedback", new StringProperty())
			        .property("optionFeedback", new MapProperty(new StringProperty()))
			        .property("evaluationErrors", new ArrayProperty(new StringProperty()))
			        .property("questions", new ArrayProperty(new ObjectProperty()))
			        .property("canRetry", new BooleanProperty()).property("correctAnswer", new ObjectProperty());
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
		return new ModelImpl().property("response", new ObjectProperty()).property("draft", new ObjectProperty());
	}
	
	private TrainingExerciseService getService() {
		return Context.getService(TrainingExerciseService.class);
	}
}
