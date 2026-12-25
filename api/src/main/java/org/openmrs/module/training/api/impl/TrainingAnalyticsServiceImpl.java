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

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.function.ToIntFunction;
import java.util.stream.Collectors;

import org.apache.commons.lang3.StringUtils;
import org.openmrs.User;
import org.openmrs.api.context.Context;
import org.openmrs.api.impl.BaseOpenmrsService;
import org.openmrs.module.training.api.TrainingAnalyticsService;
import org.openmrs.module.training.api.TrainingEnrollmentService;
import org.openmrs.module.training.api.dao.AttemptRecord;
import org.openmrs.module.training.api.dao.EnrollmentTotals;
import org.openmrs.module.training.api.dao.ProgressRecord;
import org.openmrs.module.training.api.dao.TrainingCourseDao;
import org.openmrs.module.training.api.dao.TrainingEnrollmentDao;
import org.openmrs.module.training.api.dao.TrainingExerciseDao;
import org.openmrs.module.training.model.Course;
import org.openmrs.module.training.model.CourseAnalytics;
import org.openmrs.module.training.model.CourseAnalytics.FeedbackSummary;
import org.openmrs.module.training.model.CourseAnalytics.ModuleStatistics;
import org.openmrs.module.training.model.CourseEnrollment;
import org.openmrs.module.training.model.CourseFeedback;
import org.openmrs.module.training.model.CourseModule;
import org.openmrs.module.training.model.CourseModuleType;
import org.openmrs.module.training.model.EvaluationResult;
import org.openmrs.module.training.model.Exercise;
import org.openmrs.module.training.model.ExerciseType;
import org.openmrs.module.training.model.UserAnalytics;
import org.openmrs.module.training.model.UserAnalytics.CourseDetail;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.JsonNode;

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
	public CourseAnalytics getCourseAnalytics(Course course) {
		EnrollmentTotals totals = enrollmentDao.getEnrollmentTotals(course, LocalDate.now());
		Map<Integer, List<ProgressRecord>> progressByModule = enrollmentDao.getProgressRecordsInCourse(course).stream()
		        .collect(Collectors.groupingBy(ProgressRecord::getCourseModuleId));
		// An exercise can be in several courses, and its attempts in other courses don't count here.
		Map<Integer, List<AttemptRecord>> attemptsByExercise = exerciseDao.getGradedAttemptRecordsInCourse(course).stream()
		        .collect(Collectors.groupingBy(AttemptRecord::getExerciseId));
		List<ModuleStatistics> moduleStatistics = new ArrayList<>();
		for (CourseModule module : courseDao.getCourseModulesByCourse(course)) {
			Exercise exercise = module.getExercise();
			moduleStatistics
			        .add(getModuleStatistics(module, progressByModule.getOrDefault(module.getId(), Collections.emptyList()),
			            exercise == null ? Collections.emptyList()
			                    : attemptsByExercise.getOrDefault(exercise.getId(), Collections.emptyList())));
		}
		CourseAnalytics analytics = new CourseAnalytics((int) totals.getTotal(), totals.getCompleted(), moduleStatistics,
		        getFeedbackSummary(course));
		analytics.setNotPassedEnrollments(totals.getNotPassed());
		analytics.setNotStartedEnrollments(totals.getNotStarted());
		analytics.setAssignedEnrollments(totals.getAssigned());
		analytics.setOverdueEnrollments(totals.getOverdue());
		analytics.setAverageScore(totals.getAverageScore());
		analytics.setPassMark(course.getPassMark());
		if (course.getPassMark() != null) {
			analytics.setPassedEnrollments(totals.getPassed());
		}
		return analytics;
	}
	
	/**
	 * Counts the students who started and completed the module and, for an exercise, describes how the
	 * students who answered it did. The answer statistics are left out of an exercise nobody answered,
	 * where they have no value.
	 */
	private static ModuleStatistics getModuleStatistics(CourseModule module, List<ProgressRecord> progress,
	        List<AttemptRecord> gradedAttempts) {
		boolean isLesson = module.getModuleType() == CourseModuleType.LESSON;
		ModuleStatistics statistics = new ModuleStatistics(module.getUuid(), module.getModuleType(), module.getRequired(),
		        isLesson ? module.getLesson().getName() : module.getExercise().getName(), progress.size(),
		        progress.stream().filter(ProgressRecord::isCompleted).count());
		if (isLesson) {
			return statistics;
		}
		
		statistics.setExerciseType(module.getExercise().getExerciseType());
		// Starting an attempt starts the module first. Leaving out the attempts from before leaves out those made
		// in an earlier module with the exercise, which was taken out of the course.
		Map<Integer, Date> dateStarted = progress.stream()
		        .collect(Collectors.toMap(ProgressRecord::getEnrollmentId, ProgressRecord::getDateStarted));
		List<AttemptRecord> attempts = gradedAttempts.stream().filter(a -> dateStarted.containsKey(a.getEnrollmentId())
		        && !a.getDateStarted().before(dateStarted.get(a.getEnrollmentId()))).collect(Collectors.toList());
		Map<Integer, List<AttemptRecord>> attemptsByStudent = attempts.stream()
		        .collect(Collectors.groupingBy(AttemptRecord::getEnrollmentId));
		statistics.setStudentsAnswered(attemptsByStudent.size());
		if (attemptsByStudent.isEmpty()) {
			return statistics;
		}
		
		List<AttemptRecord> firstAttempts = attemptsByStudent.values().stream().map(
		    studentAttempts -> studentAttempts.stream().min(Comparator.comparingInt(AttemptRecord::getAttemptNumber)).get())
		        .collect(Collectors.toList());
		long passedFirstTry = firstAttempts.stream().filter(AttemptRecord::isCorrect).count();
		statistics.setFirstTryPassRate(passedFirstTry * 100.0 / attemptsByStudent.size());
		statistics.setAverageAttempts(
		    attemptsByStudent.values().stream().mapToLong(TrainingAnalyticsServiceImpl::countAttemptsUntilPassed).sum()
		            / (double) attemptsByStudent.size());
		List<Long> times = attempts.stream().filter(attempt -> attempt.getDateCompleted() != null)
		        .map(attempt -> (attempt.getDateCompleted().getTime() - attempt.getDateStarted().getTime()) / 1000).sorted()
		        .collect(Collectors.toList());
		if (!times.isEmpty()) {
			statistics.setMedianTimeSpentMinutes(median(times) / 60);
		}
		statistics.setAnswerDistribution(AnswerDistribution.of(module.getExercise(),
		    firstAttempts.stream().map(AttemptRecord::getResponse).collect(Collectors.toList())));
		return statistics;
	}
	
	/**
	 * Answers after the first correct one are practice, which would otherwise make the exercise look
	 * harder than it is.
	 * 
	 * @return the attempts up to and including the first correct one, or all of them if none was
	 *         correct
	 */
	private static long countAttemptsUntilPassed(List<AttemptRecord> studentAttempts) {
		List<AttemptRecord> inOrder = studentAttempts.stream()
		        .sorted(Comparator.comparingInt(AttemptRecord::getAttemptNumber)).collect(Collectors.toList());
		for (int i = 0; i < inOrder.size(); i++) {
			if (inOrder.get(i).isCorrect()) {
				return i + 1;
			}
		}
		return inOrder.size();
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
	public UserAnalytics getUserAnalytics(User user) {
		EnrollmentAccess.requireSelfOrAnalyst(user);
		TrainingEnrollmentService enrollmentService = Context.getService(TrainingEnrollmentService.class);
		List<CourseDetail> details = new ArrayList<>();
		for (CourseEnrollment enrollment : enrollmentDao.getCourseEnrollments(user, null)) {
			details.add(new CourseDetail(enrollment, enrollmentService.canRetake(enrollment)));
		}
		return new UserAnalytics(details);
	}
	
	private FeedbackSummary getFeedbackSummary(Course course) {
		List<CourseFeedback> feedbackList = courseDao.getCourseFeedbacksByCourse(course);
		FeedbackSummary summary = new FeedbackSummary(feedbackList.size());
		if (feedbackList.isEmpty()) {
			return summary;
		}
		
		summary.setAverageClarityRating(average(feedbackList, CourseFeedback::getClarityRating));
		summary.setAverageDifficultyRating(average(feedbackList, CourseFeedback::getDifficultyRating));
		summary.setAverageUsefulnessRating(average(feedbackList, CourseFeedback::getUsefulnessRating));
		summary.setAverageOverallRating(average(feedbackList, CourseFeedback::getOverallRating));
		summary.setComments(feedbackList.stream().map(CourseFeedback::getComment).filter(StringUtils::isNotBlank)
		        .collect(Collectors.toList()));
		return summary;
	}
	
	private static double average(List<CourseFeedback> feedbackList, ToIntFunction<CourseFeedback> rating) {
		return feedbackList.stream().mapToInt(rating).average().orElse(0);
	}
}
