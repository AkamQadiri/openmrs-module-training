/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.training.api.dao;

import java.util.Date;

/**
 * A student's progress in a module, without the entities it refers to, for analytics over many
 * students.
 */
public class ProgressRecord {
	
	private final Integer enrollmentId;
	
	private final Integer courseModuleId;
	
	private final boolean completed;
	
	private final Date dateStarted;
	
	public ProgressRecord(Integer enrollmentId, Integer courseModuleId, Boolean completed, Date dateStarted) {
		this.enrollmentId = enrollmentId;
		this.courseModuleId = courseModuleId;
		this.completed = Boolean.TRUE.equals(completed);
		this.dateStarted = dateStarted;
	}
	
	public Integer getEnrollmentId() {
		return enrollmentId;
	}
	
	public Integer getCourseModuleId() {
		return courseModuleId;
	}
	
	public boolean isCompleted() {
		return completed;
	}
	
	public Date getDateStarted() {
		return dateStarted;
	}
}
