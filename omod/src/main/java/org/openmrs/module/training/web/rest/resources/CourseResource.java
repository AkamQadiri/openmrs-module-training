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

import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.openmrs.api.context.Context;
import org.openmrs.module.training.api.TrainingCourseService;
import org.openmrs.module.training.api.util.LocalizedTextUtil;
import org.openmrs.module.training.api.util.TrainingJsonUtil;
import org.openmrs.module.training.model.Course;
import org.openmrs.module.training.model.CourseCategory;
import org.openmrs.module.training.model.CourseDescription;
import org.openmrs.module.training.model.CourseModule;
import org.openmrs.module.training.model.CourseName;
import org.openmrs.module.webservices.rest.SimpleObject;
import org.openmrs.module.webservices.rest.web.ConversionUtil;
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
import org.openmrs.module.webservices.rest.web.resource.impl.EmptySearchResult;
import org.openmrs.module.webservices.rest.web.resource.impl.NeedsPaging;
import org.openmrs.module.webservices.rest.web.response.ConversionException;
import org.openmrs.module.webservices.rest.web.response.IllegalRequestException;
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
 * Search with {@code q} for text in a name or description, {@code category} (a uuid) and
 * {@code published=true} for the published courses and the courses the user is enrolled in, or with
 * {@code revisionsOf} (a uuid) for the revisions of a course.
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
	
	/**
	 * Creates a course, or with {@code copyOf} as the only property an unpublished copy of the course
	 * with that uuid, or with {@code revisionOf} its next revision, with copies of its lessons and
	 * exercises.
	 */
	@Override
	public Object create(SimpleObject propertiesToCreate, RequestContext context) throws ResponseException {
		boolean isRevision = propertiesToCreate.containsKey("revisionOf");
		if (!isRevision && !propertiesToCreate.containsKey("copyOf")) {
			return TrainingResources.asBadRequest(() -> super.create(propertiesToCreate, context));
		}
		Object original = propertiesToCreate.get(isRevision ? "revisionOf" : "copyOf");
		Course course = original instanceof String && propertiesToCreate.size() == 1 ? getByUniqueId((String) original)
		        : null;
		if (course == null) {
			throw new IllegalRequestException(
			        Context.getMessageSourceService().getMessage("training.course.original.invalid"));
		}
		Course copy = TrainingResources
		        .asBadRequest(() -> isRevision ? getService().createRevision(course) : getService().duplicateCourse(course));
		return ConversionUtil.convertToRepresentation(copy, context.getRepresentation());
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
		return TrainingResources.asBadRequest(() -> getService().unretireCourse(course));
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
			description.addProperty("objectives");
			description.addProperty("audience");
			description.addProperty("languages");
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
		description.addProperty("passMark");
		description.addProperty("validMonths");
		description.addProperty("categories", Representation.REF);
		description.addProperty("published");
		description.addProperty("retired");
		description.addProperty("revision");
		description.addProperty("superseded");
		description.addProperty("version");
	}
	
	@Override
	public DelegatingResourceDescription getCreatableProperties() {
		DelegatingResourceDescription description = new DelegatingResourceDescription();
		description.addRequiredProperty("names");
		description.addProperty("descriptions");
		description.addProperty("objectives");
		description.addProperty("audience");
		description.addProperty("passMark");
		description.addProperty("validMonths");
		description.addProperty("categories");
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
	public void setConvertedProperties(Course delegate, Map<String, Object> propertyMap,
	        DelegatingResourceDescription description, boolean mustIncludeRequiredProperties) throws ConversionException {
		TrainingResources.requireNoNestedObjects(propertyMap, "names", "descriptions", "objectives", "audience",
		    "categories");
		TrainingResources.requireCurrentVersion(propertyMap, delegate.getVersion());
		super.setConvertedProperties(delegate, propertyMap, description, mustIncludeRequiredProperties);
	}
	
	@Override
	public Object getProperty(Course course, String propertyName) throws ConversionException {
		TrainingResources.requireSingleProperty(propertyName);
		return super.getProperty(course, propertyName);
	}
	
	@PropertyGetter("estimatedMinutes")
	public Integer getEstimatedMinutes(Course course) {
		return getService().getEstimatedMinutes(course);
	}
	
	/**
	 * Only for managers, and in a custom representation.
	 */
	@PropertyGetter("hasStudents")
	public boolean getHasStudents(Course course) {
		return getService().hasStudents(course);
	}
	
	@PropertyGetter("languages")
	public List<String> getLanguages(Course course) {
		return getService().getCourseLanguages(course);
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
	
	@PropertyGetter("objectives")
	public Object getObjectives(Course course) {
		return TrainingJsonUtil.fromJson(course.getObjectives(), Object.class);
	}
	
	@PropertySetter("objectives")
	public void setObjectives(Course course, Object value) {
		course.setObjectives(LocalizedTexts.toJson(value));
	}
	
	@PropertyGetter("audience")
	public Object getAudience(Course course) {
		return TrainingJsonUtil.fromJson(course.getAudience(), Object.class);
	}
	
	@PropertySetter("audience")
	public void setAudience(Course course, Object value) {
		course.setAudience(LocalizedTexts.toJson(value));
	}
	
	@PropertyGetter("categories")
	public List<CourseCategory> getCategories(Course course) {
		return course.getCategories().stream().sorted(CourseCategory.byName()).collect(Collectors.toList());
	}
	
	/**
	 * @param value the uuids of the categories, or null for none
	 */
	@PropertySetter("categories")
	public void setCategories(Course course, List<String> value) {
		Set<CourseCategory> categories = new HashSet<>();
		for (Object uuid : value == null ? Collections.emptyList() : value) {
			CourseCategory category = getService().getCourseCategoryByUuid(String.valueOf(uuid));
			if (category == null) {
				throw new ConversionException("No category has the uuid " + uuid);
			}
			categories.add(category);
		}
		course.getCategories().retainAll(categories);
		course.getCategories().addAll(categories);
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
	
	/**
	 * Finds courses by text in a name or description, in the order they were created, or sorted by the
	 * {@code sort} parameter: {@code name} in the user's language, or {@code newest} first.
	 */
	@Override
	protected PageableResult doSearch(RequestContext context) {
		String revisionsOf = context.getParameter("revisionsOf");
		if (revisionsOf != null) {
			Course course = getByUniqueId(revisionsOf);
			return course == null ? new EmptySearchResult() : new NeedsPaging<>(getService().getRevisions(course), context);
		}
		String categoryUuid = context.getParameter("category");
		CourseCategory category = categoryUuid == null ? null : getService().getCourseCategoryByUuid(categoryUuid);
		if (categoryUuid != null && category == null) {
			return new EmptySearchResult();
		}
		boolean publishedOnly = Boolean.parseBoolean(context.getParameter("published"));
		List<Course> courses = new ArrayList<>(
		        getService().searchCourses(context.getParameter("q"), category, context.getIncludeAll(), publishedOnly));
		String sort = context.getParameter("sort");
		if ("name".equals(sort)) {
			courses.sort(
			    Comparator.comparing(Course::getName, Comparator.nullsLast(Collator.getInstance(Context.getLocale()))));
		} else if ("newest".equals(sort)) {
			courses.sort(Comparator.comparing(Course::getDateCreated).reversed());
		} else if (sort != null) {
			throw new IllegalRequestException(Context.getMessageSourceService().getMessage("training.course.sort.invalid"));
		}
		return new NeedsPaging<>(courses, context);
	}
	
	@Override
	public Model getGETModel(Representation rep) {
		ModelImpl model = (ModelImpl) super.getGETModel(rep);
		model.property("uuid", new StringProperty()).property("display", new StringProperty());
		if (rep instanceof DefaultRepresentation || rep instanceof FullRepresentation) {
			model.property("name", new StringProperty()).property("description", new StringProperty())
			        .property("estimatedMinutes", new IntegerProperty()).property("passMark", new IntegerProperty())
			        .property("published", new BooleanProperty()).property("retired", new BooleanProperty())
			        .property("version", new IntegerProperty()).property("validMonths", new IntegerProperty())
			        .property("revision", new IntegerProperty()).property("superseded", new BooleanProperty())
			        .property("categories", new ArrayProperty(new RefProperty("#/definitions/TrainingCategoryGetRef")));
		}
		if (rep instanceof FullRepresentation) {
			model.property("modules", new ArrayProperty(new RefProperty("#/definitions/TrainingCourseModuleGet")))
			        .property("names", new MapProperty(new StringProperty()))
			        .property("descriptions", new MapProperty(new StringProperty()))
			        .property("objectives", new MapProperty(new StringProperty()))
			        .property("audience", new MapProperty(new StringProperty()))
			        .property("languages", new ArrayProperty(new StringProperty()));
		}
		return model;
	}
	
	@Override
	public Model getCREATEModel(Representation rep) {
		return ((ModelImpl) getUPDATEModel(rep)).property("copyOf", new StringProperty()).property("revisionOf",
		    new StringProperty());
	}
	
	@Override
	public Model getUPDATEModel(Representation rep) {
		return new ModelImpl().property("names", new MapProperty(new StringProperty()))
		        .property("descriptions", new MapProperty(new StringProperty())).property("passMark", new IntegerProperty())
		        .property("objectives", new MapProperty(new StringProperty()))
		        .property("audience", new MapProperty(new StringProperty())).property("validMonths", new IntegerProperty())
		        .property("categories", new ArrayProperty(new StringProperty())).property("published", new BooleanProperty())
		        .property("version", new IntegerProperty());
	}
	
	private TrainingCourseService getService() {
		return Context.getService(TrainingCourseService.class);
	}
}
