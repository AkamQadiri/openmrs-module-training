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

import java.util.List;

/**
 * Statistics on a course: its enrollments, how the students did in each module, and their feedback.
 */
public class CourseAnalytics {
	
	private final int totalEnrollments;
	
	private final long completedEnrollments;
	
	private final List<ModuleStatistics> moduleStatistics;
	
	private final FeedbackSummary feedbackSummary;
	
	private long assignedEnrollments;
	
	private long overdueEnrollments;
	
	private long notStartedEnrollments;
	
	private long notPassedEnrollments;
	
	private Double averageScore;
	
	private Integer passMark;
	
	private Long passedEnrollments;
	
	public CourseAnalytics(int totalEnrollments, long completedEnrollments, List<ModuleStatistics> moduleStatistics,
	    FeedbackSummary feedbackSummary) {
		this.totalEnrollments = totalEnrollments;
		this.completedEnrollments = completedEnrollments;
		this.moduleStatistics = moduleStatistics;
		this.feedbackSummary = feedbackSummary;
	}
	
	public int getTotalEnrollments() {
		return totalEnrollments;
	}
	
	/**
	 * @return the enrollments completed with a pass or without a pass mark, as the report of assigned
	 *         training counts them
	 */
	public long getCompletedEnrollments() {
		return completedEnrollments;
	}
	
	/**
	 * @return the enrollments completed below the pass mark
	 */
	public long getNotPassedEnrollments() {
		return notPassedEnrollments;
	}
	
	public void setNotPassedEnrollments(long notPassedEnrollments) {
		this.notPassedEnrollments = notPassedEnrollments;
	}
	
	/**
	 * @return the enrollments whose students have opened a module, without completing the course
	 */
	public long getInProgressEnrollments() {
		return totalEnrollments - completedEnrollments - notPassedEnrollments - notStartedEnrollments;
	}
	
	/**
	 * @return the enrollments that {@link CourseEnrollment#isNotStarted()}
	 */
	public long getNotStartedEnrollments() {
		return notStartedEnrollments;
	}
	
	public void setNotStartedEnrollments(long notStartedEnrollments) {
		this.notStartedEnrollments = notStartedEnrollments;
	}
	
	/**
	 * @return the percentage of the enrollments that are completed, or 0 if there are none
	 */
	public double getCompletionRate() {
		return totalEnrollments == 0 ? 0 : completedEnrollments * 100.0 / totalEnrollments;
	}
	
	/**
	 * @return the statistics of the course's modules, in course order
	 */
	public List<ModuleStatistics> getModuleStatistics() {
		return moduleStatistics;
	}
	
	public FeedbackSummary getFeedbackSummary() {
		return feedbackSummary;
	}
	
	/**
	 * @return the enrollments that a course manager assigned
	 */
	public long getAssignedEnrollments() {
		return assignedEnrollments;
	}
	
	public void setAssignedEnrollments(long assignedEnrollments) {
		this.assignedEnrollments = assignedEnrollments;
	}
	
	/**
	 * @return the enrollments that are past their due date and not completed
	 */
	public long getOverdueEnrollments() {
		return overdueEnrollments;
	}
	
	public void setOverdueEnrollments(long overdueEnrollments) {
		this.overdueEnrollments = overdueEnrollments;
	}
	
	/**
	 * @return the average score in percent of the enrollments completed, passed or not, or null if
	 *         there are none or the course needs no exercises
	 */
	public Double getAverageScore() {
		return averageScore;
	}
	
	public void setAverageScore(Double averageScore) {
		this.averageScore = averageScore;
	}
	
	/**
	 * @return the score in percent that a student needs to pass, or null if the course has none
	 */
	public Integer getPassMark() {
		return passMark;
	}
	
	public void setPassMark(Integer passMark) {
		this.passMark = passMark;
	}
	
	/**
	 * @return the completed enrollments whose score reaches the pass mark, or null if the course has no
	 *         pass mark
	 */
	public Long getPassedEnrollments() {
		return passedEnrollments;
	}
	
	public void setPassedEnrollments(Long passedEnrollments) {
		this.passedEnrollments = passedEnrollments;
	}
	
	/**
	 * How many students started and completed a course module and, for an exercise, how the students
	 * who answered it did. The answer statistics are null for a lesson, and for an exercise nobody
	 * answered, where they have no value.
	 */
	public static class ModuleStatistics {
		
		private final String moduleUuid;
		
		private final CourseModuleType moduleType;
		
		private final boolean required;
		
		private final String name;
		
		private final int studentsStarted;
		
		private final long studentsCompleted;
		
		private ExerciseType exerciseType;
		
		private Integer studentsAnswered;
		
		private Double firstTryPassRate;
		
		private Double averageAttempts;
		
		private Double medianTimeSpentMinutes;
		
		private List<AnswerCount> answerDistribution;
		
		private List<QuestionStatistics> questions;
		
		/**
		 * @param name the name of the module's lesson or exercise
		 */
		public ModuleStatistics(String moduleUuid, CourseModuleType moduleType, boolean required, String name,
		    int studentsStarted, long studentsCompleted) {
			this.moduleUuid = moduleUuid;
			this.moduleType = moduleType;
			this.required = required;
			this.name = name;
			this.studentsStarted = studentsStarted;
			this.studentsCompleted = studentsCompleted;
		}
		
		public String getModuleUuid() {
			return moduleUuid;
		}
		
		public CourseModuleType getModuleType() {
			return moduleType;
		}
		
		public boolean isRequired() {
			return required;
		}
		
		public String getName() {
			return name;
		}
		
		public int getStudentsStarted() {
			return studentsStarted;
		}
		
		public long getStudentsCompleted() {
			return studentsCompleted;
		}
		
