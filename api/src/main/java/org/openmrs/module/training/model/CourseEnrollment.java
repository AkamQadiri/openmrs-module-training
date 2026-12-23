/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.training.model;

import java.time.LocalDate;
import java.util.Date;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.FetchType;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.JoinColumn;
import javax.persistence.ManyToOne;
import javax.persistence.Table;
import javax.persistence.Temporal;
import javax.persistence.TemporalType;
import javax.persistence.UniqueConstraint;

import org.openmrs.BaseChangeableOpenmrsData;
import org.openmrs.User;

/**
 * A user's enrollment in a course, with the user's progress through it. A user has one enrollment
 * per course.
 */
@Entity
@Table(name = "training_course_enrollment", uniqueConstraints = @UniqueConstraint(columnNames = { "user_id", "course_id" }))
public class CourseEnrollment extends BaseChangeableOpenmrsData {
	
	private static final long serialVersionUID = 1L;
	
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "course_enrollment_id")
	private Integer id;
	
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "user_id", nullable = false)
	private User user;
	
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "course_id", nullable = false)
	private Course course;
	
	@Column(name = "date_enrolled", nullable = false)
	@Temporal(TemporalType.TIMESTAMP)
	private Date dateEnrolled;
	
	@Column(name = "date_completed")
	@Temporal(TemporalType.TIMESTAMP)
	private Date dateCompleted;
	
	@Column(name = "date_last_accessed")
	@Temporal(TemporalType.TIMESTAMP)
	private Date dateLastAccessed;
	
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "last_accessed_module_id")
	private CourseModule lastAccessedModule;
	
	@Column(name = "progress_percentage", nullable = false)
	private Integer progressPercentage = 0;
	
	/**
	 * Who assigned the course to the student, or null if the student enrolled on their own.
	 */
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "assigned_by")
	private User assignedBy;
	
	/**
	 * The day an assigned course is due, through the end of that day in the server's time zone, or null
	 * if it has no due date.
	 */
	@Column(name = "date_due")
	private LocalDate dateDue;
	
	/**
	 * When the course was last assigned to the student, or null if it is not assigned.
	 */
	@Column(name = "date_assigned")
	@Temporal(TemporalType.TIMESTAMP)
	private Date dateAssigned;
	
	/**
	 * Whether a course manager enrolled to try out an unpublished course. Analytics leave a test
	 * enrollment out.
	 */
	@Column(name = "test", nullable = false)
	private Boolean test = false;
	
	/**
	 * The share in percent of the exercises the course needs, the required ones or all of them in a
	 * course without required modules, that the student answered correctly at the first graded attempt;
	 * retries don't raise it. Kept from when the course was completed, so that later changes to the
	 * course leave it as it was; null before then and in a course without exercises.
	 */
	@Column(name = "score")
	private Integer score;
	
	/**
	 * The course's pass mark when the course was completed, which later changes to the course leave as
	 * it was; null before then and in a course without a pass mark.
	 */
	@Column(name = "pass_mark")
	private Integer passMark;
	
	/**
	 * Whether the share of exercises answered correctly reached the pass mark, compared before the
	 * score is rounded; null until the course is completed and in a course without a pass mark. A
	 * course without exercises is passed by completing it.
	 */
	@Column(name = "passed")
	private Boolean passed;
	
	/**
	 * The number of counted exercises answered correctly at the first graded attempt, which
	 * {@link #getScore()} is the share of; null until the course is completed.
	 */
	@Column(name = "exercises_correct")
	private Integer exercisesCorrect;
	
	/**
	 * The number of counted exercises when the course was completed; null when
	 * {@link #getExercisesCorrect()} is.
	 */
	@Column(name = "exercises_counted")
	private Integer exercisesCounted;
	
	@Override
	public Integer getId() {
		return id;
	}
	
	@Override
	public void setId(Integer id) {
		this.id = id;
	}
	
	public User getUser() {
		return user;
	}
	
	public void setUser(User user) {
		this.user = user;
	}
	
	public Course getCourse() {
		return course;
	}
	
	public void setCourse(Course course) {
		this.course = course;
	}
	
	public Date getDateEnrolled() {
		return dateEnrolled;
	}
	
	public void setDateEnrolled(Date dateEnrolled) {
		this.dateEnrolled = dateEnrolled;
	}
	
	public Date getDateCompleted() {
		return dateCompleted;
	}
	
	public void setDateCompleted(Date dateCompleted) {
		this.dateCompleted = dateCompleted;
	}
	
	/**
	 * @return whether the student has opened no module since enrolling or since the course was last
	 *         reset, and has not completed the course
	 */
	public boolean isNotStarted() {
		return dateCompleted == null && lastAccessedModule == null;
	}
	
	public Date getDateLastAccessed() {
		return dateLastAccessed;
	}
	
	public void setDateLastAccessed(Date dateLastAccessed) {
		this.dateLastAccessed = dateLastAccessed;
	}
	
	public CourseModule getLastAccessedModule() {
		return lastAccessedModule;
	}
	
	public void setLastAccessedModule(CourseModule lastAccessedModule) {
		this.lastAccessedModule = lastAccessedModule;
	}
	
	public Integer getProgressPercentage() {
		return progressPercentage;
	}
	
	public void setProgressPercentage(Integer progressPercentage) {
		this.progressPercentage = progressPercentage;
	}
	
	public User getAssignedBy() {
		return assignedBy;
	}
	
	public void setAssignedBy(User assignedBy) {
		this.assignedBy = assignedBy;
	}
	
	public LocalDate getDateDue() {
		return dateDue;
	}
	
	/**
	 * @return whether the course was not completed by its due date, which is due through the end of
	 *         that day in the server's time zone, so that every client tells the same
	 */
	public boolean isOverdue() {
		return dateCompleted == null && dateDue != null && dateDue.isBefore(LocalDate.now());
	}
	
	public void setDateDue(LocalDate dateDue) {
		this.dateDue = dateDue;
	}
	
	public Date getDateAssigned() {
		return dateAssigned;
	}
	
	public void setDateAssigned(Date dateAssigned) {
		this.dateAssigned = dateAssigned;
	}
	
	public Boolean getTest() {
		return test;
	}
	
	public void setTest(Boolean test) {
		this.test = test;
	}
	
	public Integer getScore() {
		return score;
	}
	
	public void setScore(Integer score) {
		this.score = score;
	}
	
	public Integer getExercisesCorrect() {
		return exercisesCorrect;
	}
	
	public void setExercisesCorrect(Integer exercisesCorrect) {
		this.exercisesCorrect = exercisesCorrect;
	}
	
	public Integer getExercisesCounted() {
		return exercisesCounted;
	}
	
	public void setExercisesCounted(Integer exercisesCounted) {
		this.exercisesCounted = exercisesCounted;
	}
	
	public Integer getPassMark() {
		return passMark;
	}
	
	public void setPassMark(Integer passMark) {
		this.passMark = passMark;
	}
	
	public Boolean getPassed() {
		return passed;
	}
	
	public void setPassed(Boolean passed) {
		this.passed = passed;
	}
}
