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

/**
 * The progress of an enrollment in one course module: when the student started it and whether they
 * completed it.
 */
@Entity
@Table(name = "training_module_progress", uniqueConstraints = @UniqueConstraint(columnNames = { "course_enrollment_id",
        "course_module_id" }))
public class ModuleProgress extends BaseChangeableOpenmrsData {
	
	private static final long serialVersionUID = 1L;
	
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "module_progress_id")
	private Integer id;
	
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "course_enrollment_id", nullable = false)
	private CourseEnrollment enrollment;
	
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "course_module_id", nullable = false)
	private CourseModule courseModule;
	
	@Column(name = "completed", nullable = false)
	private Boolean completed = false;
	
	@Column(name = "date_started", nullable = false)
	@Temporal(TemporalType.TIMESTAMP)
	private Date dateStarted;
	
	@Column(name = "date_completed")
	@Temporal(TemporalType.TIMESTAMP)
	private Date dateCompleted;
	
	/**
	 * Whether the module is an exercise that counted in the result the course was last completed with,
	 * so that a regrade changes only results the exercise is part of.
	 */
	@Column(name = "counted_in_score")
	private Boolean countedInScore;
	
	@Override
	public Integer getId() {
		return id;
	}
	
	@Override
	public void setId(Integer id) {
		this.id = id;
	}
	
	public CourseEnrollment getEnrollment() {
		return enrollment;
	}
	
	public void setEnrollment(CourseEnrollment enrollment) {
		this.enrollment = enrollment;
	}
	
	public CourseModule getCourseModule() {
		return courseModule;
	}
	
	public void setCourseModule(CourseModule courseModule) {
		this.courseModule = courseModule;
	}
	
	public Boolean getCompleted() {
		return completed;
	}
	
	public void setCompleted(Boolean completed) {
		this.completed = completed;
	}
	
	public Date getDateStarted() {
		return dateStarted;
	}
	
	public void setDateStarted(Date dateStarted) {
		this.dateStarted = dateStarted;
	}
	
	public Date getDateCompleted() {
		return dateCompleted;
	}
	
	public void setDateCompleted(Date dateCompleted) {
		this.dateCompleted = dateCompleted;
	}
	
	public Boolean getCountedInScore() {
		return countedInScore;
	}
	
	public void setCountedInScore(Boolean countedInScore) {
		this.countedInScore = countedInScore;
	}
}