		/**
		 * @return the type of the module's exercise, or null for a lesson
		 */
		public ExerciseType getExerciseType() {
			return exerciseType;
		}
		
		public void setExerciseType(ExerciseType exerciseType) {
			this.exerciseType = exerciseType;
		}
		
		/**
		 * @return how many students gave a graded answer, or null for a lesson
		 */
		public Integer getStudentsAnswered() {
			return studentsAnswered;
		}
		
		public void setStudentsAnswered(Integer studentsAnswered) {
			this.studentsAnswered = studentsAnswered;
		}
		
		/**
		 * @return the percentage of the students who answered correctly on their first attempt
		 */
		public Double getFirstTryPassRate() {
			return firstTryPassRate;
		}
		
		public void setFirstTryPassRate(Double firstTryPassRate) {
			this.firstTryPassRate = firstTryPassRate;
		}
		
		/**
		 * @return the graded attempts per student who answered, counting each student's attempts until the
		 *         first correct one, or all of them if none was correct
		 */
		public Double getAverageAttempts() {
			return averageAttempts;
		}
		
		public void setAverageAttempts(Double averageAttempts) {
			this.averageAttempts = averageAttempts;
		}
		
		/**
		 * @return the median time of the graded attempts, or null if none is graded
		 */
		public Double getMedianTimeSpentMinutes() {
			return medianTimeSpentMinutes;
		}
		
		public void setMedianTimeSpentMinutes(Double medianTimeSpentMinutes) {
			this.medianTimeSpentMinutes = medianTimeSpentMinutes;
		}
		
		/**
		 * @return how many students gave each answer on their first attempt, for a multiple choice or a
		 *         true or false exercise that someone answered, otherwise null
		 */
		public List<AnswerCount> getAnswerDistribution() {
			return answerDistribution;
		}
		
		public void setAnswerDistribution(List<AnswerCount> answerDistribution) {
			this.answerDistribution = answerDistribution;
		}
		
		/**
		 * @return how the students answered each question on their first attempt, or null unless the
		 *         exercise has several questions and someone answered it
		 */
		public List<QuestionStatistics> getQuestions() {
			return questions;
		}
		
		public void setQuestions(List<QuestionStatistics> questions) {
			this.questions = questions;
		}
	}
	
	/**
	 * How the students answered one question of an exercise with several on their first attempt.
	 */
	public static class QuestionStatistics {
		
		private final String id;
		
		private final ExerciseType type;
		
		private final double firstTryPassRate;
		
		private final List<AnswerCount> answerDistribution;
		
		public QuestionStatistics(String id, ExerciseType type, double firstTryPassRate,
		    List<AnswerCount> answerDistribution) {
			this.id = id;
			this.type = type;
			this.firstTryPassRate = firstTryPassRate;
			this.answerDistribution = answerDistribution;
		}
		
		public String getId() {
			return id;
		}
		
		public ExerciseType getType() {
			return type;
		}
		
		/**
		 * @return the percentage of the students who answered the question correctly
		 */
		public double getFirstTryPassRate() {
			return firstTryPassRate;
		}
		
		/**
		 * @return how many students chose each answer, for a multiple choice or a true or false question,
		 *         otherwise null
		 */
		public List<AnswerCount> getAnswerDistribution() {
			return answerDistribution;
		}
	}
	
	/**
	 * How many students gave an answer to an exercise.
	 */
	public static class AnswerCount {
		
		private final String answer;
		
		private final String label;
		
		private final boolean correct;
		
		private final long count;
		
		public AnswerCount(String answer, String label, boolean correct, long count) {
			this.answer = answer;
			this.label = label;
			this.correct = correct;
			this.count = count;
		}
		
		/**
		 * @return the answer as the response gives it: an option id, or true or false
		 */
		public String getAnswer() {
			return answer;
		}
		
		/**
		 * @return the text of a multiple choice option in the user's language, or null for true or false
		 */
		public String getLabel() {
			return label;
		}
		
		public boolean isCorrect() {
			return correct;
		}
		
		public long getCount() {
			return count;
		}
	}
	
	/**
	 * The average ratings and the comments of the feedback on a course. The averages and comments are
	 * null when there is no feedback.
	 */
	public static class FeedbackSummary {
		
		private final int totalResponses;
		
		private Double averageClarityRating;
		
		private Double averageDifficultyRating;
		
		private Double averageUsefulnessRating;
		
		private Double averageOverallRating;
		
		private List<String> comments;
		
		public FeedbackSummary(int totalResponses) {
			this.totalResponses = totalResponses;
		}
		
		public int getTotalResponses() {
			return totalResponses;
		}
		
		public Double getAverageClarityRating() {
			return averageClarityRating;
		}
		
		public void setAverageClarityRating(Double averageClarityRating) {
			this.averageClarityRating = averageClarityRating;
		}
		
		public Double getAverageDifficultyRating() {
			return averageDifficultyRating;
		}
		
		public void setAverageDifficultyRating(Double averageDifficultyRating) {
			this.averageDifficultyRating = averageDifficultyRating;
		}
		
		public Double getAverageUsefulnessRating() {
			return averageUsefulnessRating;
		}
		
		public void setAverageUsefulnessRating(Double averageUsefulnessRating) {
			this.averageUsefulnessRating = averageUsefulnessRating;
		}
		
		public Double getAverageOverallRating() {
			return averageOverallRating;
		}
		
		public void setAverageOverallRating(Double averageOverallRating) {
			this.averageOverallRating = averageOverallRating;
		}
		
		/**
		 * @return the comments that are not blank, newest first
		 */
		public List<String> getComments() {
			return comments;
		}
		
		public void setComments(List<String> comments) {
			this.comments = comments;
		}
	}
}
