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

import org.openmrs.User;

/**
 * A concept or form that a student created in a concept or form creation exercise.
 */
public class StudentMetadata {
	
	/**
	 * The kinds of metadata that exercises have students create.
	 */
	public enum Type {
		CONCEPT,
		FORM
	}
	
	private final Type type;
	
	private final String uuid;
	
	private final String name;
	
	private final boolean retired;
	
	private final String studentName;
	
	private final String exerciseName;
	
	private final String courseName;
	
	private final Date dateSubmitted;
	
	public StudentMetadata(Type type, String uuid, String name, boolean retired, ExerciseAttempt attempt) {
		this.type = type;
		this.uuid = uuid;
		this.name = name;
		this.retired = retired;
		User student = attempt.getEnrollment().getUser();
		this.studentName = student.getPersonName() != null ? student.getPersonName().getFullName() : student.getUsername();
		this.exerciseName = attempt.getExercise().getName();
		this.courseName = attempt.getEnrollment().getCourse().getName();
		this.dateSubmitted = attempt.getDateCompleted();
	}
	
	public Type getType() {
		return type;
	}
	
	public String getUuid() {
		return uuid;
	}
	
	public String getName() {
		return name;
	}
	
	public boolean isRetired() {
		return retired;
	}
	
	public String getStudentName() {
		return studentName;
	}
	
	public String getExerciseName() {
		return exerciseName;
	}
	
	public String getCourseName() {
		return courseName;
	}
	
	/**
	 * @return when the student last submitted the concept or form in an attempt
	 */
	public Date getDateSubmitted() {
		return dateSubmitted;
	}
}
