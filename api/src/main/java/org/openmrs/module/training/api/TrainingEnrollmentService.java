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

import static org.openmrs.module.training.api.util.TrainingPrivilegeConstants.MANAGE_COURSES;
import static org.openmrs.module.training.api.util.TrainingPrivilegeConstants.TAKE_COURSES;
import static org.openmrs.module.training.api.util.TrainingPrivilegeConstants.VIEW_ANALYTICS;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.openmrs.Location;
import org.openmrs.Role;
import org.openmrs.User;
import org.openmrs.annotation.Authorized;
import org.openmrs.annotation.Logging;
import org.openmrs.api.OpenmrsService;
import org.openmrs.module.training.model.Certificate;
import org.openmrs.module.training.model.Course;
import org.openmrs.module.training.model.CourseCompletion;
import org.openmrs.module.training.model.CourseEnrollment;
import org.openmrs.module.training.model.CourseModule;
import org.openmrs.module.training.model.EnrollmentStatus;
import org.openmrs.module.training.model.ModuleProgress;

/**
 * Manages enrollments and each student's progress through the modules of a course. Students can
 * change only their own enrollments, and read other users' enrollments only with the
 * {@value org.openmrs.module.training.api.util.TrainingPrivilegeConstants#VIEW_ANALYTICS}
 * privilege.
 */
public interface TrainingEnrollmentService extends OpenmrsService {
	
	/**
	 * @return the enrollment with the given uuid, or null if there is none
	 * @throws org.openmrs.api.APIAuthenticationException if the enrollment belongs to another user and
	 *             the caller cannot view analytics
	 */
	@Authorized({ TAKE_COURSES, VIEW_ANALYTICS })
	CourseEnrollment getCourseEnrollmentByUuid(String uuid);
	
	/**
	 * Finds enrollments a page at a time.
	 * 
	 * @param user the enrolled user, or null for all users
	 * @param course the course, or null for all courses
	 * @param query words that must each be in the student's username or in a given, middle or family
	 *            name of the student, ignoring case; blank for all students
	 * @param startIndex the index of the first enrollment to return, or null for the first
	 * @param limit the most enrollments to return, or null for all
	 * @return the matching enrollments that are not voided, newest first
	 * @throws org.openmrs.api.APIAuthenticationException if the user is not the caller, including null
	 *             for all users, and the caller cannot view analytics
	 */
	@Authorized({ TAKE_COURSES, VIEW_ANALYTICS })
	List<CourseEnrollment> getCourseEnrollments(User user, Course course, String query, Integer startIndex, Integer limit);
	
	/**
	 * @return the number of enrollments that
	 *         {@link #getCourseEnrollments(User, Course, String, Integer, Integer)} finds without a
	 *         start index and a limit
	 * @throws org.openmrs.api.APIAuthenticationException if the user is not the caller, including null
	 *             for all users, and the caller cannot view analytics
	 */
	@Authorized({ TAKE_COURSES, VIEW_ANALYTICS })
	long getCountOfCourseEnrollments(User user, Course course, String query);
	
	/**
	 * Finds the enrollments that someone assigned, for reporting who completed what they were assigned.
	 * Test enrollments are left out; those in retired courses stay, since students can still finish
	 * them.
	 * 
	 * @param criteria what to narrow the enrollments by
	 * @param status where the student stands, or null for every status
	 * @param startIndex the index of the first enrollment to return, or null for the first
	 * @param limit the most enrollments to return, or null for all
	 * @return the matching enrollments, those due first and those without a due date last
	 */
	@Authorized(VIEW_ANALYTICS)
	List<CourseEnrollment> getAssignedEnrollments(AssignedEnrollmentCriteria criteria, EnrollmentStatus status,
	        Integer startIndex, Integer limit);
	
	/**
	 * @return the number of enrollments that
	 *         {@link #getAssignedEnrollments(AssignedEnrollmentCriteria, EnrollmentStatus, Integer, Integer)}
	 *         finds without a start index and a limit
	 */
	@Authorized(VIEW_ANALYTICS)
	long getCountOfAssignedEnrollments(AssignedEnrollmentCriteria criteria, EnrollmentStatus status);
	
