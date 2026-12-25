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
import javax.persistence.EnumType;
import javax.persistence.Enumerated;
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
 * A student's try at an exercise within an enrollment, with the response and its grade.
 */
@Entity
@Table(name = "training_exercise_attempt", uniqueConstraints = @UniqueConstraint(columnNames = { "course_enrollment_id",
        "exercise_id", "attempt_number" }))
public class ExerciseAttempt extends BaseChangeableOpenmrsData {
	
	private static final long serialVersionUID = 1L;
	
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "exercise_attempt_id")
	private Integer id;
	
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "exercise_id", nullable = false)
	private Exercise exercise;
	
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "course_enrollment_id", nullable = false)
	private CourseEnrollment enrollment;
	
	@Column(name = "attempt_number", nullable = false)
	private Integer attemptNumber;
	
	/**
	 * JSON that matches the exercise type's
	 * {@code org/openmrs/module/training/schemas/exercise-attempt-response-*.schema.json}. While the
	 * attempt is in progress, it is the unfinished answer, which need not match.
	 */
	// Without a length, core's save validation holds the column to 255 characters.
	@Column(name = "response", length = Integer.MAX_VALUE)
	private String response;
	
	@Column(name = "correct")
	private Boolean correct;
	
	/**
	 * What the grading found, as the JSON of an {@link EvaluationResult}; null until the attempt is
	 * graded.
	 */
	@Column(name = "evaluation", length = Integer.MAX_VALUE)
	private String evaluation;
	
	/**
	 * The uuid of the concept or form that a graded concept or form creation attempt was graded
	 * against, which the response also gives; kept apart so that the student's concepts and forms can
	 * be found without reading every response.
	 */
	@Column(name = "metadata_uuid", length = 38)
	private String metadataUuid;
	
	@Column(name = "date_started", nullable = false)
	@Temporal(TemporalType.TIMESTAMP)
	private Date dateStarted;
	
	@Column(name = "date_completed")
	@Temporal(TemporalType.TIMESTAMP)
	private Date dateCompleted;
	
	@Column(name = "status", nullable = false, length = 20)
	@Enumerated(EnumType.STRING)
	private ExerciseAttemptStatus status;
	
	@Override
	public Integer getId() {
		return id;
	}
	
	@Override
	public void setId(Integer id) {
		this.id = id;
	}
	
	public Exercise getExercise() {
		return exercise;
	}
	
	public void setExercise(Exercise exercise) {
		this.exercise = exercise;
	}
	
	public CourseEnrollment getEnrollment() {
		return enrollment;
	}
	
	public void setEnrollment(CourseEnrollment enrollment) {
		this.enrollment = enrollment;
	}
	
	public Integer getAttemptNumber() {
		return attemptNumber;
	}
	
	public void setAttemptNumber(Integer attemptNumber) {
		this.attemptNumber = attemptNumber;
	}
	
	public String getResponse() {
		return response;
	}
	
	public void setResponse(String response) {
		this.response = response;
	}
	
	public String getMetadataUuid() {
		return metadataUuid;
	}
	
	public void setMetadataUuid(String metadataUuid) {
		this.metadataUuid = metadataUuid;
	}
	
	public String getEvaluation() {
		return evaluation;
	}
	
	public void setEvaluation(String evaluation) {
		this.evaluation = evaluation;
	}
	
	public Boolean getCorrect() {
		return correct;
	}
	
	public void setCorrect(Boolean correct) {
		this.correct = correct;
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
	
	public ExerciseAttemptStatus getStatus() {
		return status;
	}
	
	public void setStatus(ExerciseAttemptStatus status) {
		this.status = status;
	}
}
