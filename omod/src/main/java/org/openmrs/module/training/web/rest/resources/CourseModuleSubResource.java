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
import org.openmrs.module.training.model.Course;
import org.openmrs.module.training.model.CourseModule;
import org.openmrs.module.training.model.CourseModuleType;
import org.openmrs.module.webservices.docs.swagger.core.property.EnumProperty;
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
import io.swagger.models.properties.BooleanProperty;
import io.swagger.models.properties.IntegerProperty;
import io.swagger.models.properties.RefProperty;
import io.swagger.models.properties.StringProperty;

/**
 * {@link CourseModule} at {@code training/course/{uuid}/module}: a lesson or exercise in a course.
 */
@SubResource(parent = CourseResource.class, path = "module", supportedClass = CourseModule.class, supportedOpenmrsVersions = {
        "2.6.* - 2.*" })
public class CourseModuleSubResource extends DelegatingSubResource<CourseModule, Course, CourseResource> {
	
	@Override
	public CourseModule getByUniqueId(String uniqueId) {
		return getService().getCourseModuleByUuid(uniqueId);
	}
	
	@Override
	public CourseModule newDelegate() {
		return new CourseModule();
	}
	
	@Override
	public CourseModule save(CourseModule courseModule) {
		return TrainingResources.asBadRequest(() -> getService().saveCourseModule(courseModule));
	}
	
	@Override
	protected void delete(CourseModule courseModule, String reason, RequestContext context) {
		TrainingResources.asBadRequest(() -> getService().voidCourseModule(courseModule, reason));
	}
	
	@Override
	public void purge(CourseModule courseModule, RequestContext context) {
		throw new ResourceDoesNotSupportOperationException();
	}
	
	@Override
	public Course getParent(CourseModule instance) {
		return instance.getCourse();
	}
	
	@Override
	public void setParent(CourseModule instance, Course parent) {
		instance.setCourse(parent);
	}
	
	@Override
	public PageableResult doGetAll(Course parent, RequestContext context) {
		return new NeedsPaging<>(getService().getCourseModulesByCourse(TrainingResources.requireParent(parent)), context);
	}
	
	@Override
	public DelegatingResourceDescription getRepresentationDescription(Representation rep) {
		DelegatingResourceDescription description = new DelegatingResourceDescription();
		if (rep instanceof RefRepresentation) {
			addModuleProperties(description, Representation.REF);
			description.addSelfLink();
		} else if (rep instanceof DefaultRepresentation) {
			addModuleProperties(description, Representation.REF);
			description.addProperty("voided");
			description.addSelfLink();
			description.addLink("full", ".?v=" + RestConstants.REPRESENTATION_FULL);
		} else if (rep instanceof FullRepresentation) {
			addModuleProperties(description, Representation.DEFAULT);
			description.addProperty("course", Representation.REF);
			description.addProperty("voided");
			description.addProperty("auditInfo");
			description.addSelfLink();
		} else {
			return null;
		}
		return description;
	}
	
	private static void addModuleProperties(DelegatingResourceDescription description, Representation contentRep) {
		description.addProperty("uuid");
		description.addProperty("display");
		description.addProperty("moduleType");
		description.addProperty("sortWeight");
		description.addProperty("required");
		description.addProperty("lesson", contentRep);
		description.addProperty("exercise", contentRep);
	}
	
	@Override
	public DelegatingResourceDescription getCreatableProperties() {
		DelegatingResourceDescription description = new DelegatingResourceDescription();
		description.addRequiredProperty("moduleType");
		description.addRequiredProperty("sortWeight");
		description.addProperty("lesson");
		description.addProperty("exercise");
		description.addProperty("required");
		return description;
	}
	
	@Override
	public DelegatingResourceDescription getUpdatableProperties() {
		DelegatingResourceDescription description = new DelegatingResourceDescription();
		description.addProperty("sortWeight");
		description.addProperty("required");
		return description;
	}
	
	@Override
	public void setConvertedProperties(CourseModule delegate, Map<String, Object> propertyMap,
	        DelegatingResourceDescription description, boolean mustIncludeRequiredProperties) throws ConversionException {
		TrainingResources.requireNoNestedObjects(propertyMap);
		super.setConvertedProperties(delegate, propertyMap, description, mustIncludeRequiredProperties);
	}
	
	@Override
	public Object getProperty(CourseModule courseModule, String propertyName) throws ConversionException {
		TrainingResources.requireSingleProperty(propertyName);
		return super.getProperty(courseModule, propertyName);
	}
	
	@PropertyGetter("display")
	public String getDisplay(CourseModule courseModule) {
		return displayOf(courseModule);
	}
	
	/**
	 * @return the name of the module's lesson or exercise
	 */
	static String displayOf(CourseModule courseModule) {
		if (courseModule.getLesson() != null) {
			return courseModule.getLesson().getName();
		}
		return courseModule.getExercise() != null ? courseModule.getExercise().getName() : null;
	}
	
	@Override
	public Model getGETModel(Representation rep) {
		ModelImpl model = (ModelImpl) super.getGETModel(rep);
		String contentSuffix = rep instanceof FullRepresentation ? "Get" : "GetRef";
		model.property("uuid", new StringProperty()).property("display", new StringProperty())
		        .property("moduleType", new EnumProperty(CourseModuleType.class))
		        .property("sortWeight", new IntegerProperty()).property("required", new BooleanProperty())
		        .property("lesson", new RefProperty("#/definitions/TrainingLesson" + contentSuffix))
		        .property("exercise", new RefProperty("#/definitions/TrainingExercise" + contentSuffix));
		if (rep instanceof FullRepresentation) {
			model.property("course", new RefProperty("#/definitions/TrainingCourseGetRef"));
		}
		return model;
	}
	
	@Override
	public Model getCREATEModel(Representation rep) {
		return new ModelImpl().property("moduleType", new EnumProperty(CourseModuleType.class))
		        .property("sortWeight", new IntegerProperty()).property("lesson", new StringProperty().example("uuid"))
		        .property("exercise", new StringProperty().example("uuid")).property("required", new BooleanProperty())
		        .required("moduleType").required("sortWeight");
	}
	
	@Override
	public Model getUPDATEModel(Representation rep) {
		return new ModelImpl().property("sortWeight", new IntegerProperty()).property("required", new BooleanProperty());
	}
	
	private TrainingCourseService getService() {
		return Context.getService(TrainingCourseService.class);
	}
}