	/**
	 * Counts the assigned enrollments in each status, for a summary of the report.
	 * 
	 * @param criteria what to narrow the enrollments by
	 * @return the number of matching enrollments in each status, every status included
	 */
	@Authorized(VIEW_ANALYTICS)
	Map<EnrollmentStatus, Long> getCountsOfAssignedEnrollmentsByStatus(AssignedEnrollmentCriteria criteria);
	
	/**
	 * Enrolls the authenticated user in the course. A user who can manage courses can enroll in an
	 * unpublished course to try it out, which makes a test enrollment.
	 * 
	 * @return the new enrollment, or the existing one if the user is already enrolled in the course or
	 *         in another revision of it
	 * @throws TrainingRuleException if the course is null, or the user is not enrolled yet and the
	 *             course is retired or replaced by a later revision, or is not published and the user
	 *             cannot manage courses
	 */
	@Authorized(TAKE_COURSES)
	CourseEnrollment enrollInCourse(Course course);
	
	/**
	 * Assigns the course to the users, enrolling those who are not enrolled yet, and sets the date it
	 * was assigned to now. A user who already has the course assigned, completed or not, keeps that
	 * assignment and its due date, so that assigning the course again, such as to a role to reach its
	 * new members, does not move anyone's deadline. A user enrolled in an earlier revision keeps it,
	 * unless they need a new certificate, and then starts the course over. A manager's test enrollment
	 * becomes a real one, started from the beginning.
	 * 
	 * @param dateDue when the course is due, or null for no due date
	 * @return the enrollments it assigned, and those that already had the course assigned
	 * @throws TrainingRuleException if the due date has passed, the course is not published, is retired
	 *             or was replaced by a later revision, or a user is retired or cannot take courses
	 */
	@Authorized(MANAGE_COURSES)
	CourseAssignment assignCourse(Course course, Collection<User> users, LocalDate dateDue);
	
	/**
	 * Assigns the course to the users who have the role now and can take courses, as
	 * {@link #assignCourse(Course, Collection, LocalDate)} does. Users who have the role only through a
	 * role that inherits it, and users who get the role later, are not assigned. Finding the users
	 * needs the Get Users privilege.
	 * 
	 * @return the enrollments it assigned, and those that already had the course assigned
	 * @throws TrainingRuleException if the due date has passed, or the course is not published or is
	 *             retired
	 */
	@Authorized(MANAGE_COURSES)
	CourseAssignment assignCourseToRole(Course course, Role role, LocalDate dateDue);
	
	/**
	 * Assigns the course to the users whose default location is the location or one below it and who
	 * can take courses, as {@link #assignCourse(Course, Collection, LocalDate)} does. Users who get the
	 * location later are not assigned.
	 * 
	 * @return the enrollments it assigned, and those that already had the course assigned
	 * @throws TrainingRuleException as {@link #assignCourse(Course, Collection, LocalDate)} does
	 */
	@Authorized(MANAGE_COURSES)
	CourseAssignment assignCourseToLocation(Course course, Location location, LocalDate dateDue);
	
	/**
	 * Moves or removes the due date of an assigned course that is not completed.
	 * 
	 * @param dateDue the new due date, or null for none
	 * @return the enrollment
	 * @throws TrainingRuleException if the due date has passed, or the course is not assigned or is
	 *             completed
	 */
	@Authorized(MANAGE_COURSES)
	CourseEnrollment changeDueDate(CourseEnrollment enrollment, LocalDate dateDue);
	
	/**
	 * @return whether the student can take the course again: they need a new certificate, see
	 *         {@link CourseEnrollment#needsRetake()}, and the course has a revision open to students
	 */
	@Authorized({ TAKE_COURSES, VIEW_ANALYTICS })
	boolean canRetake(CourseEnrollment enrollment);
	
	/**
	 * Lets the student take the course again, in its latest revision, to renew the certificate. The
	 * earlier certificate stays valid until it expires. An assigned course stays assigned, and is due
	 * when the certificate expires.
	 * 
	 * @return the enrollment to take the course in, which is another one if the course has a later
	 *         revision
	 * @throws TrainingRuleException if the student cannot take the course again now, see
	 *             {@link #canRetake(CourseEnrollment)}
	 * @throws org.openmrs.api.APIAuthenticationException if the enrollment belongs to another user and
	 *             the caller cannot manage courses
	 */
	@Authorized({ TAKE_COURSES, MANAGE_COURSES })
	CourseEnrollment retakeCourse(CourseEnrollment enrollment);
	
