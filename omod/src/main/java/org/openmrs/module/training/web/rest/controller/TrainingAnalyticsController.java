/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.training.web.rest.controller;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import javax.servlet.http.HttpServletRequest;

import org.openmrs.User;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.api.AssignedEnrollmentCriteria;
import org.openmrs.module.training.api.TrainingAnalyticsService;
import org.openmrs.module.training.api.TrainingCourseService;
import org.openmrs.module.training.api.TrainingEnrollmentService;
import org.openmrs.module.training.model.Course;
import org.openmrs.module.training.model.CourseAnalytics;
import org.openmrs.module.training.model.CourseAnalytics.AnswerCount;
import org.openmrs.module.training.model.CourseAnalytics.FeedbackSummary;
import org.openmrs.module.training.model.CourseAnalytics.ModuleStatistics;
import org.openmrs.module.training.model.EnrollmentStatus;
import org.openmrs.module.training.model.UserAnalytics;
import org.openmrs.module.training.model.UserAnalytics.CourseDetail;
import org.openmrs.module.training.web.rest.resources.TrainingResources;
import org.openmrs.module.webservices.rest.SimpleObject;
import org.openmrs.module.webservices.rest.web.RestConstants;
import org.openmrs.module.webservices.rest.web.response.ObjectNotFoundException;
import org.openmrs.module.webservices.rest.web.v1_0.controller.BaseRestController;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.ResponseBody;

/**
 * Serves the computed statistics of {@link TrainingAnalyticsService}, which are not stored objects
 * and so have no resource.
 */
@Controller
@RequestMapping("/rest/" + RestConstants.VERSION_1 + "/training/analytics")
public class TrainingAnalyticsController extends BaseRestController {
	
	@RequestMapping(value = "/course/{uuid}", method = RequestMethod.GET)
	@ResponseBody
	public SimpleObject getCourseAnalytics(@PathVariable("uuid") String courseUuid) {
		Course course = Context.getService(TrainingCourseService.class).getCourseByUuid(courseUuid);
		if (course == null) {
			throw new ObjectNotFoundException();
		}
		return toSimpleObject(getAnalyticsService().getCourseAnalytics(course));
	}
	
	@RequestMapping(value = "/user/{uuid}", method = RequestMethod.GET)
	@ResponseBody
	public SimpleObject getUserAnalytics(@PathVariable("uuid") String userUuid) {
		User user = Context.getUserService().getUserByUuid(userUuid);
		if (user == null) {
			throw new ObjectNotFoundException();
		}
		return toSimpleObject(getAnalyticsService().getUserAnalytics(user));
	}
	
	/**
	 * Counts the assigned enrollments in each status, and those completed late, for a summary of the
	 * report of assigned training. Takes the report's filters but its status.
	 * 
	 * @see TrainingResources#assignedCriteria
	 */
	@RequestMapping(value = "/assigned", method = RequestMethod.GET)
	@ResponseBody
	public SimpleObject getAssignedCounts(HttpServletRequest request) {
		AssignedEnrollmentCriteria criteria = TrainingResources.assignedCriteria(request::getParameter);
		TrainingEnrollmentService enrollmentService = Context.getService(TrainingEnrollmentService.class);
		Map<EnrollmentStatus, Long> counts = new EnumMap<>(EnrollmentStatus.class);
		for (EnrollmentStatus status : EnrollmentStatus.values()) {
			counts.put(status, 0L);
		}
		long completedLate = 0;
		if (criteria != null) {
			counts.putAll(enrollmentService.getCountsOfAssignedEnrollmentsByStatus(criteria));
			criteria.setCompletedLate(true);
			completedLate = enrollmentService.getCountOfAssignedEnrollments(criteria, null);
		}
		SimpleObject object = new SimpleObject().add("completedLate", completedLate);
		counts.forEach((status, count) -> object.add(status.name(), count));
		return object;
	}
	
	private static SimpleObject toSimpleObject(CourseAnalytics analytics) {
		SimpleObject object = new SimpleObject().add("totalEnrollments", analytics.getTotalEnrollments())
		        .add("inProgressEnrollments", analytics.getInProgressEnrollments())
		        .add("notStartedEnrollments", analytics.getNotStartedEnrollments())
		        .add("completedEnrollments", analytics.getCompletedEnrollments())
		        .add("notPassedEnrollments", analytics.getNotPassedEnrollments())
		        .add("completionRate", analytics.getCompletionRate())
		        .add("assignedEnrollments", analytics.getAssignedEnrollments())
		        .add("overdueEnrollments", analytics.getOverdueEnrollments())
		        .add("moduleStatistics",
		            analytics.getModuleStatistics().stream().map(TrainingAnalyticsController::toSimpleObject)
		                    .collect(Collectors.toList()))
		        .add("feedbackSummary", toSimpleObject(analytics.getFeedbackSummary()));
		addIfNotNull(object, "averageScore", analytics.getAverageScore());
		addIfNotNull(object, "passMark", analytics.getPassMark());
		addIfNotNull(object, "passedEnrollments", analytics.getPassedEnrollments());
		return object;
	}
	
