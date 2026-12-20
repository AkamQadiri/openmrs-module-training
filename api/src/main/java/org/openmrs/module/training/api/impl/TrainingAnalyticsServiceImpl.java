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
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.ToIntFunction;
import java.util.stream.Collectors;

import org.apache.commons.lang3.StringUtils;
import org.openmrs.User;
import org.openmrs.api.impl.BaseOpenmrsService;
import org.openmrs.module.training.api.TrainingAnalyticsService;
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
import org.openmrs.module.training.model.Exercise;
import org.openmrs.module.training.model.ExerciseAttempt;
import org.openmrs.module.training.model.ModuleProgress;
import org.openmrs.module.training.model.UserAnalytics;
import org.openmrs.module.training.model.UserAnalytics.CourseDetail;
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
	public CourseAnalytics getCourseAnalytics(Course course) {
		List<CourseEnrollment> enrollments = enrollmentDao.getCourseEnrollments(null, course);
		List<CourseEnrollment> completed = enrollments.stream().filter(e -> e.getDateCompleted() != null)
		        .collect(Collectors.toList());
		
		Map<CourseModule, List<ModuleProgress>> progressByModule = enrollmentDao.getModuleProgressInCourse(course).stream()
		        .collect(Collectors.groupingBy(ModuleProgress::getCourseModule));
		// An exercise can be in several courses, and its attempts in other courses don't count here.
		List<ExerciseAttempt> gradedAttempts = exerciseDao.getExerciseAttemptsInCourse(course).stream()
		        .filter(a -> a.getCorrect() != null).collect(Collectors.toList());
		Map<Exercise, List<ExerciseAttempt>> gradedAttemptsByExercise = gradedAttempts.stream()
		        .collect(Collectors.groupingBy(ExerciseAttempt::getExercise));
		List<CourseModule> modules = courseDao.getCourseModulesByCourse(course);
		List<ModuleStatistics> moduleStatistics = new ArrayList<>();
		for (CourseModule module : modules) {
			moduleStatistics.add(getModuleStatistics(module, progressByModule.getOrDefault(module, Collections.emptyList()),
			    gradedAttemptsByExercise.getOrDefault(module.getExercise(), Collections.emptyList())));
		}
		CourseAnalytics analytics = new CourseAnalytics(enrollments.size(), completed.size(), moduleStatistics,
		        getFeedbackSummary(course));
		
		analytics.setNotStartedEnrollments(enrollments.stream().filter(CourseEnrollment::isNotStarted).count());
		
		Date now = new Date();
		analytics.setAssignedEnrollments(enrollments.stream().filter(e -> e.getAssignedBy() != null).count());
		analytics.setOverdueEnrollments(enrollments.stream()
		        .filter(e -> e.getDateDue() != null && e.getDateCompleted() == null && e.getDateDue().before(now)).count());
		Map<CourseEnrollment, List<ExerciseAttempt>> attemptsByEnrollment = gradedAttempts.stream()
		        .collect(Collectors.groupingBy(ExerciseAttempt::getEnrollment));
		// A course without exercises gives each completed enrollment a null score.
		List<Integer> scores = completed.stream()
		        .map(e -> EnrollmentScore.of(modules, attemptsByEnrollment.getOrDefault(e, Collections.emptyList())))
		        .collect(Collectors.toList());
		scores.stream().filter(Objects::nonNull).mapToInt(Integer::intValue).average().ifPresent(analytics::setAverageScore);
		Integer passMark = course.getPassMark();
		analytics.setPassMark(passMark);
		if (passMark != null) {
			analytics.setPassedEnrollments(scores.stream().filter(score -> EnrollmentScore.passed(score, passMark)).count());
		}
		return analytics;
	}
	
	/**
	 * Counts the students who started and completed the module and, for an exercise, describes how the
	 * students who answered it did. The answer statistics are left out of an exercise nobody answered,
	 * where they have no value.
	 */
	private static ModuleStatistics getModuleStatistics(CourseModule module, List<ModuleProgress> progress,
	        List<ExerciseAttempt> gradedAttempts) {
		boolean isLesson = module.getModuleType() == CourseModuleType.LESSON;
		ModuleStatistics statistics = new ModuleStatistics(module.getUuid(), module.getModuleType(), module.getRequired(),
		        isLesson ? module.getLesson().getName() : module.getExercise().getName(), progress.size(),
		        progress.stream().filter(ModuleProgress::getCompleted).count());
		if (isLesson) {
			return statistics;
		}
		
		statistics.setExerciseType(module.getExercise().getExerciseType());
		// Starting an attempt starts the module first. Leaving out the attempts from before leaves out those made
		// in an earlier module with the exercise, which was taken out of the course.
		Map<CourseEnrollment, Date> dateStarted = progress.stream()
		        .collect(Collectors.toMap(ModuleProgress::getEnrollment, ModuleProgress::getDateStarted));
		List<ExerciseAttempt> attempts = gradedAttempts.stream().filter(a -> dateStarted.containsKey(a.getEnrollment())
		        && !a.getDateStarted().before(dateStarted.get(a.getEnrollment()))).collect(Collectors.toList());
		Map<CourseEnrollment, List<ExerciseAttempt>> attemptsByStudent = attempts.stream()
		        .collect(Collectors.groupingBy(ExerciseAttempt::getEnrollment));
		statistics.setStudentsAnswered(attemptsByStudent.size());
		if (attemptsByStudent.isEmpty()) {
			return statistics;
		}
		
		List<ExerciseAttempt> firstAttempts = attemptsByStudent.values().stream().map(
		    studentAttempts -> studentAttempts.stream().min(Comparator.comparing(ExerciseAttempt::getAttemptNumber)).get())
		        .collect(Collectors.toList());
		long passedFirstTry = firstAttempts.stream().filter(ExerciseAttempt::getCorrect).count();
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
		statistics.setAnswerDistribution(AnswerDistribution.of(module.getExercise(), firstAttempts));
		return statistics;
	}
	
	/**
	 * Answers after the first correct one are practice, which would otherwise make the exercise look
	 * harder than it is.
	 * 
	 * @return the attempts up to and including the first correct one, or all of them if none was
	 *         correct
	 */
	private static long countAttemptsUntilPassed(List<ExerciseAttempt> studentAttempts) {
		List<ExerciseAttempt> inOrder = studentAttempts.stream()
		        .sorted(Comparator.comparing(ExerciseAttempt::getAttemptNumber)).collect(Collectors.toList());
		for (int i = 0; i < inOrder.size(); i++) {
			if (Boolean.TRUE.equals(inOrder.get(i).getCorrect())) {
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
		List<CourseDetail> details = new ArrayList<>();
		for (CourseEnrollment enrollment : enrollmentDao.getCourseEnrollments(user, null)) {
			details.add(
			    new CourseDetail(enrollment, EnrollmentScore.of(courseDao.getCourseModulesByCourse(enrollment.getCourse()),
			        exerciseDao.getExerciseAttempts(enrollment, null))));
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
