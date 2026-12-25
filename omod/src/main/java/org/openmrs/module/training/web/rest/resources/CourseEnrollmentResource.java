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

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import org.openmrs.User;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.api.AssignedEnrollmentCriteria;
import org.openmrs.module.training.api.TrainingCourseService;
import org.openmrs.module.training.api.TrainingEnrollmentService;
import org.openmrs.module.training.model.Course;
import org.openmrs.module.training.model.CourseCompletion;
import org.openmrs.module.training.model.CourseEnrollment;
import org.openmrs.module.training.model.EnrollmentStatus;
import org.openmrs.module.webservices.rest.SimpleObject;
import org.openmrs.module.webservices.rest.web.ConversionUtil;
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
import org.openmrs.module.webservices.rest.web.response.ObjectNotFoundException;
import org.openmrs.module.webservices.rest.web.response.ResourceDoesNotSupportOperationException;
import org.openmrs.module.webservices.rest.web.response.ResponseException;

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
 * privilege. An update takes one property: {@code retake: true} starts the course over to renew the
 * certificate, and gives back the enrollment to take it in, which is another one if the course has
 * a later revision. A course manager can also give {@code assigned: false}, which takes the
 * assignment off, {@code dateDue}, a date or null, which moves or removes the due date, or
 * {@code reset: true}, which lets the student start the course over. Courses are assigned at
 * {@code training/assignment}.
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
	public Object update(String uuid, SimpleObject propertiesToUpdate, RequestContext context) throws ResponseException {
		CourseEnrollment enrollment = getByUniqueId(uuid);
		if (enrollment == null) {
			throw new ObjectNotFoundException();
		}
		CourseEnrollment updated;
		if (propertiesToUpdate.size() != 1) {
			throw invalidUpdate();
		}
		if (Boolean.FALSE.equals(propertiesToUpdate.get("assigned"))) {
			updated = getService().unassignCourse(enrollment);
		} else if (propertiesToUpdate.containsKey("dateDue")) {
			LocalDate dateDue = TrainingResources.parseDate(propertiesToUpdate.get("dateDue"));
			updated = TrainingResources.asBadRequest(() -> getService().changeDueDate(enrollment, dateDue));
		} else if (Boolean.TRUE.equals(propertiesToUpdate.get("reset"))) {
			updated = getService().resetEnrollment(enrollment);
		} else if (Boolean.TRUE.equals(propertiesToUpdate.get("retake"))) {
			updated = TrainingResources.asBadRequest(() -> getService().retakeCourse(enrollment));
		} else {
			throw invalidUpdate();
		}
		return ConversionUtil.convertToRepresentation(updated, context.getRepresentation());
	}
	
	private static IllegalRequestException invalidUpdate() {
		return new IllegalRequestException(
		        Context.getMessageSourceService().getMessage("training.enrollment.update.invalid"));
	}
	
	/**
	 * A student has one enrollment in a course, so it is reset instead, through an update.
	 */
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
		description.addProperty("assigned");
		description.addProperty("dateDue");
		description.addProperty("overdue");
		description.addProperty("completedLate");
		description.addProperty("dateAssigned");
		description.addProperty("assignedBy", Representation.REF);
		description.addProperty("test");
		description.addProperty("score");
		description.addProperty("passMark");
		description.addProperty("passed");
		description.addProperty("dateExpires");
		description.addProperty("revoked");
		description.addProperty("canRetake");
		description.addProperty("verificationCode");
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
		DelegatingResourceDescription description = new DelegatingResourceDescription();
		description.addProperty("assigned");
		description.addProperty("dateDue");
		description.addProperty("reset");
		description.addProperty("retake");
		return description;
	}
	
	@Override
	public void setConvertedProperties(CourseEnrollment delegate, Map<String, Object> propertyMap,
	        DelegatingResourceDescription description, boolean mustIncludeRequiredProperties) throws ConversionException {
		TrainingResources.requireNoNestedObjects(propertyMap);
		super.setConvertedProperties(delegate, propertyMap, description, mustIncludeRequiredProperties);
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
	
	@PropertyGetter("dateDue")
	public String getDateDue(CourseEnrollment enrollment) {
		return enrollment.getDateDue() == null ? null : enrollment.getDateDue().toString();
	}
	
	@PropertyGetter("dateExpires")
	public String getDateExpires(CourseEnrollment enrollment) {
		return enrollment.getDateExpires() == null ? null : enrollment.getDateExpires().toString();
	}
	
	@PropertyGetter("canRetake")
	public boolean getCanRetake(CourseEnrollment enrollment) {
		return getService().canRetake(enrollment);
	}
	
	@PropertyGetter("assigned")
	public boolean getAssigned(CourseEnrollment enrollment) {
		return enrollment.getAssignedBy() != null;
	}
	
	/**
	 * The code of the certificate of the current completion, which the completion record at
	 * {@code training/completion} holds; null while the course is not completed.
	 */
	@PropertyGetter("verificationCode")
	public String getVerificationCode(CourseEnrollment enrollment) {
		// Lists ask for every enrollment's code, so skip the lookup where there can be none.
		if (enrollment.getDateCompleted() == null) {
			return null;
		}
		CourseCompletion completion = getService().getCurrentCourseCompletion(enrollment);
		return completion != null ? completion.getVerificationCode() : null;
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
		if (Boolean.parseBoolean(context.getParameter("assigned"))) {
			AssignedEnrollmentCriteria criteria = TrainingResources.assignedCriteria(context::getParameter);
			if (criteria == null) {
				return new EmptySearchResult();
			}
			EnrollmentStatus status = parseStatus(context.getParameter("status"));
			return page(context,
			    getService().getAssignedEnrollments(criteria, status, context.getStartIndex(), context.getLimit() + 1),
			    () -> getService().getCountOfAssignedEnrollments(criteria, status));
		}
		return page(context,
		    getService().getCourseEnrollments(user, course, query, context.getStartIndex(), context.getLimit() + 1),
		    () -> getService().getCountOfCourseEnrollments(user, course, query));
	}
	
	private static EnrollmentStatus parseStatus(String status) {
		if (status == null) {
			return null;
		}
		try {
			return EnrollmentStatus.valueOf(status);
		}
		catch (IllegalArgumentException e) {
			throw new IllegalRequestException(Context.getMessageSourceService()
			        .getMessage("training.enrollment.status.invalid", new Object[] { status }, Context.getLocale()));
		}
	}
	
	/**
	 * @param enrollments one more than the page holds, if there are, which shows that there is a next
	 *            page
	 * @param count counts all matches, when the request asks for totalCount
	 */
	private static PageableResult page(RequestContext context, List<CourseEnrollment> enrollments, Supplier<Long> count) {
		boolean hasMoreResults = enrollments.size() > context.getLimit();
		Long totalCount = Boolean.parseBoolean(context.getParameter("totalCount")) ? count.get() : null;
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
			        .property("assigned", new BooleanProperty()).property("dateDue", new DateProperty())
			        .property("overdue", new BooleanProperty()).property("dateAssigned", new DateProperty())
			        .property("test", new BooleanProperty()).property("score", new IntegerProperty())
			        .property("passMark", new IntegerProperty()).property("passed", new BooleanProperty())
			        .property("completedLate", new BooleanProperty())
			        .property("assignedBy", new RefProperty("#/definitions/UserGetRef"))
			        .property("dateExpires", new DateProperty()).property("revoked", new BooleanProperty())
			        .property("canRetake", new BooleanProperty()).property("verificationCode", new StringProperty())
			        .property("voided", new BooleanProperty());
		}
		return model;
	}
	
	@Override
	public Model getCREATEModel(Representation rep) {
		return new ModelImpl().property("course", new StringProperty().example("uuid")).required("course");
	}
	
	@Override
	public Model getUPDATEModel(Representation rep) {
		return new ModelImpl().property("assigned", new BooleanProperty()).property("dateDue", new DateProperty())
		        .property("reset", new BooleanProperty()).property("retake", new BooleanProperty());
	}
	
	private TrainingEnrollmentService getService() {
		return Context.getService(TrainingEnrollmentService.class);
	}
}
