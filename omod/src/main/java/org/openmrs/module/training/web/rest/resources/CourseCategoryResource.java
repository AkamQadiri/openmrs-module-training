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
import org.openmrs.module.training.api.TrainingCourseService;
import org.openmrs.module.training.api.util.TrainingJsonUtil;
import org.openmrs.module.training.model.CourseCategory;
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
import io.swagger.models.properties.MapProperty;
import io.swagger.models.properties.StringProperty;

/**
 * {@link CourseCategory} at {@code training/category}, by name. Deleting one takes it off its
 * courses.
 */
@Resource(name = RestConstants.VERSION_1
        + "/training/category", supportedClass = CourseCategory.class, supportedOpenmrsVersions = { "2.6.* - 2.*" })
public class CourseCategoryResource extends DelegatingCrudResource<CourseCategory> {
	
	@Override
	public CourseCategory getByUniqueId(String uniqueId) {
		return getService().getCourseCategoryByUuid(uniqueId);
	}
	
	@Override
	public CourseCategory newDelegate() {
		return new CourseCategory();
	}
	
	@Override
	public CourseCategory save(CourseCategory category) {
		return getService().saveCourseCategory(category);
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
	protected void delete(CourseCategory category, String reason, RequestContext context) {
		getService().deleteCourseCategory(category);
	}
	
	@Override
	public void purge(CourseCategory category, RequestContext context) {
		getService().deleteCourseCategory(category);
	}
	
	@Override
	public DelegatingResourceDescription getRepresentationDescription(Representation rep) {
		DelegatingResourceDescription description = new DelegatingResourceDescription();
		description.addProperty("uuid");
		description.addProperty("display");
		if (rep instanceof DefaultRepresentation || rep instanceof FullRepresentation) {
			description.addProperty("names");
		} else if (!(rep instanceof RefRepresentation)) {
			return null;
		}
		description.addSelfLink();
		return description;
	}
	
	@Override
	public DelegatingResourceDescription getCreatableProperties() {
		DelegatingResourceDescription description = new DelegatingResourceDescription();
		description.addRequiredProperty("names");
		return description;
	}
	
	@Override
	public void setConvertedProperties(CourseCategory category, Map<String, Object> propertyMap,
	        DelegatingResourceDescription description, boolean mustIncludeRequiredProperties) throws ConversionException {
		TrainingResources.requireNoNestedObjects(propertyMap, "names");
		super.setConvertedProperties(category, propertyMap, description, mustIncludeRequiredProperties);
	}
	
	@Override
	public Object getProperty(CourseCategory category, String propertyName) throws ConversionException {
		TrainingResources.requireSingleProperty(propertyName);
		return super.getProperty(category, propertyName);
	}
	
	@PropertyGetter("display")
	public String getDisplay(CourseCategory category) {
		return category.getName();
	}
	
	@PropertyGetter("names")
	public Object getNames(CourseCategory category) {
		return TrainingJsonUtil.fromJson(category.getNames(), Object.class);
	}
	
	@PropertySetter("names")
	public void setNames(CourseCategory category, Object value) {
		category.setNames(LocalizedTexts.toJson(value));
	}
	
	@Override
	protected PageableResult doGetAll(RequestContext context) {
		return new NeedsPaging<>(getService().getCourseCategories(), context);
	}
	
	@Override
	public Model getGETModel(Representation rep) {
		ModelImpl model = (ModelImpl) super.getGETModel(rep);
		model.property("uuid", new StringProperty()).property("display", new StringProperty());
		if (!(rep instanceof RefRepresentation)) {
			model.property("names", new MapProperty(new StringProperty()));
		}
		return model;
	}
	
	@Override
	public Model getCREATEModel(Representation rep) {
		return new ModelImpl().property("names", new MapProperty(new StringProperty())).required("names");
	}
	
	@Override
	public Model getUPDATEModel(Representation rep) {
		return getCREATEModel(rep);
	}
	
	private TrainingCourseService getService() {
		return Context.getService(TrainingCourseService.class);
	}
}
