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

import java.text.DecimalFormatSymbols;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.openmrs.api.APIAuthenticationException;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.api.TrainingExerciseService;
import org.openmrs.module.training.api.util.LocalizedTextUtil;
import org.openmrs.module.training.api.util.TrainingJsonUtil;
import org.openmrs.module.training.api.util.TrainingPrivilegeConstants;
import org.openmrs.module.training.model.Exercise;
import org.openmrs.module.training.model.ExerciseName;
import org.openmrs.module.training.model.ExerciseType;
import org.openmrs.module.webservices.docs.swagger.core.property.EnumProperty;
import org.openmrs.module.webservices.rest.SimpleObject;
import org.openmrs.module.webservices.rest.web.RequestContext;
import org.openmrs.module.webservices.rest.web.RestConstants;
import org.openmrs.module.webservices.rest.web.annotation.PropertyGetter;
import org.openmrs.module.webservices.rest.web.annotation.PropertySetter;
import org.openmrs.module.webservices.rest.web.annotation.Resource;
import org.openmrs.module.webservices.rest.web.representation.DefaultRepresentation;
import org.openmrs.module.webservices.rest.web.representation.FullRepresentation;
import org.openmrs.module.webservices.rest.web.representation.RefRepresentation;
import org.openmrs.module.webservices.rest.web.representation.Representation;
import org.openmrs.module.webservices.rest.web.resource.api.PageableResult;
import org.openmrs.module.webservices.rest.web.resource.impl.DelegatingCrudResource;
import org.openmrs.module.webservices.rest.web.resource.impl.DelegatingResourceDescription;
import org.openmrs.module.webservices.rest.web.resource.impl.NeedsPaging;
import org.openmrs.module.webservices.rest.web.response.ConversionException;
import org.openmrs.module.webservices.rest.web.response.ResponseException;

import io.swagger.models.Model;
import io.swagger.models.ModelImpl;
import io.swagger.models.properties.BooleanProperty;
import io.swagger.models.properties.DateProperty;
import io.swagger.models.properties.IntegerProperty;
import io.swagger.models.properties.MapProperty;
import io.swagger.models.properties.ObjectProperty;
import io.swagger.models.properties.RefProperty;
import io.swagger.models.properties.StringProperty;

/**
 * {@link Exercise} at {@code training/exercise}. The full representation includes the exercise's
 * content as JSON. The answers ({@code validation}) and the feedback can be written but are
 * readable only with the {@value TrainingPrivilegeConstants#MANAGE_COURSES} privilege, so that a
 * student cannot fetch them with a custom representation.
 */
@Resource(name = RestConstants.VERSION_1
        + "/training/exercise", supportedClass = Exercise.class, supportedOpenmrsVersions = { "2.6.* - 2.*" })
public class ExerciseResource extends DelegatingCrudResource<Exercise> {
	
	private static final List<String> MANAGER_ONLY_PROPERTIES = Arrays.asList("validation", "feedback", "answered");
	
	@Override
	public Exercise getByUniqueId(String uniqueId) {
		return getService().getExerciseByUuid(uniqueId);
	}
	
	@Override
	public Exercise newDelegate() {
		return new Exercise();
	}
	
	@Override
	public Exercise save(Exercise exercise) {
		return getService().saveExercise(exercise);
	}
	
	@Override
	public Object create(SimpleObject propertiesToCreate, RequestContext context) throws ResponseException {
		return TrainingResources.asBadRequest(() -> super.create(propertiesToCreate, context));
	}
	
	@Override
	public Object update(String uuid, SimpleObject propertiesToUpdate, RequestContext context) throws ResponseException {
		return TrainingResources.asBadRequest(() -> super.update(uuid, propertiesToUpdate, context));
	}
	
	@Override
	protected void delete(Exercise exercise, String reason, RequestContext context) {
		TrainingResources.asBadRequest(() -> getService().retireExercise(exercise, reason));
	}
	
	@Override
	protected Exercise undelete(Exercise exercise, RequestContext context) {
		return TrainingResources.asBadRequest(() -> getService().unretireExercise(exercise));
	}
	
