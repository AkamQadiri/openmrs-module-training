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

import java.text.Collator;
import java.util.Comparator;

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.Table;

import org.hibernate.annotations.BatchSize;
import org.openmrs.BaseOpenmrsObject;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.api.util.TrainingJsonUtil;

/**
 * A subject that courses are grouped by in the catalog, such as Laboratory.
 */
@Entity
@Table(name = "training_course_category")
@BatchSize(size = 50)
public class CourseCategory extends BaseOpenmrsObject {
	
	private static final long serialVersionUID = 1L;
	
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "course_category_id")
	private Integer id;
	
	/** JSON text by language tag, with English. */
	@Column(name = "names", length = Integer.MAX_VALUE, nullable = false)
	private String names;
	
	@Override
	public Integer getId() {
		return id;
	}
	
	@Override
	public void setId(Integer id) {
		this.id = id;
	}
	
	/**
	 * @return the name in the user's language, or else in English
	 */
	public String getName() {
		return TrainingJsonUtil.getLocalizedText(TrainingJsonUtil.parseJsonNode(names), TrainingJsonUtil.localeKeys());
	}
	
	/**
	 * @return sorts categories by name as the user's language does
	 */
	public static Comparator<CourseCategory> byName() {
		return Comparator.comparing(CourseCategory::getName, Collator.getInstance(Context.getLocale()));
	}
	
	public String getNames() {
		return names;
	}
	
	public void setNames(String names) {
		this.names = names;
	}
}
