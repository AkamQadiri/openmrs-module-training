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

import org.openmrs.User;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.api.TrainingCourseService;
import org.openmrs.module.training.api.TrainingEnrollmentService;
import org.openmrs.module.training.model.Course;
import org.openmrs.module.training.model.CourseEnrollment;
import org.openmrs.module.training.model.CourseModule;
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
import org.openmrs.module.webservices.rest.web.resource.impl.AlreadyPaged;
import org.openmrs.module.webservices.rest.web.resource.impl.EmptySearchResult;
import org.openmrs.module.webservices.rest.web.response.ConversionException;
import org.openmrs.module.webservices.rest.web.response.IllegalRequestException;
import org.openmrs.module.webservices.rest.web.response.ResourceDoesNotSupportOperationException;

import io.swagger.models.Model;
import io.swagger.models.ModelImpl;
import io.swagger.models.properties.BooleanProperty;
import io.swagger.models.properties.DateProperty;
import io.swagger.models.properties.IntegerProperty;
import io.swagger.models.properties.RefProperty;
import io.swagger.models.properties.StringProperty;

/**
 * {@link CourseEnrollment} at {@code training/enrollment}. Creating one enrolls the authenticated
 * user in the given course, or returns the enrollment the user already has. Search with
 * {@code user} and {@code course} uuids; reading other users' enrollments needs the analytics
 * privilege.
 */
@Resource(name = RestConstants.VERSION_1
        + "/training/enrollment", supportedClass = CourseEnrollment.class, supportedOpenmrsVersions = { "2.6.* - 2.*" })
public class CourseEnrollmentResource extends DelegatingCrudResource<CourseEnrollment> {
	
	@Override
	public CourseEnrollment getByUniqueId(String uniqueId) {
		return getService().getCourseEnrollmentByUuid(uniqueId);
	}
	
	@Override
	public CourseEnrollment newDelegate() {
		return new CourseEnrollment();
	}
	
	@Override
	public CourseEnrollment save(CourseEnrollment enrollment) {
		// REST turns an unknown uuid into null.
		if (enrollment.getCourse() == null) {
			throw new IllegalRequestException(
			        Context.getMessageSourceService().getMessage("training.enrollment.course.required"));
		}
		return TrainingResources.asBadRequest(() -> getService().enrollInCourse(enrollment.getCourse()));
	}
	
	@Override
	protected void delete(CourseEnrollment enrollment, String reason, RequestContext context) {
		throw new ResourceDoesNotSupportOperationException();
	}
	
	@Override
	public void purge(CourseEnrollment enrollment, RequestContext context) {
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
			addEnrollmentProperties(description, Representation.REF);
			description.addSelfLink();
			description.addLink("full", ".?v=" + RestConstants.REPRESENTATION_FULL);
		} else if (rep instanceof FullRepresentation) {
			addEnrollmentProperties(description, Representation.DEFAULT);
			// Only here, because it takes queries for each enrollment of a list.
			description.addProperty("nextModule", Representation.DEFAULT);
			description.addProperty("auditInfo");
			description.addSelfLink();
		} else {
			return null;
		}
		return description;
	}
	
	private static void addEnrollmentProperties(DelegatingResourceDescription description, Representation nestedRep) {
		description.addProperty("uuid");
		description.addProperty("display");
		description.addProperty("user", Representation.REF);
		description.addProperty("course", nestedRep);
		description.addProperty("dateEnrolled");
		description.addProperty("dateCompleted");
		description.addProperty("dateLastAccessed");
		description.addProperty("progressPercentage");
		description.addProperty("lastAccessedModule", nestedRep);
		description.addProperty("voided");
	}
	
	@Override
	public DelegatingResourceDescription getCreatableProperties() {
		DelegatingResourceDescription description = new DelegatingResourceDescription();
		description.addRequiredProperty("course");
		return description;
	}
	
	@Override
	public DelegatingResourceDescription getUpdatableProperties() {
		throw new ResourceDoesNotSupportOperationException();
	}
	
	@Override
	public Object getProperty(CourseEnrollment enrollment, String propertyName) throws ConversionException {
		TrainingResources.requireSingleProperty(propertyName);
		return super.getProperty(enrollment, propertyName);
	}
	
	@PropertyGetter("display")
	public String getDisplay(CourseEnrollment enrollment) {
		return enrollment.getCourse().getName();
	}
	
	@PropertyGetter("nextModule")
	public CourseModule getNextModule(CourseEnrollment enrollment) {
		return getService().getNextIncompleteModule(enrollment);
	}
	
	/**
	 * Pages in the database, and counts the enrollments only when the request asks for totalCount.
	 */
	@Override
	protected PageableResult doSearch(RequestContext context) {
		String userUuid = context.getParameter("user");
		String courseUuid = context.getParameter("course");
		String query = context.getParameter("q");
		User user = userUuid != null ? Context.getUserService().getUserByUuid(userUuid) : null;
		Course course = courseUuid != null ? Context.getService(TrainingCourseService.class).getCourseByUuid(courseUuid)
		        : null;
		if ((userUuid != null && user == null) || (courseUuid != null && course == null)) {
			return new EmptySearchResult();
		}
		// One more than the page shows whether there is a next page.
		List<CourseEnrollment> enrollments = getService().getCourseEnrollments(user, course, query, context.getStartIndex(),
		    context.getLimit() + 1);
		boolean hasMoreResults = enrollments.size() > context.getLimit();
		Long totalCount = Boolean.parseBoolean(context.getParameter("totalCount"))
		        ? getService().getCountOfCourseEnrollments(user, course, query)
		        : null;
		return new AlreadyPaged<>(context, hasMoreResults ? enrollments.subList(0, context.getLimit()) : enrollments,
		        hasMoreResults, totalCount);
	}
	
	@Override
	public Model getGETModel(Representation rep) {
		ModelImpl model = (ModelImpl) super.getGETModel(rep);
		model.property("uuid", new StringProperty()).property("display", new StringProperty());
		if (rep instanceof DefaultRepresentation || rep instanceof FullRepresentation) {
			String nestedSuffix = rep instanceof FullRepresentation ? "Get" : "GetRef";
			model.property("user", new RefProperty("#/definitions/UserGetRef"))
			        .property("course", new RefProperty("#/definitions/TrainingCourse" + nestedSuffix))
			        .property("dateEnrolled", new DateProperty()).property("dateCompleted", new DateProperty())
			        .property("dateLastAccessed", new DateProperty()).property("progressPercentage", new IntegerProperty())
			        .property("lastAccessedModule", new RefProperty("#/definitions/TrainingCourseModule" + nestedSuffix))
			        .property("voided", new BooleanProperty());
		}
		if (rep instanceof FullRepresentation) {
			model.property("nextModule", new RefProperty("#/definitions/TrainingCourseModuleGet"));
		}
		return model;
	}
	
	@Override
	public Model getCREATEModel(Representation rep) {
		return new ModelImpl().property("course", new StringProperty().example("uuid")).required("course");
	}
	
	private TrainingEnrollmentService getService() {
		return Context.getService(TrainingEnrollmentService.class);
	}
}
