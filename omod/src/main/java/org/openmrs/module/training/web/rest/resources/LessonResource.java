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
import org.openmrs.module.training.api.TrainingLessonService;
import org.openmrs.module.training.api.util.LocalizedTextUtil;
import org.openmrs.module.training.api.util.TrainingJsonUtil;
import org.openmrs.module.training.model.Lesson;
import org.openmrs.module.training.model.LessonDescription;
import org.openmrs.module.training.model.LessonName;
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
import io.swagger.models.properties.ArrayProperty;
import io.swagger.models.properties.BooleanProperty;
import io.swagger.models.properties.IntegerProperty;
import io.swagger.models.properties.MapProperty;
import io.swagger.models.properties.StringProperty;

/**
 * {@link Lesson} at {@code training/lesson}. The full representation includes the lesson's content
 * as JSON.
 */
@Resource(name = RestConstants.VERSION_1 + "/training/lesson", supportedClass = Lesson.class, supportedOpenmrsVersions = {
        "2.6.* - 2.*" })
public class LessonResource extends DelegatingCrudResource<Lesson> {
	
	@Override
	public Lesson getByUniqueId(String uniqueId) {
		return getService().getLessonByUuid(uniqueId);
	}
	
	@Override
	public Lesson newDelegate() {
		return new Lesson();
	}
	
