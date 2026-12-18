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

import java.util.List;
import java.util.Map;

import org.openmrs.api.context.Context;
import org.openmrs.module.training.api.TrainingCourseService;
import org.openmrs.module.training.api.util.LocalizedTextUtil;
import org.openmrs.module.training.model.Course;
import org.openmrs.module.training.model.CourseDescription;
import org.openmrs.module.training.model.CourseModule;
import org.openmrs.module.training.model.CourseName;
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
import io.swagger.models.properties.RefProperty;
import io.swagger.models.properties.StringProperty;

/**
 * {@link Course} at {@code training/course}. The full representation includes the course's modules.
 * Search with {@code q} for text in a name or description and {@code published=true} for published
 * courses only.
 */
@Resource(name = RestConstants.VERSION_1 + "/training/course", supportedClass = Course.class, supportedOpenmrsVersions = {
        "2.6.* - 2.*" })
public class CourseResource extends DelegatingCrudResource<Course> {
	
	@Override
	public Course getByUniqueId(String uniqueId) {
		return getService().getCourseByUuid(uniqueId);
	}
	
	@Override
	public Course newDelegate() {
		return new Course();
	}
	
	@Override
	public Course save(Course course) {
		return getService().saveCourse(course);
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
	protected void delete(Course course, String reason, RequestContext context) {
		TrainingResources.asBadRequest(() -> getService().retireCourse(course, reason));
	}
	
	@Override
	protected Course undelete(Course course, RequestContext context) {
		return getService().unretireCourse(course);
	}
	
	@Override
	public void purge(Course course, RequestContext context) {
		TrainingResources.asBadRequest(() -> {
			getService().purgeCourse(course);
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
			addCourseProperties(description);
			description.addSelfLink();
			description.addLink("full", ".?v=" + RestConstants.REPRESENTATION_FULL);
		} else if (rep instanceof FullRepresentation) {
			addCourseProperties(description);
			description.addProperty("names");
			description.addProperty("descriptions");
			description.addProperty("modules", Representation.DEFAULT);
			description.addProperty("auditInfo");
			description.addSelfLink();
		} else {
			return null;
		}
		return description;
	}
	
	private static void addCourseProperties(DelegatingResourceDescription description) {
		description.addProperty("uuid");
		description.addProperty("display");
		description.addProperty("name");
		description.addProperty("description");
		description.addProperty("estimatedMinutes");
		description.addProperty("version");
		description.addProperty("published");
		description.addProperty("retired");
	}
	
	@Override
	public DelegatingResourceDescription getCreatableProperties() {
		DelegatingResourceDescription description = new DelegatingResourceDescription();
		description.addRequiredProperty("names");
		description.addProperty("descriptions");
		description.addProperty("estimatedMinutes");
		description.addProperty("published");
		return description;
	}
	
	@Override
	public DelegatingResourceDescription getUpdatableProperties() {
		DelegatingResourceDescription description = getCreatableProperties();
		description.addProperty("names");
		return description;
	}
	
	@Override
	public Object getProperty(Course course, String propertyName) throws ConversionException {
		TrainingResources.requireSingleProperty(propertyName);
		return super.getProperty(course, propertyName);
	}
	
	@PropertyGetter("names")
	public Map<String, String> getNames(Course course) {
		return LocalizedTextUtil.toMap(course.getNames(), CourseName::getLocale, CourseName::getName);
	}
	
	@PropertySetter("names")
	public void setNames(Course course, Object value) {
		LocalizedTexts.update(course.getNames(), value, () -> {
			CourseName item = new CourseName();
			item.setCourse(course);
			return item;
		}, CourseName::getLocale, CourseName::setLocale, CourseName::setName);
	}
	
	@PropertyGetter("descriptions")
	public Map<String, String> getDescriptions(Course course) {
		return LocalizedTextUtil.toMap(course.getDescriptions(), CourseDescription::getLocale,
		    CourseDescription::getDescription);
	}
	
	@PropertySetter("descriptions")
	public void setDescriptions(Course course, Object value) {
		LocalizedTexts.update(course.getDescriptions(), value, () -> {
			CourseDescription item = new CourseDescription();
			item.setCourse(course);
			return item;
		}, CourseDescription::getLocale, CourseDescription::setLocale, CourseDescription::setDescription);
	}
	
	@PropertyGetter("display")
	public String getDisplay(Course course) {
		return course.getName();
	}
	
	@PropertyGetter("modules")
	public List<CourseModule> getModules(Course course) {
		return getService().getCourseModulesByCourse(course);
	}
	
	@Override
	protected PageableResult doGetAll(RequestContext context) {
		return new NeedsPaging<>(getService().getAllCourses(context.getIncludeAll()), context);
	}
	
	@Override
	protected PageableResult doSearch(RequestContext context) {
		boolean publishedOnly = Boolean.parseBoolean(context.getParameter("published"));
		return new NeedsPaging<>(
		        getService().searchCourses(context.getParameter("q"), context.getIncludeAll(), publishedOnly), context);
	}
	
	@Override
	public Model getGETModel(Representation rep) {
		ModelImpl model = (ModelImpl) super.getGETModel(rep);
		model.property("uuid", new StringProperty()).property("display", new StringProperty());
		if (rep instanceof DefaultRepresentation || rep instanceof FullRepresentation) {
			model.property("name", new StringProperty()).property("description", new StringProperty())
			        .property("estimatedMinutes", new IntegerProperty()).property("version", new IntegerProperty())
			        .property("published", new BooleanProperty()).property("retired", new BooleanProperty());
		}
		if (rep instanceof FullRepresentation) {
			model.property("modules", new ArrayProperty(new RefProperty("#/definitions/TrainingCourseModuleGet")))
			        .property("names", new MapProperty(new StringProperty()))
			        .property("descriptions", new MapProperty(new StringProperty()));
		}
		return model;
	}
	
	@Override
	public Model getCREATEModel(Representation rep) {
		return ((ModelImpl) getUPDATEModel(rep)).required("names");
	}
	
	@Override
	public Model getUPDATEModel(Representation rep) {
		return new ModelImpl().property("names", new MapProperty(new StringProperty()))
		        .property("descriptions", new MapProperty(new StringProperty()))
		        .property("estimatedMinutes", new IntegerProperty()).property("published", new BooleanProperty());
	}
	
	private TrainingCourseService getService() {
		return Context.getService(TrainingCourseService.class);
	}
}