	@Override
	public void purge(Exercise exercise, RequestContext context) {
		TrainingResources.asBadRequest(() -> {
			getService().purgeExercise(exercise);
			return null;
		});
	}
	
	@Override
	public DelegatingResourceDescription getRepresentationDescription(Representation rep) {
		DelegatingResourceDescription description = new DelegatingResourceDescription();
		if (rep instanceof RefRepresentation) {
			description.addProperty("uuid");
			description.addProperty("display");
			description.addProperty("exerciseType");
			description.addSelfLink();
		} else if (rep instanceof DefaultRepresentation) {
			addExerciseProperties(description);
			description.addSelfLink();
			description.addLink("full", ".?v=" + RestConstants.REPRESENTATION_FULL);
		} else if (rep instanceof FullRepresentation) {
			addExerciseProperties(description);
			description.addProperty("names");
			description.addProperty("content");
			description.addProperty("decimalSeparator");
			description.addProperty("auditInfo");
			description.addSelfLink();
		} else {
			return null;
		}
		return description;
	}
	
	private static void addExerciseProperties(DelegatingResourceDescription description) {
		description.addProperty("uuid");
		description.addProperty("display");
		description.addProperty("name");
		description.addProperty("exerciseType");
		description.addProperty("allowRetry");
		description.addProperty("estimatedMinutes");
		description.addProperty("retired");
		description.addProperty("regradedBy", Representation.REF);
		description.addProperty("dateRegraded");
		description.addProperty("version");
	}
	
	@Override
	public DelegatingResourceDescription getCreatableProperties() {
		DelegatingResourceDescription description = new DelegatingResourceDescription();
		description.addRequiredProperty("names");
		description.addRequiredProperty("exerciseType");
		description.addRequiredProperty("content");
		description.addProperty("validation");
		description.addProperty("feedback");
		description.addProperty("allowRetry");
		description.addProperty("estimatedMinutes");
		return description;
	}
	
	@Override
	public DelegatingResourceDescription getUpdatableProperties() {
		DelegatingResourceDescription description = new DelegatingResourceDescription();
		description.addProperty("names");
		description.addProperty("exerciseType");
		description.addProperty("content");
		description.addProperty("validation");
		description.addProperty("feedback");
		description.addProperty("allowRetry");
		description.addProperty("estimatedMinutes");
		return description;
	}
	
	@Override
	public void setConvertedProperties(Exercise delegate, Map<String, Object> propertyMap,
	        DelegatingResourceDescription description, boolean mustIncludeRequiredProperties) throws ConversionException {
		TrainingResources.requireNoNestedObjects(propertyMap, "names", "content", "validation", "feedback");
		TrainingResources.requireCurrentVersion(propertyMap, delegate.getVersion());
		super.setConvertedProperties(delegate, propertyMap, description, mustIncludeRequiredProperties);
	}
	
	@Override
	public Object getProperty(Exercise exercise, String propertyName) throws ConversionException {
		TrainingResources.requireSingleProperty(propertyName);
		if (MANAGER_ONLY_PROPERTIES.contains(propertyName)
		        && !Context.hasPrivilege(TrainingPrivilegeConstants.MANAGE_COURSES)) {
			throw new APIAuthenticationException(Context.getMessageSourceService().getMessage("error.privilegesRequired",
			    new Object[] { TrainingPrivilegeConstants.MANAGE_COURSES }, Context.getLocale()));
		}
		return super.getProperty(exercise, propertyName);
	}
	
	@PropertyGetter("names")
	public Map<String, String> getNames(Exercise exercise) {
		return LocalizedTextUtil.toMap(exercise.getNames(), ExerciseName::getLocale, ExerciseName::getName);
	}
	
	@PropertySetter("names")
	public void setNames(Exercise exercise, Object value) {
		LocalizedTexts.update(exercise.getNames(), value, () -> {
			ExerciseName item = new ExerciseName();
			item.setExercise(exercise);
			return item;
		}, ExerciseName::getLocale, ExerciseName::setLocale, ExerciseName::setName);
	}
	
