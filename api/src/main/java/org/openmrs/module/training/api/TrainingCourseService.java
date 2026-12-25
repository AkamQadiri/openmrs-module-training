/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.training.api;

import static org.openmrs.module.training.api.util.TrainingPrivilegeConstants.GET_COURSES;
import static org.openmrs.module.training.api.util.TrainingPrivilegeConstants.MANAGE_COURSES;
import static org.openmrs.module.training.api.util.TrainingPrivilegeConstants.PURGE_COURSES;
import static org.openmrs.module.training.api.util.TrainingPrivilegeConstants.TAKE_COURSES;
import static org.openmrs.module.training.api.util.TrainingPrivilegeConstants.VIEW_ANALYTICS;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.List;

import org.openmrs.annotation.Authorized;
import org.openmrs.api.OpenmrsService;
import org.openmrs.module.training.model.Course;
import org.openmrs.module.training.model.CourseCategory;
import org.openmrs.module.training.model.CourseEnrollment;
import org.openmrs.module.training.model.CourseFeedback;
import org.openmrs.module.training.model.CourseModule;

/**
 * Manages courses, the modules that make up a course, and the feedback students give on a course.
 */
public interface TrainingCourseService extends OpenmrsService {
	
	/**
	 * Users with neither the
	 * {@value org.openmrs.module.training.api.util.TrainingPrivilegeConstants#MANAGE_COURSES} nor the
	 * {@value org.openmrs.module.training.api.util.TrainingPrivilegeConstants#VIEW_ANALYTICS} privilege
	 * get an unpublished course only if they are enrolled in it.
	 * 
	 * @return the course with the given uuid, or null if there is none or the user may not see it
	 */
	@Authorized(GET_COURSES)
	Course getCourseByUuid(String uuid);
	
	/**
	 * Users with neither the
	 * {@value org.openmrs.module.training.api.util.TrainingPrivilegeConstants#MANAGE_COURSES} nor the
	 * {@value org.openmrs.module.training.api.util.TrainingPrivilegeConstants#VIEW_ANALYTICS} privilege
	 * get only the published courses that are not retired, and the courses they are enrolled in.
	 * 
	 * @return all courses, oldest first
	 */
	@Authorized(GET_COURSES)
	List<Course> getAllCourses(boolean includeRetired);
	
	/**
	 * Finds courses whose name or description contains the query, ignoring case. Users with neither the
	 * {@value org.openmrs.module.training.api.util.TrainingPrivilegeConstants#MANAGE_COURSES} nor the
	 * {@value org.openmrs.module.training.api.util.TrainingPrivilegeConstants#VIEW_ANALYTICS} privilege
	 * always search with {@code publishedOnly} and without {@code includeRetired}.
	 * 
	 * @param query the text to look for; blank matches every course
	 * @param category a category the courses have, or null for any
	 * @param includeRetired also finds the retired courses and the revisions that a later one replaced
	 * @param publishedOnly finds only the published courses, and the courses the user is enrolled in,
	 *            whether or not those are published or retired. Of a course with several revisions,
	 *            that is the one the user is enrolled in, or else the one open to students.
	 * @return the matching courses, oldest first
	 */
	@Authorized(GET_COURSES)
	List<Course> searchCourses(String query, CourseCategory category, boolean includeRetired, boolean publishedOnly);
	
	/**
	 * Saves the course. Publishing a revision closes the earlier ones to new students.
	 * 
	 * @throws org.openmrs.api.ValidationException if the course is invalid, such as having no name
	 * @throws TrainingRuleException if the course is published and has no modules that are not voided,
	 *             or its pass mark changed after students enrolled, which needs a new revision
	 */
	@Authorized(MANAGE_COURSES)
	Course saveCourse(Course course);
	
	/**
	 * Creates the next revision of the course as an unpublished draft, with copies of its lessons and
	 * exercises, so that its modules and pass mark can change without affecting the students already
	 * enrolled. They finish the revision they started.
	 *
	 * @throws TrainingRuleException if the course has a later revision that is not retired
	 */
	@Authorized(MANAGE_COURSES)
	Course createRevision(Course course);
	
	/**
	 * @return whether students are enrolled in the course, which fixes its modules and pass mark; test
	 *         enrollments do not count
	 */
	@Authorized(MANAGE_COURSES)
	boolean hasStudents(Course course);
	
	/**
	 * @return the revisions of the course, itself included, the first one first
	 */
	@Authorized({ MANAGE_COURSES, VIEW_ANALYTICS })
	List<Course> getRevisions(Course course);
	
	/**
	 * @return every category of courses, by name
	 */
	@Authorized(GET_COURSES)
	List<CourseCategory> getCourseCategories();
	
	@Authorized(GET_COURSES)
	CourseCategory getCourseCategoryByUuid(String uuid);
	
	/**
	 * @throws org.openmrs.api.ValidationException if the category has no English name
	 */
	@Authorized(MANAGE_COURSES)
	CourseCategory saveCourseCategory(CourseCategory category);
	
	/**
	 * Deletes the category. The courses that have it stay.
	 */
	@Authorized(MANAGE_COURSES)
	void deleteCourseCategory(CourseCategory category);
	
	/**
	 * Retires the course with the reason. Students no longer see a retired course or enroll in it.
	 * 
	 * @throws org.openmrs.api.ValidationException if the reason is longer than its column
	 */
	@Authorized(MANAGE_COURSES)
	Course retireCourse(Course course, String reason);
	
