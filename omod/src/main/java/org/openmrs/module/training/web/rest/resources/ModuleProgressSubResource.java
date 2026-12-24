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
import org.openmrs.module.training.api.TrainingEnrollmentService;
import org.openmrs.module.training.model.CourseEnrollment;
import org.openmrs.module.training.model.ModuleProgress;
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

import io.swagger.models.Model;
import io.swagger.models.ModelImpl;
import io.swagger.models.properties.BooleanProperty;
import io.swagger.models.properties.DateProperty;
import io.swagger.models.properties.RefProperty;
import io.swagger.models.properties.StringProperty;

/**
 * {@link ModuleProgress} at {@code training/enrollment/{uuid}/progress}. Posting a course module
 * records that the student opened it; posting it with {@code completed: true} completes it. Either
 * returns the module's progress, which is created on the first post. A course manager can delete a
 * module's progress, which resets the module so that the student does it again.
 */
@SubResource(parent = CourseEnrollmentResource.class, path = "progress", supportedClass = ModuleProgress.class, supportedOpenmrsVersions = {
        "2.6.* - 2.*" })
public class ModuleProgressSubResource extends DelegatingSubResource<ModuleProgress, CourseEnrollment, CourseEnrollmentResource> {
	
	@Override
	public ModuleProgress getByUniqueId(String uniqueId) {
		return getService().getModuleProgressByUuid(uniqueId);
	}
	
	@Override
	public ModuleProgress newDelegate() {
		return new ModuleProgress();
	}
	
	@Override
	public ModuleProgress save(ModuleProgress progress) {
		// REST turns an unknown uuid into null.
		if (progress.getCourseModule() == null) {
			throw new IllegalRequestException(
			        Context.getMessageSourceService().getMessage("training.progress.courseModule.required"));
		}
		if (Boolean.TRUE.equals(progress.getCompleted())) {
			return TrainingResources
			        .asBadRequest(() -> getService().completeModule(progress.getEnrollment(), progress.getCourseModule()));
		}
		return TrainingResources
		        .asBadRequest(() -> getService().startModule(progress.getEnrollment(), progress.getCourseModule()));
	}
	
	@Override
	public void delete(String parentUniqueId, String uuid, String reason, RequestContext context) throws ResponseException {
		ModuleProgress progress = getByUniqueId(uuid);
		if (progress == null || !progress.getEnrollment().getUuid().equals(parentUniqueId)) {
			throw new ObjectNotFoundException();
		}
		delete(progress, reason, context);
	}
	
	@Override
	protected void delete(ModuleProgress progress, String reason, RequestContext context) {
		TrainingResources.asBadRequest(() -> {
			getService().resetModule(progress.getEnrollment(), progress.getCourseModule());
			return null;
		});
	}
	
	@Override
	public void purge(ModuleProgress progress, RequestContext context) {
		throw new ResourceDoesNotSupportOperationException();
	}
	
	@Override
	public CourseEnrollment getParent(ModuleProgress instance) {
		return instance.getEnrollment();
	}
	
	@Override
	public void setParent(ModuleProgress instance, CourseEnrollment parent) {
		instance.setEnrollment(parent);
	}
	
	@Override
	public PageableResult doGetAll(CourseEnrollment parent, RequestContext context) {
		return new NeedsPaging<>(getService().getModuleProgress(TrainingResources.requireParent(parent)), context);
	}
	
	@Override
	public DelegatingResourceDescription getRepresentationDescription(Representation rep) {
		DelegatingResourceDescription description = new DelegatingResourceDescription();
		if (rep instanceof RefRepresentation) {
			description.addProperty("uuid");
			description.addProperty("display");
			description.addProperty("completed");
			description.addSelfLink();
		} else if (rep instanceof DefaultRepresentation) {
			addProgressProperties(description, Representation.REF);
			description.addSelfLink();
			description.addLink("full", ".?v=" + RestConstants.REPRESENTATION_FULL);
		} else if (rep instanceof FullRepresentation) {
			addProgressProperties(description, Representation.DEFAULT);
			description.addProperty("enrollment", Representation.DEFAULT);
			description.addProperty("auditInfo");
			description.addSelfLink();
		} else {
			return null;
		}
		return description;
	}
	
	private static void addProgressProperties(DelegatingResourceDescription description, Representation moduleRep) {
		description.addProperty("uuid");
		description.addProperty("display");
		description.addProperty("courseModule", moduleRep);
		description.addProperty("completed");
		description.addProperty("dateStarted");
		description.addProperty("dateCompleted");
		description.addProperty("countedInScore");
	}
	
	@Override
	public DelegatingResourceDescription getCreatableProperties() {
		DelegatingResourceDescription description = new DelegatingResourceDescription();
		description.addRequiredProperty("courseModule");
		description.addProperty("completed");
		return description;
	}
	
	@Override
	public DelegatingResourceDescription getUpdatableProperties() {
		throw new ResourceDoesNotSupportOperationException();
	}
	
	@Override
	public void setConvertedProperties(ModuleProgress delegate, Map<String, Object> propertyMap,
	        DelegatingResourceDescription description, boolean mustIncludeRequiredProperties) throws ConversionException {
		TrainingResources.requireNoNestedObjects(propertyMap);
		super.setConvertedProperties(delegate, propertyMap, description, mustIncludeRequiredProperties);
	}
	
	@Override
	public Object getProperty(ModuleProgress progress, String propertyName) throws ConversionException {
		TrainingResources.requireSingleProperty(propertyName);
		return super.getProperty(progress, propertyName);
	}
	
	@PropertyGetter("display")
	public String getDisplay(ModuleProgress progress) {
		return CourseModuleSubResource.displayOf(progress.getCourseModule());
	}
	
	@Override
	public Model getGETModel(Representation rep) {
		ModelImpl model = (ModelImpl) super.getGETModel(rep);
		model.property("uuid", new StringProperty()).property("display", new StringProperty()).property("completed",
		    new BooleanProperty());
		if (rep instanceof DefaultRepresentation || rep instanceof FullRepresentation) {
			model.property("courseModule",
			    new RefProperty(rep instanceof FullRepresentation ? "#/definitions/TrainingCourseModuleGet"
			            : "#/definitions/TrainingCourseModuleGetRef"))
			        .property("dateStarted", new DateProperty()).property("dateCompleted", new DateProperty())
			        .property("countedInScore", new BooleanProperty());
		}
		if (rep instanceof FullRepresentation) {
			model.property("enrollment", new RefProperty("#/definitions/TrainingEnrollmentGet"));
		}
		return model;
	}
	
	@Override
	public Model getCREATEModel(Representation rep) {
		return new ModelImpl().property("courseModule", new StringProperty().example("uuid"))
		        .property("completed", new BooleanProperty()).required("courseModule");
	}
	
	private TrainingEnrollmentService getService() {
		return Context.getService(TrainingEnrollmentService.class);
	}
}
