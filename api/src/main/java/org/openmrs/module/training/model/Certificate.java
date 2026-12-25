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

import java.time.LocalDate;
import java.util.Date;
import java.util.Locale;

/**
 * What anyone who has a certificate's verification code can learn about it, without signing in.
 */
public class Certificate {
	
	private final String studentName;
	
	private final String courseName;
	
	private final Date dateCompleted;
	
	private final LocalDate dateExpires;
	
	private final CertificateStatus status;
	
	/**
	 * @param locale the language to name the course in
	 */
	public Certificate(CourseCompletion completion, Locale locale) {
		this.studentName = completion.getUser().getPersonName().getFullName();
		this.courseName = completion.getCourse().getName(locale);
		this.dateCompleted = completion.getDateCompleted();
		this.dateExpires = completion.getDateExpires();
		this.status = completion.getStatus();
	}
	
	public String getStudentName() {
		return studentName;
	}
	
	public String getCourseName() {
		return courseName;
	}
	
	public Date getDateCompleted() {
		return dateCompleted;
	}
	
	public LocalDate getDateExpires() {
		return dateExpires;
	}
	
	public CertificateStatus getStatus() {
		return status;
	}
}
