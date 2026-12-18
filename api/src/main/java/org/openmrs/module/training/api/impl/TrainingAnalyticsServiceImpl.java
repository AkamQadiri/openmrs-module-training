/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.training.api.impl;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.apache.commons.lang3.StringUtils;
import org.openmrs.User;
import org.openmrs.api.impl.BaseOpenmrsService;
import org.openmrs.module.training.api.TrainingAnalyticsService;
import org.openmrs.module.training.api.dao.TrainingCourseDao;
import org.openmrs.module.training.api.dao.TrainingEnrollmentDao;
import org.openmrs.module.training.api.dao.TrainingExerciseDao;
import org.openmrs.module.training.model.Course;
import org.openmrs.module.training.model.CourseEnrollment;
import org.openmrs.module.training.model.CourseFeedback;
import org.openmrs.module.training.model.CourseModule;
import org.openmrs.module.training.model.CourseModuleType;
import org.openmrs.module.training.model.Exercise;
import org.openmrs.module.training.model.ExerciseAttempt;
import org.springframework.transaction.annotation.Transactional;

/**
 * Default implementation of {@link TrainingAnalyticsService}.
 */
@Transactional(readOnly = true)
public class TrainingAnalyticsServiceImpl extends BaseOpenmrsService implements TrainingAnalyticsService {
	
	private TrainingCourseDao courseDao;
	
	private TrainingEnrollmentDao enrollmentDao;
	
	private TrainingExerciseDao exerciseDao;
	
	public void setCourseDao(TrainingCourseDao courseDao) {
		this.courseDao = courseDao;
	}
	
	public void setEnrollmentDao(TrainingEnrollmentDao enrollmentDao) {
		this.enrollmentDao = enrollmentDao;
	}
	
	public void setExerciseDao(TrainingExerciseDao exerciseDao) {
		this.exerciseDao = exerciseDao;
	}
	
	@Override
	public Map<String, Object> getCourseAnalytics(Course course) {
		List<CourseEnrollment> enrollments = enrollmentDao.getCourseEnrollments(null, course);
		long completed = enrollments.stream().filter(e -> e.getCompletedAt() != null).count();
		
		Map<String, Object> analytics = new HashMap<>();
		analytics.put("totalEnrollments", enrollments.size());
		analytics.put("activeEnrollments", enrollments.size() - completed);
		analytics.put("completedEnrollments", completed);
		analytics.put("averageProgress",
		    enrollments.stream().mapToInt(CourseEnrollment::getProgressPercentage).average().orElse(0));
		analytics.put("completionRate", enrollments.isEmpty() ? 0 : completed * 100.0 / enrollments.size());
		
		List<Map<String, Object>> exerciseStatistics = new ArrayList<>();
		for (CourseModule module : courseDao.getCourseModulesByCourse(course)) {
			if (module.getModuleType() == CourseModuleType.EXERCISE) {
				Exercise exercise = module.getExercise();
				exerciseStatistics
				        .add(getAttemptStatistics(exercise, exerciseDao.getExerciseAttemptsInCourse(course, exercise)));
			}
		}
		analytics.put("exerciseStatistics", exerciseStatistics);
		analytics.put("feedbackSummary", getFeedbackSummary(course));
		return analytics;
	}
	
	private static Map<String, Object> getAttemptStatistics(Exercise exercise, List<ExerciseAttempt> attempts) {
		List<ExerciseAttempt> evaluatedAttempts = attempts.stream().filter(a -> a.getCorrect() != null)
		        .collect(Collectors.toList());
		long correctAttempts = evaluatedAttempts.stream().filter(ExerciseAttempt::getCorrect).count();
		Map<User, Long> attemptsPerUser = evaluatedAttempts.stream()
		        .collect(Collectors.groupingBy(a -> a.getEnrollment().getUser(), Collectors.counting()));
		double averageSeconds = evaluatedAttempts.stream().filter(a -> a.getTimeSpentSeconds() != null)
		        .mapToLong(ExerciseAttempt::getTimeSpentSeconds).average().orElse(0);
		
		Map<String, Object> analytics = new HashMap<>();
		analytics.put("exerciseName", exercise.getName());
		analytics.put("exerciseType", exercise.getExerciseType());
		analytics.put("totalAttempts", evaluatedAttempts.size());
		analytics.put("uniqueUsers", attemptsPerUser.size());
		analytics.put("successRate", evaluatedAttempts.isEmpty() ? 0 : correctAttempts * 100.0 / evaluatedAttempts.size());
		analytics.put("averageAttemptsPerUser",
		    attemptsPerUser.values().stream().mapToLong(Long::longValue).average().orElse(0));
		analytics.put("averageTimeSpentMinutes", averageSeconds / 60);
		return analytics;
	}
	
	@Override
	public Map<String, Object> getUserAnalytics(User user) {
		EnrollmentAccess.requireSelfOrAnalyst(user);
		List<CourseEnrollment> enrollments = enrollmentDao.getCourseEnrollments(user, null);
		long completed = enrollments.stream().filter(e -> e.getCompletedAt() != null).count();
		
		List<Map<String, Object>> courseDetails = new ArrayList<>();
		for (CourseEnrollment enrollment : enrollments) {
			Map<String, Object> detail = new HashMap<>();
			detail.put("courseUuid", enrollment.getCourse().getUuid());
			detail.put("courseName", enrollment.getCourse().getName());
			detail.put("enrolledAt", enrollment.getEnrolledAt());
			detail.put("completedAt", enrollment.getCompletedAt());
			detail.put("lastAccessedAt", enrollment.getLastAccessedAt());
			detail.put("progressPercentage", enrollment.getProgressPercentage());
			courseDetails.add(detail);
		}
		
		Map<String, Object> analytics = new HashMap<>();
		analytics.put("totalCoursesEnrolled", enrollments.size());
		analytics.put("coursesCompleted", completed);
		analytics.put("coursesInProgress", enrollments.size() - completed);
		analytics.put("overallProgress",
		    enrollments.stream().mapToInt(CourseEnrollment::getProgressPercentage).average().orElse(0));
		analytics.put("courseDetails", courseDetails);
		return analytics;
	}
	
	private Map<String, Object> getFeedbackSummary(Course course) {
		List<CourseFeedback> feedbackList = courseDao.getCourseFeedbacksByCourse(course);
		Map<String, Object> summary = new HashMap<>();
		summary.put("totalResponses", feedbackList.size());
		if (feedbackList.isEmpty()) {
			return summary;
		}
		
		summary.put("averageClarityRating",
		    feedbackList.stream().mapToInt(CourseFeedback::getClarityRating).average().orElse(0));
		summary.put("averageDifficultyRating",
		    feedbackList.stream().mapToInt(CourseFeedback::getDifficultyRating).average().orElse(0));
		summary.put("averageUsefulnessRating",
		    feedbackList.stream().mapToInt(CourseFeedback::getUsefulnessRating).average().orElse(0));
		summary.put("averageOverallRating",
		    feedbackList.stream().mapToInt(CourseFeedback::getOverallRating).average().orElse(0));
		summary.put("comments", feedbackList.stream().map(CourseFeedback::getComment).filter(StringUtils::isNotBlank)
		        .collect(Collectors.toList()));
		return summary;
	}
}
