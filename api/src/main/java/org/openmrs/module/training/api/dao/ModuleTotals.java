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

/**
 * How many students started and completed a module of a course.
 */
public class ModuleTotals {
	
	private final Integer courseModuleId;
	
	private final long started;
	
	private final long completed;
	
	public ModuleTotals(Integer courseModuleId, Long started, Long completed) {
		this.courseModuleId = courseModuleId;
		this.started = started;
		this.completed = completed;
	}
	
	public Integer getCourseModuleId() {
		return courseModuleId;
	}
	
	public long getStarted() {
		return started;
	}
	
	public long getCompleted() {
		return completed;
	}
}