	/**
	 * Finds the assigned enrollments whose certificate expires soon or has expired, for
	 * {@link org.openmrs.module.training.api.RetakeTask}. Users who are retired or can no longer take
	 * courses are left out, as are courses that are not open.
	 */
	@Authorized(MANAGE_COURSES)
	List<CourseEnrollment> getAssignedEnrollmentsToRetake();
	
	/**
	 * Takes the assignment, its due date and the date it was assigned off the enrollment, which stays.
	 * 
	 * @return the enrollment
	 */
	@Authorized(MANAGE_COURSES)
	CourseEnrollment unassignCourse(CourseEnrollment enrollment);
	
	/**
	 * Lets the student do the module again: deletes its progress, voids the attempts at its exercise,
	 * and reopens a completed course if the module is one it needs.
	 */
	@Authorized(MANAGE_COURSES)
	void resetModule(CourseEnrollment enrollment, CourseModule courseModule);
	
	/**
	 * Lets the student start the course over: deletes the progress of every module and voids every
	 * attempt and the feedback, which the student can give again once they complete the course again.
	 * The enrollment and its assignment stay.
	 * 
	 * @return the enrollment
	 */
	@Authorized(MANAGE_COURSES)
	CourseEnrollment resetEnrollment(CourseEnrollment enrollment);
	
	/**
	 * Lists the roles that a course can be assigned to and the assigned training report can be filtered
	 * by, without the privilege to manage roles that listing them through the user service needs. Every
	 * user has the Anonymous and Authenticated roles, which are left out.
	 * 
	 * @return the roles, by name
	 */
	@Authorized({ MANAGE_COURSES, VIEW_ANALYTICS })
	List<Role> getAssignableRoles();
	
	/**
	 * Creates a user with the Training: Student role only, and a person with the name and gender, and
	 * flags the user to change the password at the next sign-in. The daemon user saves them, so the
	 * caller needs no privilege to add people or users, which core would let them use to edit any
	 * person. The caller must still hold the student role's privileges, as core requires to give a
	 * role, which the Training: Instructor role does through inheriting it. The caller is recorded as
	 * the creator. Call it outside a transaction, as it waits for the daemon.
	 * 
	 * @param familyName the family name, or blank for none
	 * @param gender M, F, O or U
	 * @param defaultLocation the user's default location, or null for none
	 * @return the new user, detached from the session
	 * @throws TrainingRuleException if the username is blank or another user has it as a username or
	 *             system id, the password is empty, the gender is not one of the four, the location is
	 *             retired, or the caller lacks a privilege of the student role
	 * @throws org.openmrs.api.ValidationException if core rejects the username or the name
	 * @throws org.openmrs.api.PasswordException if the password does not meet the password policy
	 */
	@Authorized(MANAGE_COURSES)
	@Logging(ignoredArgumentIndexes = { 1 })
	User createStudent(String username, String password, String givenName, String familyName, String gender,
	        Location defaultLocation);
	
	/**
	 * @return the module progress with the given uuid, or null if there is none
	 * @throws org.openmrs.api.APIAuthenticationException if the enrollment belongs to another user and
	 *             the caller cannot view analytics
	 */
	@Authorized({ TAKE_COURSES, VIEW_ANALYTICS })
	ModuleProgress getModuleProgressByUuid(String uuid);
	
	/**
	 * @return the progress of each module the enrollment has started
	 * @throws org.openmrs.api.APIAuthenticationException if the enrollment belongs to another user and
	 *             the caller cannot view analytics
	 */
	@Authorized({ TAKE_COURSES, VIEW_ANALYTICS })
	List<ModuleProgress> getModuleProgress(CourseEnrollment enrollment);
	
