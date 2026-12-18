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
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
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
import org.openmrs.module.training.model.ModuleProgress;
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
		analytics.put("inProgressEnrollments", enrollments.size() - completed);
		analytics.put("completedEnrollments", completed);
		analytics.put("completionRate", enrollments.isEmpty() ? 0 : completed * 100.0 / enrollments.size());
		
		Map<CourseModule, List<ModuleProgress>> progressByModule = enrollmentDao.getModuleProgressInCourse(course).stream()
		        .collect(Collectors.groupingBy(ModuleProgress::getCourseModule));
		// An exercise can be in several courses, and its attempts in other courses don't count here.
		Map<Exercise, List<ExerciseAttempt>> gradedAttemptsByExercise = exerciseDao.getExerciseAttemptsInCourse(course)
		        .stream().filter(a -> a.getCorrect() != null).collect(Collectors.groupingBy(ExerciseAttempt::getExercise));
		List<Map<String, Object>> moduleStatistics = new ArrayList<>();
		for (CourseModule module : courseDao.getCourseModulesByCourse(course)) {
			moduleStatistics.add(getModuleStatistics(module, progressByModule.getOrDefault(module, Collections.emptyList()),
			    gradedAttemptsByExercise.getOrDefault(module.getExercise(), Collections.emptyList())));
		}
		analytics.put("moduleStatistics", moduleStatistics);
		analytics.put("feedbackSummary", getFeedbackSummary(course));
		return analytics;
	}
	
	/**
	 * Counts the students who started and completed the module and, for an exercise, describes how the
	 * students who answered it did. The answer statistics are left out of an exercise nobody answered,
	 * where they have no value.
	 */
	private static Map<String, Object> getModuleStatistics(CourseModule module, List<ModuleProgress> progress,
	        List<ExerciseAttempt> gradedAttempts) {
		Map<String, Object> statistics = new HashMap<>();
		statistics.put("moduleUuid", module.getUuid());
		statistics.put("moduleType", module.getModuleType());
		statistics.put("required", module.getRequired());
		statistics.put("studentsStarted", progress.size());
		statistics.put("studentsCompleted", progress.stream().filter(ModuleProgress::getCompleted).count());
		if (module.getModuleType() == CourseModuleType.LESSON) {
			statistics.put("name", module.getLesson().getName());
			return statistics;
		}
		
		Exercise exercise = module.getExercise();
		statistics.put("name", exercise.getName());
		statistics.put("exerciseType", exercise.getExerciseType());
		// Starting an attempt starts the module first. Leaving out the attempts from before leaves out those made
		// in an earlier module with the exercise, which was taken out of the course.
		// Nothing in the database keeps two requests that start a module at once from both recording it.
		Map<CourseEnrollment, Date> startedAt = progress.stream().collect(Collectors.toMap(ModuleProgress::getEnrollment,
		    ModuleProgress::getStartedAt, (first, second) -> first.before(second) ? first : second));
		List<ExerciseAttempt> attempts = gradedAttempts.stream().filter(
		    a -> startedAt.containsKey(a.getEnrollment()) && !a.getStartedAt().before(startedAt.get(a.getEnrollment())))
		        .collect(Collectors.toList());
		Map<CourseEnrollment, List<ExerciseAttempt>> attemptsByStudent = attempts.stream()
		        .collect(Collectors.groupingBy(ExerciseAttempt::getEnrollment));
		statistics.put("studentsAnswered", attemptsByStudent.size());
		if (attemptsByStudent.isEmpty()) {
			return statistics;
		}
		
		long passedFirstTry = attemptsByStudent.values().stream().filter(studentAttempts -> studentAttempts.stream()
		        .min(Comparator.comparing(ExerciseAttempt::getAttemptNumber)).map(ExerciseAttempt::getCorrect).orElse(false))
		        .count();
		statistics.put("firstTryPassRate", passedFirstTry * 100.0 / attemptsByStudent.size());
		statistics.put("averageAttempts", attempts.size() / (double) attemptsByStudent.size());
		List<Long> times = attempts.stream().map(ExerciseAttempt::getTimeSpentSeconds).filter(Objects::nonNull).sorted()
		        .collect(Collectors.toList());
		if (!times.isEmpty()) {
			statistics.put("medianTimeSpentMinutes", median(times) / 60);
		}
		return statistics;
	}
	
	/**
	 * The middle value, which one attempt left open for an hour moves less than it moves the average.
	 */
	private static double median(List<Long> sortedValues) {
		int middle = sortedValues.size() / 2;
		return sortedValues.size() % 2 == 1 ? sortedValues.get(middle)
		        : (sortedValues.get(middle - 1) + sortedValues.get(middle)) / 2.0;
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
