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
import java.util.HashSet;
import java.util.Set;

import javax.persistence.CascadeType;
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
import javax.persistence.OneToMany;
import javax.persistence.Table;
import javax.persistence.Temporal;
import javax.persistence.TemporalType;
import javax.persistence.Version;

import org.hibernate.annotations.BatchSize;

import org.openmrs.Auditable;
import org.openmrs.BaseOpenmrsObject;
import org.openmrs.Retireable;
import org.openmrs.User;

/**
 * A task that a student answers and the module grades: a quiz question, or creating a concept or
 * form in OpenMRS.
 */
@Entity
@Table(name = "training_exercise")
@BatchSize(size = 50)
public class Exercise extends BaseOpenmrsObject implements Auditable, Retireable {
	
	private static final long serialVersionUID = 1L;
	
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "exercise_id")
	private Integer id;
	
	/**
	 * Counts the saves, so that a save made from an older version is refused rather than undoing newer
	 * ones.
	 */
	@Version
	@Column(name = "version", nullable = false)
	private Integer version;
	
	@OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, mappedBy = "exercise")
	@BatchSize(size = 50)
	private Set<ExerciseName> names = new HashSet<>();
	
	@Column(name = "exercise_type", nullable = false, length = 50)
	@Enumerated(EnumType.STRING)
	private ExerciseType exerciseType;
	
	/**
	 * JSON that matches the exercise type's
	 * {@code org/openmrs/module/training/schemas/exercise-content-*.schema.json}.
	 */
	// Without a length, core's save validation holds the column to 255 characters.
	@Column(name = "content", length = Integer.MAX_VALUE, nullable = false)
	private String content;
	
	/**
	 * The correct answer as JSON that matches the exercise type's
	 * {@code org/openmrs/module/training/schemas/exercise-validation-*.schema.json}.
	 */
	@Column(name = "validation", length = Integer.MAX_VALUE)
	private String validation;
	
	/**
	 * Messages shown after an attempt, as JSON that matches
	 * {@code org/openmrs/module/training/schemas/exercise-feedback.schema.json}: {@code {"correct":
	 * {"en": "..."}, "incorrect": {"en": "..."}}}, each keyed by language tag.
	 */
	@Column(name = "feedback", length = Integer.MAX_VALUE)
	private String feedback;
	
	@Column(name = "allow_retry", nullable = false)
	private Boolean allowRetry = true;
	
	@Column(name = "estimated_minutes")
	private Integer estimatedMinutes;
	
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "creator")
	private User creator;
	
	@Column(name = "date_created", nullable = false)
	@Temporal(TemporalType.TIMESTAMP)
	private Date dateCreated;
	
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "changed_by")
	private User changedBy;
	
	@Column(name = "date_changed")
	@Temporal(TemporalType.TIMESTAMP)
	private Date dateChanged;
	
	@Column(name = "retired", nullable = false)
	private Boolean retired = Boolean.FALSE;
	
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "retired_by")
	private User retiredBy;
	
	@Column(name = "date_retired")
	@Temporal(TemporalType.TIMESTAMP)
	private Date dateRetired;
	
	@Column(name = "retire_reason")
	private String retireReason;
	
	/**
	 * Who last regraded the students' answers after a change to the correct answer, or null. Only the
	 * regrade writes this and its date, so that a save at the same time does not undo them.
	 */
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "regraded_by", updatable = false)
	private User regradedBy;
	
	@Column(name = "date_regraded", updatable = false)
	@Temporal(TemporalType.TIMESTAMP)
	private Date dateRegraded;
	
	@Override
	public Integer getId() {
		return id;
	}
	
	@Override
	public void setId(Integer id) {
		this.id = id;
	}
	
	public Integer getVersion() {
		return version;
	}
	
	public String getName() {
		ExerciseName name = LocalizedTextSelector.select(names, ExerciseName::getLocale);
		return name != null ? name.getName() : null;
	}
	
	public Set<ExerciseName> getNames() {
		return names;
	}
	
	public void setNames(Set<ExerciseName> names) {
		this.names = names;
	}
	
	public ExerciseType getExerciseType() {
		return exerciseType;
	}
	
	public void setExerciseType(ExerciseType exerciseType) {
		this.exerciseType = exerciseType;
	}
	
	public String getContent() {
		return content;
	}
	
	public void setContent(String content) {
		this.content = content;
	}
	
	public String getValidation() {
		return validation;
	}
	
	public void setValidation(String validation) {
		this.validation = validation;
	}
	
	public String getFeedback() {
		return feedback;
	}
	
	public void setFeedback(String feedback) {
		this.feedback = feedback;
	}
	
	public Boolean getAllowRetry() {
		return allowRetry;
	}
	
	public void setAllowRetry(Boolean allowRetry) {
		this.allowRetry = allowRetry;
	}
	
	public Integer getEstimatedMinutes() {
		return estimatedMinutes;
	}
	
	public void setEstimatedMinutes(Integer estimatedMinutes) {
		this.estimatedMinutes = estimatedMinutes;
	}
	
	@Override
	public Date getDateRetired() {
		return this.dateRetired;
	}
	
	@Override
	public String getRetireReason() {
		return this.retireReason;
	}
	
	@Override
	public User getRetiredBy() {
		return this.retiredBy;
	}
	
	@Override
	public Boolean isRetired() {
		return this.retired;
	}
	
	public Boolean getRetired() {
		return this.isRetired();
	}
	
	@Override
	public void setDateRetired(Date dateRetired) {
		this.dateRetired = dateRetired;
	}
	
	@Override
	public void setRetireReason(String retireReason) {
		this.retireReason = retireReason;
	}
	
	public User getRegradedBy() {
		return regradedBy;
	}
	
	public void setRegradedBy(User regradedBy) {
		this.regradedBy = regradedBy;
	}
	
	public Date getDateRegraded() {
		return dateRegraded;
	}
	
	public void setDateRegraded(Date dateRegraded) {
		this.dateRegraded = dateRegraded;
	}
	
	@Override
	public void setRetired(Boolean retired) {
		this.retired = retired;
	}
	
	@Override
	public void setRetiredBy(User retiredBy) {
		this.retiredBy = retiredBy;
	}
	
	@Override
	public User getChangedBy() {
		return this.changedBy;
	}
	
	@Override
	public User getCreator() {
		return this.creator;
	}
	
	@Override
	public Date getDateChanged() {
		return this.dateChanged;
	}
	
	@Override
	public Date getDateCreated() {
		return this.dateCreated;
	}
	
	@Override
	public void setChangedBy(User changedBy) {
		this.changedBy = changedBy;
	}
	
	@Override
	public void setCreator(User creator) {
		this.creator = creator;
	}
	
	@Override
	public void setDateChanged(Date dateChanged) {
		this.dateChanged = dateChanged;
	}
	
	@Override
	public void setDateCreated(Date dateCreated) {
		this.dateCreated = dateCreated;
	}
}
