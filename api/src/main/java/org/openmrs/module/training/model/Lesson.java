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
 * Reading material in a course. Its content is a JSON array of blocks such as headings, paragraphs,
 * lists, images and videos.
 */
@Entity
@Table(name = "training_lesson")
@BatchSize(size = 50)
public class Lesson extends BaseOpenmrsObject implements Auditable, Retireable {
	
	private static final long serialVersionUID = 1L;
	
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "lesson_id")
	private Integer id;
	
	/**
	 * Counts the saves, so that a save made from an older version is refused rather than undoing newer
	 * ones.
	 */
	@Version
	@Column(name = "version", nullable = false)
	private Integer version;
	
	@OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, mappedBy = "lesson")
	@BatchSize(size = 50)
	private Set<LessonName> names = new HashSet<>();
	
	@OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, mappedBy = "lesson")
	@BatchSize(size = 50)
	private Set<LessonDescription> descriptions = new HashSet<>();
	
	/** JSON that matches {@code org/openmrs/module/training/schemas/lesson-content.schema.json}. */
	// Without a length, core's save validation holds the column to 255 characters.
	@Column(name = "content", length = Integer.MAX_VALUE, nullable = false)
	private String content;
	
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
		LessonName name = LocalizedTextSelector.select(names, LessonName::getLocale);
		return name != null ? name.getName() : null;
	}
	
	public Set<LessonName> getNames() {
		return names;
	}
	
	public void setNames(Set<LessonName> names) {
		this.names = names;
	}
	
	public String getDescription() {
		LessonDescription description = LocalizedTextSelector.select(descriptions, LessonDescription::getLocale);
		return description != null ? description.getDescription() : null;
	}
	
	public Set<LessonDescription> getDescriptions() {
		return descriptions;
	}
	
	public void setDescriptions(Set<LessonDescription> descriptions) {
		this.descriptions = descriptions;
	}
	
	public String getContent() {
		return content;
	}
	
	public void setContent(String content) {
		this.content = content;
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
