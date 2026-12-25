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

import java.time.LocalDate;

import org.openmrs.Location;
import org.openmrs.Role;
import org.openmrs.module.training.model.Course;

/**
 * The filters that the report of assigned training and its counts by status share; each criterion
 * left null matches every enrollment.
 */
public class AssignedEnrollmentCriteria {
	
	private Course course;
	
	private Role role;
	
	private String query;
	
	private Location location;
	
	private boolean completedLate;
	
	private LocalDate completedFrom;
	
	private LocalDate completedTo;
	
	/**
	 * @return the course, any revision of which matches
	 */
	public Course getCourse() {
		return course;
	}
	
	public void setCourse(Course course) {
		this.course = course;
	}
	
	/**
	 * @return a role the student has
	 */
	public Role getRole() {
		return role;
	}
	
	public void setRole(Role role) {
		this.role = role;
	}
	
	/**
	 * @return words that must each be in the student's username or in a given, middle or family name of
	 *         the student, ignoring case
	 */
	public String getQuery() {
		return query;
	}
	
	public void setQuery(String query) {
		this.query = query;
	}
	
	/**
	 * @return the student's default location, or one above it
	 */
	public Location getLocation() {
		return location;
	}
	
	public void setLocation(Location location) {
		this.location = location;
	}
	
	/**
	 * @return whether to match only the enrollments completed after they were due
	 */
	public boolean isCompletedLate() {
		return completedLate;
	}
	
	public void setCompletedLate(boolean completedLate) {
		this.completedLate = completedLate;
	}
	
	/**
	 * @return the first day, in the server's time zone, of the days the course was completed on
	 */
	public LocalDate getCompletedFrom() {
		return completedFrom;
	}
	
	public void setCompletedFrom(LocalDate completedFrom) {
		this.completedFrom = completedFrom;
	}
	
	/**
	 * @return the last day, in the server's time zone, of the days the course was completed on
	 */
	public LocalDate getCompletedTo() {
		return completedTo;
	}
	
	public void setCompletedTo(LocalDate completedTo) {
		this.completedTo = completedTo;
	}
}