	@Override
	public Lesson save(Lesson lesson) {
		return getService().saveLesson(lesson);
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
	protected void delete(Lesson lesson, String reason, RequestContext context) {
		TrainingResources.asBadRequest(() -> getService().retireLesson(lesson, reason));
	}
	
	@Override
	protected Lesson undelete(Lesson lesson, RequestContext context) {
		return TrainingResources.asBadRequest(() -> getService().unretireLesson(lesson));
	}
	
	@Override
	public void purge(Lesson lesson, RequestContext context) {
		TrainingResources.asBadRequest(() -> {
			getService().purgeLesson(lesson);
			return null;
		});
	}
	
	@Override
	public DelegatingResourceDescription getRepresentationDescription(Representation rep) {
		DelegatingResourceDescription description = new DelegatingResourceDescription();
		if (rep instanceof RefRepresentation) {
			description.addProperty("uuid");
			description.addProperty("display");
			description.addSelfLink();
		} else if (rep instanceof DefaultRepresentation) {
			addLessonProperties(description);
			description.addSelfLink();
			description.addLink("full", ".?v=" + RestConstants.REPRESENTATION_FULL);
		} else if (rep instanceof FullRepresentation) {
			addLessonProperties(description);
			description.addProperty("names");
			description.addProperty("descriptions");
			description.addProperty("content");
			description.addProperty("auditInfo");
			description.addSelfLink();
		} else {
			return null;
		}
		return description;
	}
	
	private static void addLessonProperties(DelegatingResourceDescription description) {
		description.addProperty("uuid");
		description.addProperty("display");
		description.addProperty("name");
		description.addProperty("description");
		description.addProperty("estimatedMinutes");
		description.addProperty("retired");
		description.addProperty("version");
	}
	
	@Override
	public DelegatingResourceDescription getCreatableProperties() {
		DelegatingResourceDescription description = new DelegatingResourceDescription();
		description.addRequiredProperty("names");
		description.addProperty("descriptions");
		description.addRequiredProperty("content");
		description.addProperty("estimatedMinutes");
		return description;
	}
	
	@Override
	public DelegatingResourceDescription getUpdatableProperties() {
		DelegatingResourceDescription description = new DelegatingResourceDescription();
		description.addProperty("names");
		description.addProperty("descriptions");
		description.addProperty("content");
		description.addProperty("estimatedMinutes");
		return description;
	}
	
	@Override
	public void setConvertedProperties(Lesson delegate, Map<String, Object> propertyMap,
	        DelegatingResourceDescription description, boolean mustIncludeRequiredProperties) throws ConversionException {
		TrainingResources.requireNoNestedObjects(propertyMap, "names", "descriptions", "content");
		TrainingResources.requireCurrentVersion(propertyMap, delegate.getVersion());
		super.setConvertedProperties(delegate, propertyMap, description, mustIncludeRequiredProperties);
	}
	
	@Override
	public Object getProperty(Lesson lesson, String propertyName) throws ConversionException {
		TrainingResources.requireSingleProperty(propertyName);
		return super.getProperty(lesson, propertyName);
	}
	
	@PropertyGetter("names")
	public Map<String, String> getNames(Lesson lesson) {
		return LocalizedTextUtil.toMap(lesson.getNames(), LessonName::getLocale, LessonName::getName);
	}
	
	@PropertySetter("names")
	public void setNames(Lesson lesson, Object value) {
		LocalizedTexts.update(lesson.getNames(), value, () -> {
			LessonName item = new LessonName();
			item.setLesson(lesson);
			return item;
		}, LessonName::getLocale, LessonName::setLocale, LessonName::setName);
	}
	
	@PropertyGetter("descriptions")
	public Map<String, String> getDescriptions(Lesson lesson) {
		return LocalizedTextUtil.toMap(lesson.getDescriptions(), LessonDescription::getLocale,
		    LessonDescription::getDescription);
	}
	
	@PropertySetter("descriptions")
	public void setDescriptions(Lesson lesson, Object value) {
		LocalizedTexts.update(lesson.getDescriptions(), value, () -> {
			LessonDescription item = new LessonDescription();
			item.setLesson(lesson);
			return item;
		}, LessonDescription::getLocale, LessonDescription::setLocale, LessonDescription::setDescription);
	}
	
	@PropertyGetter("display")
	public String getDisplay(Lesson lesson) {
		return lesson.getName();
	}
	
	@PropertyGetter("content")
	public Object getContent(Lesson lesson) {
		return TrainingJsonUtil.fromJson(lesson.getContent(), Object.class);
	}
	
	@PropertySetter("content")
	public void setContent(Lesson lesson, Object content) {
		lesson.setContent(TrainingJsonUtil.toJson(content));
	}
	
	@Override
	protected PageableResult doGetAll(RequestContext context) {
		return new NeedsPaging<>(getService().searchLessons(null, context.getIncludeAll()), context);
	}
	
	@Override
	protected PageableResult doSearch(RequestContext context) {
		return new NeedsPaging<>(getService().searchLessons(context.getParameter("q"), context.getIncludeAll()), context);
	}
	
	@Override
	public Model getGETModel(Representation rep) {
		ModelImpl model = (ModelImpl) super.getGETModel(rep);
		model.property("uuid", new StringProperty()).property("display", new StringProperty());
		if (rep instanceof DefaultRepresentation || rep instanceof FullRepresentation) {
			model.property("name", new StringProperty()).property("description", new StringProperty())
			        .property("estimatedMinutes", new IntegerProperty()).property("retired", new BooleanProperty())
			        .property("version", new IntegerProperty());
		}
		if (rep instanceof FullRepresentation) {
			model.property("content", new ArrayProperty()).property("names", new MapProperty(new StringProperty()))
			        .property("descriptions", new MapProperty(new StringProperty()));
		}
		return model;
	}
	
	@Override
	public Model getCREATEModel(Representation rep) {
		return ((ModelImpl) getUPDATEModel(rep)).required("names").required("content");
	}
	
	@Override
	public Model getUPDATEModel(Representation rep) {
		return new ModelImpl().property("names", new MapProperty(new StringProperty()))
		        .property("descriptions", new MapProperty(new StringProperty())).property("content", new ArrayProperty())
		        .property("estimatedMinutes", new IntegerProperty()).property("version", new IntegerProperty());
	}
	
	private TrainingLessonService getService() {
		return Context.getService(TrainingLessonService.class);
	}
}
