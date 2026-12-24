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

import java.util.List;
import java.util.stream.Collectors;

import org.openmrs.module.training.model.CourseEnrollment;

/**
 * What assigning a course to users did: the enrollments it assigned, and those that already had the
 * course assigned and kept their due date.
 */
public class CourseAssignment {
	
	private final List<CourseEnrollment> assigned;
	
	private final List<CourseEnrollment> alreadyAssigned;
	
	public CourseAssignment(List<CourseEnrollment> assigned, List<CourseEnrollment> alreadyAssigned) {
		this.assigned = assigned;
		this.alreadyAssigned = alreadyAssigned;
	}
	
	public List<CourseEnrollment> getAssigned() {
		return assigned;
	}
	
	public List<CourseEnrollment> getAlreadyAssigned() {
		return alreadyAssigned;
	}
	
	/**
	 * @return the assigned enrollments whose students had already completed the course, and have
	 *         nothing left to do in it unless it is reset
	 */
	public List<CourseEnrollment> getAlreadyCompleted() {
		return assigned.stream().filter(enrollment -> enrollment.getDateCompleted() != null).collect(Collectors.toList());
	}
}
