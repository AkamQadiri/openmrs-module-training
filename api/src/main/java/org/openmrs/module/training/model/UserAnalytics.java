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
import java.util.List;

/**
 * A user's progress in the courses they are enrolled in.
 */
public class UserAnalytics {
	
	private final List<CourseDetail> courseDetails;
	
	public UserAnalytics(List<CourseDetail> courseDetails) {
		this.courseDetails = courseDetails;
	}
	
	public int getTotalCoursesEnrolled() {
		return courseDetails.size();
	}
	
	/**
	 * @return the courses the user has completed, without those they did {@link #getCoursesNotPassed()
	 *         not pass}
	 */
	public long getCoursesCompleted() {
		return courseDetails.stream().filter(detail -> detail.getDateCompleted() != null).count() - getCoursesNotPassed();
	}
	
	/**
	 * @return the courses the user has completed below the pass mark or whose certificate was revoked
	 */
	public long getCoursesNotPassed() {
		return courseDetails.stream().filter(detail -> Boolean.FALSE.equals(detail.getPassed()) || detail.isRevoked())
		        .count();
	}
	
	/**
	 * @return the courses the user has opened a module of, without completing them
	 */
	public long getCoursesInProgress() {
		return courseDetails.stream().filter(detail -> detail.getDateCompleted() == null && !detail.notStarted).count();
	}
	
	/**
	 * @return the user's progress in each course, newest enrollment first
	 */
	public List<CourseDetail> getCourseDetails() {
		return courseDetails;
	}
	
	/**
	 * The user's progress in one course.
	 */
	public static class CourseDetail {
		
		private final String enrollmentUuid;
		
		private final String courseUuid;
		
		private final String courseName;
		
		private final Date dateEnrolled;
		
		private final Date dateCompleted;
		
		private final Date dateLastAccessed;
		
		private final Integer progressPercentage;
		
		private final boolean notStarted;
		
		private final boolean assigned;
		
		private final LocalDate dateDue;
		
		private final boolean overdue;
		
		private final boolean test;
		
		private final Integer score;
		
		private final Boolean passed;
		
		private final boolean completedLate;
		
		private final LocalDate dateExpires;
		
		private final boolean revoked;
		
		private final boolean canRetake;
		
		public CourseDetail(CourseEnrollment enrollment, boolean canRetake) {
			this.enrollmentUuid = enrollment.getUuid();
			this.courseUuid = enrollment.getCourse().getUuid();
			this.courseName = enrollment.getCourse().getName();
			this.dateEnrolled = enrollment.getDateEnrolled();
			this.dateCompleted = enrollment.getDateCompleted();
			this.dateLastAccessed = enrollment.getDateLastAccessed();
			this.progressPercentage = enrollment.getProgressPercentage();
			this.notStarted = enrollment.isNotStarted();
			this.assigned = enrollment.getAssignedBy() != null;
			this.dateDue = enrollment.getDateDue();
			this.overdue = enrollment.isOverdue();
			this.test = Boolean.TRUE.equals(enrollment.getTest());
			this.score = enrollment.getScore();
			this.passed = enrollment.getPassed();
			this.completedLate = enrollment.isCompletedLate();
			this.dateExpires = enrollment.getDateExpires();
			this.revoked = Boolean.TRUE.equals(enrollment.getRevoked());
			this.canRetake = canRetake;
		}
		
		public String getCourseUuid() {
			return courseUuid;
		}
		
		public String getCourseName() {
			return courseName;
		}
		
		public Date getDateEnrolled() {
			return dateEnrolled;
		}
		
		/**
		 * @return when the user completed the course, or null if they have not yet
		 */
		public Date getDateCompleted() {
			return dateCompleted;
		}
		
		public Date getDateLastAccessed() {
			return dateLastAccessed;
		}
		
		public Integer getProgressPercentage() {
			return progressPercentage;
		}
		
		public String getEnrollmentUuid() {
			return enrollmentUuid;
		}
		
		/**
		 * @return whether a course manager assigned the course to the user
		 */
		public boolean isAssigned() {
			return assigned;
		}
		
		/**
		 * @return when the assigned course is due, or null if it has no due date
		 */
		public LocalDate getDateDue() {
			return dateDue;
		}
		
		/**
		 * @see CourseEnrollment#isOverdue()
		 */
		public boolean isOverdue() {
			return overdue;
		}
		
		/**
		 * @return whether the user enrolled to try out an unpublished course
		 */
		public boolean isTest() {
			return test;
		}
		
		/**
		 * @return the user's score in percent, kept from when they completed the course, or null before
		 *         then and if the course needs no exercises
		 */
		public Integer getScore() {
			return score;
		}
		
		/**
		 * @return whether the user passed the completed course, or null before then and if it has no pass
		 *         mark
		 */
		public Boolean getPassed() {
			return passed;
		}
		
		/**
		 * @see CourseEnrollment#isCompletedLate()
		 */
		public boolean isCompletedLate() {
			return completedLate;
		}
		
		/**
		 * @return through which day the certificate is valid, or null without one or if it does not expire
		 */
		public LocalDate getDateExpires() {
			return dateExpires;
		}
		
		/**
		 * @return whether the certificate was revoked
		 */
		public boolean isRevoked() {
			return revoked;
		}
		
		/**
		 * @return whether the user can take the course again to get a new certificate
		 */
		public boolean isCanRetake() {
			return canRetake;
		}
	}
}