	/**
	 * Only in a custom representation, for the exercise editor.
	 */
	@PropertyGetter("answered")
	public Boolean getAnswered(Exercise exercise) {
		return getService().isExerciseAnswered(exercise);
	}
	
	@PropertyGetter("display")
	public String getDisplay(Exercise exercise) {
		return exercise.getName();
	}
	
	@PropertyGetter("content")
	public Object getContent(Exercise exercise) {
		return TrainingJsonUtil.fromJson(exercise.getContent(), Object.class);
	}
	
	/**
	 * @return the character that OpenMRS's concept page takes before the decimals of a number, in the
	 *         user's language. It is the Java version's, which can differ from the browser's.
	 */
	@PropertyGetter("decimalSeparator")
	public static String getDecimalSeparator(Exercise exercise) {
		return String.valueOf(DecimalFormatSymbols.getInstance(Context.getLocale()).getDecimalSeparator());
	}
	
	@PropertySetter("content")
	public void setContent(Exercise exercise, Object content) {
		exercise.setContent(TrainingJsonUtil.toJson(content));
	}
	
	@PropertyGetter("validation")
	public Object getValidation(Exercise exercise) {
		return TrainingJsonUtil.fromJson(exercise.getValidation(), Object.class);
	}
	
	@PropertySetter("validation")
	public void setValidation(Exercise exercise, Object validation) {
		exercise.setValidation(TrainingJsonUtil.toJson(validation));
	}
	
	@PropertyGetter("feedback")
	public Object getFeedback(Exercise exercise) {
		return TrainingJsonUtil.fromJson(exercise.getFeedback(), Object.class);
	}
	
	@PropertySetter("feedback")
	public void setFeedback(Exercise exercise, Object feedback) {
		exercise.setFeedback(TrainingJsonUtil.toJson(feedback));
	}
	
	@Override
	protected PageableResult doGetAll(RequestContext context) {
		return new NeedsPaging<>(getService().searchExercises(null, context.getIncludeAll()), context);
	}
	
	@Override
	protected PageableResult doSearch(RequestContext context) {
		return new NeedsPaging<>(getService().searchExercises(context.getParameter("q"), context.getIncludeAll()), context);
	}
	
	@Override
	public Model getGETModel(Representation rep) {
		ModelImpl model = (ModelImpl) super.getGETModel(rep);
		model.property("uuid", new StringProperty()).property("display", new StringProperty()).property("exerciseType",
		    new EnumProperty(ExerciseType.class));
		if (rep instanceof DefaultRepresentation || rep instanceof FullRepresentation) {
			model.property("name", new StringProperty()).property("allowRetry", new BooleanProperty())
			        .property("estimatedMinutes", new IntegerProperty()).property("retired", new BooleanProperty())
			        .property("version", new IntegerProperty())
			        .property("regradedBy", new RefProperty("#/definitions/UserGetRef"))
			        .property("dateRegraded", new DateProperty());
		}
		if (rep instanceof FullRepresentation) {
			model.property("content", new ObjectProperty()).property("names", new MapProperty(new StringProperty()))
			        .property("decimalSeparator", new StringProperty());
		}
		return model;
	}
	
	@Override
	public Model getCREATEModel(Representation rep) {
		return ((ModelImpl) getUPDATEModel(rep)).required("names").required("exerciseType").required("content");
	}
	
	@Override
	public Model getUPDATEModel(Representation rep) {
		return new ModelImpl().property("names", new MapProperty(new StringProperty()))
		        .property("exerciseType", new EnumProperty(ExerciseType.class)).property("content", new ObjectProperty())
		        .property("validation", new ObjectProperty()).property("feedback", new ObjectProperty())
		        .property("allowRetry", new BooleanProperty()).property("estimatedMinutes", new IntegerProperty())
		        .property("version", new IntegerProperty());
	}
	
	private TrainingExerciseService getService() {
		return Context.getService(TrainingExerciseService.class);
	}
}
