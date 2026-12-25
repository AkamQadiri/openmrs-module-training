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

import javax.persistence.Column;
import javax.persistence.Entity;
import javax.persistence.FetchType;
import javax.persistence.GeneratedValue;
import javax.persistence.GenerationType;
import javax.persistence.Id;
import javax.persistence.JoinColumn;
import javax.persistence.ManyToOne;
import javax.persistence.Table;
import javax.persistence.Temporal;
import javax.persistence.TemporalType;

import org.openmrs.BaseChangeableOpenmrsData;
import org.openmrs.User;

/**
 * A record that a student completed a course, with the result, for a certificate. Each completion
 * of an enrollment adds one, and a reset leaves the earlier ones as they were, so that a
 * certificate already issued can still be verified by its code.
 */
@Entity
@Table(name = "training_completion")
public class CourseCompletion extends BaseChangeableOpenmrsData {
	
	private static final long serialVersionUID = 1L;
	
	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	@Column(name = "completion_id")
	private Integer id;
	
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "course_enrollment_id", nullable = false)
	private CourseEnrollment enrollment;
	
	@Column(name = "date_completed", nullable = false)
	@Temporal(TemporalType.TIMESTAMP)
	private Date dateCompleted;
	
	/**
	 * As {@link CourseEnrollment#getScore()} gave it when the course was completed or last regraded.
	 */
	@Column(name = "score")
	private Integer score;
	
	@Column(name = "pass_mark")
	private Integer passMark;
	
	@Column(name = "passed")
	private Boolean passed;
	
	/** Uppercase, from an alphabet without characters that are easy to mistake for one another. */
	@Column(name = "verification_code", nullable = false, unique = true, length = 10)
	private String verificationCode;
	
	/**
	 * The last day the certificate is valid, in the server's time zone, or null if it does not expire.
	 */
	@Column(name = "date_expires")
	private LocalDate dateExpires;
	
	/** When a manager revoked the certificate, or null. */
	@Column(name = "date_revoked")
	@Temporal(TemporalType.TIMESTAMP)
	private Date dateRevoked;
	
	@ManyToOne(fetch = FetchType.LAZY)
	@JoinColumn(name = "revoked_by")
	private User revokedBy;
	
	@Column(name = "revoke_reason", length = 255)
	private String revokeReason;
	
	@Override
	public Integer getId() {
		return id;
	}
	
	@Override
	public void setId(Integer id) {
		this.id = id;
	}
	
	public CourseEnrollment getEnrollment() {
		return enrollment;
	}
	
	public void setEnrollment(CourseEnrollment enrollment) {
		this.enrollment = enrollment;
	}
	
	/**
	 * @return the enrollment's student
	 */
	public User getUser() {
		return enrollment.getUser();
	}
	
	/**
	 * @return the enrollment's course
	 */
	public Course getCourse() {
		return enrollment.getCourse();
	}
	
	public Date getDateCompleted() {
		return dateCompleted;
	}
	
	public void setDateCompleted(Date dateCompleted) {
		this.dateCompleted = dateCompleted;
	}
	
	public Integer getScore() {
		return score;
	}
	
	public void setScore(Integer score) {
		this.score = score;
	}
	
	public Integer getPassMark() {
		return passMark;
	}
	
	public void setPassMark(Integer passMark) {
		this.passMark = passMark;
	}
	
	public Boolean getPassed() {
		return passed;
	}
	
	public void setPassed(Boolean passed) {
		this.passed = passed;
	}
	
	public String getVerificationCode() {
		return verificationCode;
	}
	
	public void setVerificationCode(String verificationCode) {
		this.verificationCode = verificationCode;
	}
	
	public LocalDate getDateExpires() {
		return dateExpires;
	}
	
	public void setDateExpires(LocalDate dateExpires) {
		this.dateExpires = dateExpires;
	}
	
	public Date getDateRevoked() {
		return dateRevoked;
	}
	
	public void setDateRevoked(Date dateRevoked) {
		this.dateRevoked = dateRevoked;
	}
	
	public User getRevokedBy() {
		return revokedBy;
	}
	
	public void setRevokedBy(User revokedBy) {
		this.revokedBy = revokedBy;
	}
	
	public String getRevokeReason() {
		return revokeReason;
	}
	
	public void setRevokeReason(String revokeReason) {
		this.revokeReason = revokeReason;
	}
	
	/**
	 * @return where the certificate stands today
	 */
	public CertificateStatus getStatus() {
		if (Boolean.FALSE.equals(passed)) {
			return CertificateStatus.NOT_PASSED;
		}
		if (dateRevoked != null) {
			return CertificateStatus.REVOKED;
		}
		return dateExpires != null && dateExpires.isBefore(LocalDate.now()) ? CertificateStatus.EXPIRED
		        : CertificateStatus.VALID;
	}
}