	/**
	 * Unretires the course, so that students see it again if it is published.
	 */
	@Authorized(MANAGE_COURSES)
	Course unretireCourse(Course course);
	
	/**
	 * Deletes the course from the database, with its names, descriptions, modules and test enrollments.
	 * The lessons and exercises of the modules stay. A course that a student enrolled in cannot be
	 * purged; retire it instead.
	 * 
	 * @throws TrainingRuleException if the course has enrollments other than tests, voided ones
	 *             included
	 */
	@Authorized(PURGE_COURSES)
	void purgeCourse(Course course);
	
	/**
	 * Writes the course to a course archive: a ZIP file with the course, its modules, lessons and
	 * exercises in course.json, followed by each media file its lessons show as media/&lt;uuid&gt;.
	 */
	@Authorized(MANAGE_COURSES)
	void exportCourse(Course course, OutputStream out) throws IOException;
	
	/**
	 * Creates the course in a course archive, or in a course.json on its own when the course has no
	 * media files, as an unpublished draft. The course, its modules, lessons and exercises keep their
	 * uuids, unless it is imported as a copy; the media files are stored again under new ones.
	 *
	 * @param asCopy whether to give the course, its modules, lessons and exercises new uuids, so that a
	 *            course imported before, such as an earlier version of it, can be imported again
	 * @return the new course
	 * @throws CourseAlreadyImportedException if a uuid in the file is already used here and the course
	 *             is not imported as a copy
	 * @throws TrainingRuleException if the file is not a course archive or cannot be read, or a media
	 *             file is missing, too large or of a type that is not allowed
	 * @throws org.openmrs.api.ValidationException if the course, or something in it, is invalid
	 */
	@Authorized(MANAGE_COURSES)
	Course importCourse(InputStream in, boolean asCopy);
	
	/**
	 * Creates an unpublished copy of the course, with copies of its lessons and exercises, so that it
	 * can be changed without changing the course. The copy's names say that it is a copy.
	 *
	 * @throws org.openmrs.api.ValidationException if the copy is invalid, such as when a name that says
	 *             it is a copy is too long
	 */
	@Authorized(MANAGE_COURSES)
	Course duplicateCourse(Course course);
	
	/**
	 * @return the course module with the given uuid, or null if there is none or the user may not see
	 *         its course, as at {@link #getCourseByUuid(String)}
	 */
	@Authorized(GET_COURSES)
	CourseModule getCourseModuleByUuid(String uuid);
	
	/**
	 * @return the course's modules that are not voided, in course order
	 */
	@Authorized(GET_COURSES)
	List<CourseModule> getCourseModulesByCourse(Course course);
	
	/**
	 * Finds the languages that the course is translated into: those that every text of the course has,
	 * from its names to the texts inside its lessons and exercises.
	 * 
	 * @return the languages, English first and the others in alphabetical order
	 */
	@Authorized(GET_COURSES)
	List<String> getCourseLanguages(Course course);
	
	/**
	 * @return the estimated minutes of the course's lessons and exercises together, or null when none
	 *         has an estimate
	 */
	@Authorized(GET_COURSES)
	Integer getEstimatedMinutes(Course course);
	
	/**
	 * Saves the course module.
	 * 
	 * @throws org.openmrs.api.ValidationException if the module is invalid, such as a lesson module
	 *             without a lesson
	 * @throws TrainingRuleException if students are enrolled in the course, which then changes in a new
	 *             revision
	 */
	@Authorized(MANAGE_COURSES)
	CourseModule saveCourseModule(CourseModule courseModule);
	
	/**
	 * Voids the course module with the reason, which removes it from the course.
	 * 
	 * @throws org.openmrs.api.ValidationException if the reason is longer than its column
	 * @throws TrainingRuleException if students are enrolled in the course, which then changes in a new
	 *             revision, or the course is published and this is its last module
	 */
	@Authorized(MANAGE_COURSES)
	CourseModule voidCourseModule(CourseModule courseModule, String reason);
	
	/**
	 * @return the feedback with the given uuid, or null if there is none
	 * @throws org.openmrs.api.APIAuthenticationException if the feedback is on another user's
	 *             enrollment and the caller cannot view analytics
	 */
	@Authorized({ TAKE_COURSES, VIEW_ANALYTICS })
	CourseFeedback getCourseFeedbackByUuid(String uuid);
	
	/**
	 * @return the feedback given for the enrollment, or null if there is none
	 * @throws org.openmrs.api.APIAuthenticationException if the enrollment belongs to another user and
	 *             the caller cannot view analytics
	 */
	@Authorized({ TAKE_COURSES, VIEW_ANALYTICS })
	CourseFeedback getCourseFeedbackByEnrollment(CourseEnrollment enrollment);
	
	/**
	 * Saves feedback on a completed course. A student can give feedback once per completion, and only
	 * on their own enrollment.
	 * 
	 * @throws TrainingRuleException if the course is not completed or the feedback was already given
	 * @throws org.openmrs.api.ValidationException if a rating is out of range or the comment is too
	 *             long
	 * @throws org.openmrs.api.APIAuthenticationException if the enrollment belongs to another user
	 */
	@Authorized(TAKE_COURSES)
	CourseFeedback saveCourseFeedback(CourseFeedback courseFeedback);
}
