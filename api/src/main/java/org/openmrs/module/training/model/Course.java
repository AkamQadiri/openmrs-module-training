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
import java.util.Locale;
import java.util.Set;

import javax.persistence.CascadeType;
import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.FetchType;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.JoinColumn;
import javax.persistence.JoinTable;
import javax.persistence.ManyToMany;
import javax.persistence.ManyToOne;
import javax.persistence.OneToMany;
import javax.persistence.Table;
import javax.persistence.Temporal;
import javax.persistence.TemporalType;
import javax.persistence.Version;

import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.OptimisticLock;

import org.openmrs.Auditable;
import org.openmrs.BaseOpenmrsObject;
import org.openmrs.Retireable;
import org.openmrs.User;
import org.openmrs.api.context.Context;

/**
 * A training course: an ordered list of lessons and exercises, with names and descriptions in
 * several languages. Once students are enrolled, its modules change only in a new revision, which
 * is a course of its own in the same series; students partway through finish the revision they
 * started.
 */
@Entity
@Table(name = "training_course")
@BatchSize(size = 50)
public class Course extends BaseOpenmrsObject implements Auditable, Retireable {
	
	private static final long serialVersionUID = 1L;
	
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "course_id")
	private Integer id;
	
	/**
	 * Counts the saves, so that a save made from an older version is refused rather than undoing newer
	 * ones.
	 */
	@Version
	@Column(name = "version", nullable = false)
	private Integer version;
	
	@OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, mappedBy = "course")
	@BatchSize(size = 50)
	private Set<CourseName> names = new HashSet<>();
	
	@OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, mappedBy = "course")
	@BatchSize(size = 50)
	private Set<CourseDescription> descriptions = new HashSet<>();
	
	/**
	 * Loaded for many courses at once, so that a list of courses reads their modules in a few queries.
	 */
	@OneToMany(mappedBy = "course")
	@BatchSize(size = 50)
	private Set<CourseModule> modules = new HashSet<>();
	
	@Column(name = "published", nullable = false)
	private Boolean published = false;
	
	/**
	 * The score in percent that a student needs to pass, or null if the course has none.
	 */
	@Column(name = "pass_mark")
	private Integer passMark;
	
	/** How many months a certificate is valid, or null if it does not expire. */
	@Column(name = "valid_months")
	private Integer validMonths;
	
	/** What the student learns, as JSON text by language tag, one objective a line; may be null. */
	@Column(name = "objectives", length = Integer.MAX_VALUE)
	private String objectives;
	
	/** Who the course is for, as JSON text by language tag; may be null. */
	@Column(name = "audience", length = Integer.MAX_VALUE)
	private String audience;
	
	/**
	 * Deleting a category does not count as a change to its courses, which would refuse an open
	 * editor's save.
	 */
	@ManyToMany
	@OptimisticLock(excluded = true)
	@JoinTable(name = "training_course_category_course", joinColumns = @JoinColumn(name = "course_id"), inverseJoinColumns = @JoinColumn(name = "course_category_id"))
	@BatchSize(size = 50)
	private Set<CourseCategory> categories = new HashSet<>();
	
	/** Shared by the revisions of a course: the uuid of the first one. */
	@Column(name = "series_uuid", length = 38, nullable = false, updatable = false)
	private String seriesUuid;
	
	/** The number of the revision in its series, from 1. */
	@Column(name = "revision", nullable = false, updatable = false)
	private Integer revision = 1;
	
	/**
	 * Whether the course was ever open to students. A revision that was replaces the ones before it,
	 * even if it closes again.
	 */
	@Column(name = "opened", nullable = false)
	private Boolean opened = false;
	
	/**
	 * Whether a later revision was opened, after which only the students already enrolled take this
	 * one.
	 */
	@Column(name = "superseded", nullable = false)
	private Boolean superseded = false;
	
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
		return getName(Context.getLocale());
	}
	
	public String getName(Locale locale) {
		CourseName name = LocalizedTextSelector.select(names, CourseName::getLocale, locale);
		return name != null ? name.getName() : null;
	}
	
	public Set<CourseName> getNames() {
		return names;
	}
	
	public void setNames(Set<CourseName> names) {
		this.names = names;
	}
	
	public String getDescription() {
		CourseDescription description = LocalizedTextSelector.select(descriptions, CourseDescription::getLocale);
		return description != null ? description.getDescription() : null;
	}
	
	public Set<CourseDescription> getDescriptions() {
		return descriptions;
	}
	
	public void setDescriptions(Set<CourseDescription> descriptions) {
		this.descriptions = descriptions;
	}
	
	/**
	 * @return every module of the course, voided ones too, in no order; TrainingCourseService gives
	 *         those that count, in course order
	 */
	public Set<CourseModule> getModules() {
		return modules;
	}
	
	public Boolean getPublished() {
		return published;
	}
	
	public void setPublished(Boolean published) {
		this.published = published;
	}
	
	public Integer getPassMark() {
		return passMark;
	}
	
	public void setPassMark(Integer passMark) {
		this.passMark = passMark;
	}
	
	public Integer getValidMonths() {
		return validMonths;
	}
	
	public void setValidMonths(Integer validMonths) {
		this.validMonths = validMonths;
	}
	
	public String getObjectives() {
		return objectives;
	}
	
	public void setObjectives(String objectives) {
		this.objectives = objectives;
	}
	
	public String getAudience() {
		return audience;
	}
	
	public void setAudience(String audience) {
		this.audience = audience;
	}
	
	public Set<CourseCategory> getCategories() {
		return categories;
	}
	
	public void setCategories(Set<CourseCategory> categories) {
		this.categories = categories;
	}
	
	public String getSeriesUuid() {
		return seriesUuid;
	}
	
	public void setSeriesUuid(String seriesUuid) {
		this.seriesUuid = seriesUuid;
	}
	
	public Integer getRevision() {
		return revision;
	}
	
	public void setRevision(Integer revision) {
		this.revision = revision;
	}
	
	public Boolean getOpened() {
		return opened;
	}
	
	public void setOpened(Boolean opened) {
		this.opened = opened;
	}
	
	public Boolean getSuperseded() {
		return superseded;
	}
	
	public void setSuperseded(Boolean superseded) {
		this.superseded = superseded;
	}
	
	/**
	 * @return whether students can enroll in the course and be assigned it
	 */
	public boolean isOpen() {
		return Boolean.TRUE.equals(published) && !Boolean.TRUE.equals(retired) && !Boolean.TRUE.equals(superseded);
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
