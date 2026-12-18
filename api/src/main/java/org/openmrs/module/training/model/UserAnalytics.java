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
	
	public long getCoursesCompleted() {
		return courseDetails.stream().filter(detail -> detail.getDateCompleted() != null).count();
	}
	
	public long getCoursesInProgress() {
		return getTotalCoursesEnrolled() - getCoursesCompleted();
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
		
		private final String courseUuid;
		
		private final String courseName;
		
		private final Date dateEnrolled;
		
		private final Date dateCompleted;
		
		private final Date dateLastAccessed;
		
		private final Integer progressPercentage;
		
		public CourseDetail(CourseEnrollment enrollment) {
			this.courseUuid = enrollment.getCourse().getUuid();
			this.courseName = enrollment.getCourse().getName();
			this.dateEnrolled = enrollment.getDateEnrolled();
			this.dateCompleted = enrollment.getDateCompleted();
			this.dateLastAccessed = enrollment.getDateLastAccessed();
			this.progressPercentage = enrollment.getProgressPercentage();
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
	}
}