	/**
	 * Records that the student opened the module and updates the enrollment's progress. Moving on from
	 * a lesson completes it; an exercise is completed once it is done, see
	 * {@link #completeModule(CourseEnrollment, CourseModule)}.
	 * 
	 * @return the module's progress
	 * @throws TrainingRuleException if the module is not in the course or a required module before it
	 *             is not completed
	 * @throws org.openmrs.api.APIAuthenticationException if the enrollment belongs to another user
	 */
	@Authorized(TAKE_COURSES)
	ModuleProgress startModule(CourseEnrollment enrollment, CourseModule courseModule);
	
	/**
	 * Marks the module as completed and updates the enrollment's progress. The progress counts the
	 * required modules, or all modules if the course has none, and the course is completed once they
	 * are, which adds a completion record. An exercise is done once the student answered it; a required
	 * one only once an answer was correct or used up the only try. A module that is completed already
	 * stays completed, also when a regrade has turned the answer wrong since.
	 * 
	 * @return the module's progress
	 * @throws TrainingRuleException if the module is not in the course, a required module before it is
	 *             not completed, or it is an exercise that is not done
	 * @throws org.openmrs.api.APIAuthenticationException if the enrollment belongs to another user
	 */
	@Authorized(TAKE_COURSES)
	ModuleProgress completeModule(CourseEnrollment enrollment, CourseModule courseModule);
	
	/**
	 * @return the completion record with the given uuid, or null if there is none
	 * @throws org.openmrs.api.APIAuthenticationException if the record belongs to another user and the
	 *             caller can neither view analytics nor manage courses
	 */
	@Authorized({ TAKE_COURSES, VIEW_ANALYTICS, MANAGE_COURSES })
	CourseCompletion getCourseCompletionByUuid(String uuid);
	
	/**
	 * @return the user's completion records, newest first; a reset leaves the earlier ones
	 * @throws org.openmrs.api.APIAuthenticationException if the user is not the caller and the caller
	 *             can neither view analytics nor manage courses
	 */
	@Authorized({ TAKE_COURSES, VIEW_ANALYTICS, MANAGE_COURSES })
	List<CourseCompletion> getCourseCompletions(User user);
	
	/**
	 * Looks a certificate up by its verification code. Users who can neither view analytics nor manage
	 * courses can look up only their own, and are refused for any other code, so that they cannot learn
	 * which codes exist.
	 * 
	 * @param verificationCode the code, in any case and with spaces around it
	 * @return the completion record with the code, or null if there is none
	 * @throws org.openmrs.api.APIAuthenticationException if the caller can neither view analytics nor
	 *             manage courses and the code is not that of one of the caller's records
	 */
	@Authorized({ TAKE_COURSES, VIEW_ANALYTICS, MANAGE_COURSES })
	CourseCompletion getCourseCompletionByVerificationCode(String verificationCode);
	
	/**
	 * Looks up what anyone may know about a certificate from its verification code, without signing in.
	 * 
	 * @param verificationCode the code, in any case and with spaces or dashes in it
	 * @param locale the language to name the course in
	 * @return the certificate, or null if there is none with the code
	 */
	Certificate getCertificate(String verificationCode, Locale locale);
	
	/**
	 * Revokes the certificate, which then no longer counts as passed and shows as revoked to whoever
	 * checks it.
	 * 
	 * @param reason why, which the student sees
	 * @throws TrainingRuleException if the reason is blank or longer than its column, or there is no
	 *             certificate, because the course was not passed or it was revoked already
	 */
	@Authorized(MANAGE_COURSES)
	CourseCompletion revokeCertificate(CourseCompletion completion, String reason);
	
	/**
	 * Makes a revoked certificate valid again, unless it has expired.
	 */
	@Authorized(MANAGE_COURSES)
	CourseCompletion restoreCertificate(CourseCompletion completion);
	
	/**
	 * @return the record of the enrollment's current completion, or null while the course is not
	 *         completed
	 * @throws org.openmrs.api.APIAuthenticationException if the enrollment belongs to another user and
	 *             the caller can neither view analytics nor manage courses
	 */
	@Authorized({ TAKE_COURSES, VIEW_ANALYTICS, MANAGE_COURSES })
	CourseCompletion getCurrentCourseCompletion(CourseEnrollment enrollment);
}