	/**
	 * Leaves out the statistics that have no value, rather than sending them as null.
	 */
	private static SimpleObject toSimpleObject(ModuleStatistics statistics) {
		SimpleObject object = new SimpleObject().add("moduleUuid", statistics.getModuleUuid())
		        .add("moduleType", statistics.getModuleType()).add("required", statistics.isRequired())
		        .add("name", statistics.getName()).add("studentsStarted", statistics.getStudentsStarted())
		        .add("studentsCompleted", statistics.getStudentsCompleted());
		addIfNotNull(object, "exerciseType", statistics.getExerciseType());
		addIfNotNull(object, "studentsAnswered", statistics.getStudentsAnswered());
		addIfNotNull(object, "firstTryPassRate", statistics.getFirstTryPassRate());
		addIfNotNull(object, "averageAttempts", statistics.getAverageAttempts());
		addIfNotNull(object, "medianTimeSpentMinutes", statistics.getMedianTimeSpentMinutes());
		addIfNotNull(object, "answerDistribution", toSimpleObjects(statistics.getAnswerDistribution()));
		if (statistics.getQuestions() != null) {
			object.add("questions", statistics.getQuestions().stream().map(question -> {
				SimpleObject questionObject = new SimpleObject().add("id", question.getId()).add("type", question.getType())
				        .add("firstTryPassRate", question.getFirstTryPassRate());
				addIfNotNull(questionObject, "answerDistribution", toSimpleObjects(question.getAnswerDistribution()));
				return questionObject;
			}).collect(Collectors.toList()));
		}
		return object;
	}
	
	private static List<SimpleObject> toSimpleObjects(List<AnswerCount> answerDistribution) {
		if (answerDistribution == null) {
			return null;
		}
		return answerDistribution.stream().map(answer -> {
			SimpleObject object = new SimpleObject().add("answer", answer.getAnswer()).add("correct", answer.isCorrect())
			        .add("count", answer.getCount());
			addIfNotNull(object, "label", answer.getLabel());
			return object;
		}).collect(Collectors.toList());
	}
	
	private static SimpleObject toSimpleObject(FeedbackSummary summary) {
		SimpleObject object = new SimpleObject().add("totalResponses", summary.getTotalResponses());
		addIfNotNull(object, "averageClarityRating", summary.getAverageClarityRating());
		addIfNotNull(object, "averageDifficultyRating", summary.getAverageDifficultyRating());
		addIfNotNull(object, "averageUsefulnessRating", summary.getAverageUsefulnessRating());
		addIfNotNull(object, "averageOverallRating", summary.getAverageOverallRating());
		addIfNotNull(object, "comments", summary.getComments());
		return object;
	}
	
	private static SimpleObject toSimpleObject(UserAnalytics analytics) {
		return new SimpleObject().add("totalCoursesEnrolled", analytics.getTotalCoursesEnrolled())
		        .add("coursesCompleted", analytics.getCoursesCompleted())
		        .add("coursesNotPassed", analytics.getCoursesNotPassed())
		        .add("coursesInProgress", analytics.getCoursesInProgress()).add("courseDetails", analytics.getCourseDetails()
		                .stream().map(TrainingAnalyticsController::toSimpleObject).collect(Collectors.toList()));
	}
	
	/**
	 * Keeps the dates of a course not yet completed, accessed or due, and a missing score, as null.
	 */
	private static SimpleObject toSimpleObject(CourseDetail detail) {
		return new SimpleObject().add("enrollmentUuid", detail.getEnrollmentUuid()).add("courseUuid", detail.getCourseUuid())
		        .add("courseName", detail.getCourseName()).add("dateEnrolled", detail.getDateEnrolled())
		        .add("dateCompleted", detail.getDateCompleted()).add("dateLastAccessed", detail.getDateLastAccessed())
		        .add("progressPercentage", detail.getProgressPercentage()).add("assigned", detail.isAssigned())
		        .add("dateDue", detail.getDateDue() == null ? null : detail.getDateDue().toString())
		        .add("overdue", detail.isOverdue()).add("test", detail.isTest()).add("score", detail.getScore())
		        .add("passed", detail.getPassed()).add("completedLate", detail.isCompletedLate())
		        .add("dateExpires", detail.getDateExpires() == null ? null : detail.getDateExpires().toString())
		        .add("revoked", detail.isRevoked()).add("canRetake", detail.isCanRetake());
	}
	
	private static void addIfNotNull(SimpleObject object, String key, Object value) {
		if (value != null) {
			object.add(key, value);
		}
	}
	
	private TrainingAnalyticsService getAnalyticsService() {
		return Context.getService(TrainingAnalyticsService.class);
	}
}
