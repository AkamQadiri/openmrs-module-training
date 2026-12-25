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

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.time.DateUtils;
import org.openmrs.Concept;
import org.openmrs.Form;
import org.openmrs.Patient;
import org.openmrs.User;
import org.openmrs.api.context.Context;
import org.openmrs.api.impl.BaseOpenmrsService;
import org.openmrs.module.training.api.TrainingEnrollmentService;
import org.openmrs.module.training.api.TrainingExerciseService;
import org.openmrs.module.training.api.TrainingRuleException;
import org.openmrs.module.training.api.dao.TrainingCourseDao;
import org.openmrs.module.training.api.dao.TrainingEnrollmentDao;
import org.openmrs.module.training.api.dao.TrainingExerciseDao;
import org.openmrs.module.training.api.util.TrainingDaemon;
import org.openmrs.module.training.api.util.TrainingJsonUtil;
import org.openmrs.module.training.model.CourseCompletion;
import org.openmrs.module.training.model.CourseEnrollment;
import org.openmrs.module.training.model.CourseModule;
import org.openmrs.module.training.model.EvaluationResult;
import org.openmrs.module.training.model.Exercise;
import org.openmrs.module.training.model.ExerciseAttempt;
import org.openmrs.module.training.model.ExerciseAttemptStatus;
import org.openmrs.module.training.model.ExerciseRegradeResult;
import org.openmrs.module.training.model.ExerciseType;
import org.openmrs.module.training.model.ModuleProgress;
import org.openmrs.module.training.model.StudentMetadata;
import org.openmrs.util.LocaleUtility;
import org.openmrs.util.OpenmrsConstants;
import org.openmrs.validator.ValidateUtil;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Default implementation of {@link TrainingExerciseService}.
 */
@Transactional
public class TrainingExerciseServiceImpl extends BaseOpenmrsService implements TrainingExerciseService {
	
	/** An attempt left open this long is treated as abandoned, so its time spent restarts. */
	private static final long ABANDONED_ATTEMPT_MILLIS = TimeUnit.HOURS.toMillis(1);
	
	/** Far more than any answer needs; the response schemas limit each part of a response as well. */
	private static final int MAX_RESPONSE_BYTES = 64 * 1024;
	
	/** Stored in English, as the reason does not depend on who retired the item. */
	private static final String RETIRE_REASON = "Created by a student in an exercise";
	
	/** The length of the retire_reason column of the concept and form tables. */
	private static final int RETIRE_REASON_MAX_LENGTH = 255;
	
	private TrainingExerciseDao dao;
	
	private TrainingCourseDao courseDao;
	
	private TrainingEnrollmentDao enrollmentDao;
	
	private TrainingDaemon daemon;
	
	public void setDaemon(TrainingDaemon daemon) {
		this.daemon = daemon;
	}
	
	public void setDao(TrainingExerciseDao dao) {
		this.dao = dao;
	}
	
	public void setCourseDao(TrainingCourseDao courseDao) {
		this.courseDao = courseDao;
	}
	
	public void setEnrollmentDao(TrainingEnrollmentDao enrollmentDao) {
		this.enrollmentDao = enrollmentDao;
	}
	
	@Override
	@Transactional(readOnly = true)
	public Exercise getExerciseByUuid(String uuid) {
		return dao.getExerciseByUuid(uuid);
	}
	
	@Override
	@Transactional(readOnly = true)
	public List<Exercise> searchExercises(String query, boolean includeRetired) {
		return dao.searchExercises(query, includeRetired);
	}
	
	@Override
	@Transactional(readOnly = true)
	public boolean isExerciseAnswered(Exercise exercise) {
		return dao.isExerciseAnswered(exercise);
	}
	
	@Override
	public Exercise saveExercise(Exercise exercise) {
		lockUsersBeforeExercise();
		ExerciseType savedType = dao.getSavedExerciseType(exercise);
		boolean changesType = savedType != null && savedType != exercise.getExerciseType();
		// An answer names its questions by id, and the score counts each question of a completed course.
		boolean changesQuestions = !changesType && savedType == ExerciseType.QUESTION_SET
		        && !questionTypes(TrainingJsonUtil.parseJsonNode(exercise.getContent()))
		                .equals(questionTypes(TrainingJsonUtil.parseJsonNode(dao.getSavedContent(exercise))));
		if (changesType || changesQuestions) {
			if (dao.isExerciseAnswered(exercise)) {
				throw new TrainingRuleException(
				        changesType ? "training.exercise.type.answered" : "training.exercise.questions.answered");
			}
			// What an author trying the exercise out, or a student who has not submitted it yet, entered no longer fits it.
			dao.voidExerciseAttempts(exercise, "The questions of the exercise changed");
		}
		placeItems(exercise);
		return dao.saveExercise(exercise);
	}
	
	private static Map<String, String> questionTypes(JsonNode content) {
		Map<String, String> types = new HashMap<>();
		content.path("questions")
		        .forEach(question -> types.put(question.path("id").asText(), question.path("type").asText()));
		return types;
	}
	
	/**
	 * Places the items of the exercise, or of each of its questions, as
	 * {@link #placeItems(ExerciseType, ObjectNode, JsonNode, JsonNode)} does.
	 */
	private void placeItems(Exercise exercise) {
		ExerciseType type = exercise.getExerciseType();
		JsonNode content = TrainingJsonUtil.parseJsonNode(exercise.getContent());
		JsonNode validation = TrainingJsonUtil.parseJsonNode(exercise.getValidation());
		if (content == null || validation == null) {
			return;
		}
		JsonNode savedContent = TrainingJsonUtil.parseJsonNode(dao.getSavedContent(exercise));
		if (type == ExerciseType.QUESTION_SET) {
			Map<String, JsonNode> savedQuestions = new HashMap<>();
			if (savedContent != null) {
				savedContent.path("questions")
				        .forEach(question -> savedQuestions.put(question.path("id").asText(), question.path("content")));
			}
			for (JsonNode question : content.path("questions")) {
				String id = question.path("id").asText();
				placeItems(ExerciseType.valueOf(question.path("type").asText()), (ObjectNode) question.path("content"),
				    validation.path("questions").path(id), savedQuestions.get(id));
			}
		} else {
			placeItems(type, (ObjectNode) content, validation, savedContent);
		}
		exercise.setContent(TrainingJsonUtil.toJson(content));
	}
	
	/**
	 * Puts the items of an ordering exercise, or the right items of a matching exercise, in an order
	 * that does not give the answer away. Reordering only when needed keeps the items where a student
	 * in the middle of the exercise saw them. Other types stay as they are.
	 */
	private static void placeItems(ExerciseType type, ObjectNode content, JsonNode validation, JsonNode savedContent) {
		if (type != ExerciseType.ORDERING && type != ExerciseType.MATCHING) {
			return;
		}
		boolean ordering = type == ExerciseType.ORDERING;
		boolean changed = ordering ? itemsChanged(savedContent, content, "items")
		        : itemsChanged(savedContent, content, "leftItems", "rightItems");
		if (!changed) {
			// The editor posts the items as it shows them, an ordering exercise's in the correct order.
			putInSavedOrder(content, savedContent, ordering ? "items" : "rightItems");
		}
		if (ordering && (changed || hasItemInItsCorrectPlace(content, validation))) {
			putItemsOutOfOrder(content, validation);
		} else if (!ordering && (changed || hasMatchBesideItsRow(content, validation))) {
			putMatchesOffTheirRows(content, validation);
		}
	}
	
	/**
	 * @return whether the content has other items than the saved content, or there is no saved content
	 */
	private static boolean itemsChanged(JsonNode savedContent, JsonNode content, String... fields) {
		if (savedContent == null) {
			return true;
		}
		for (String field : fields) {
			if (!itemIds(savedContent, field).stream().sorted().collect(Collectors.toList())
			        .equals(itemIds(content, field).stream().sorted().collect(Collectors.toList()))) {
				return true;
			}
		}
		return false;
	}
	
	private static void putInSavedOrder(ObjectNode content, JsonNode savedContent, String field) {
		Map<String, JsonNode> posted = new HashMap<>();
		content.path(field).forEach(item -> posted.put(item.path("id").asText(), item));
		ArrayNode items = content.putArray(field);
		savedContent.path(field).forEach(saved -> items.add(posted.get(saved.path("id").asText())));
	}
	
	private static List<String> itemIds(JsonNode content, String field) {
		List<String> ids = new ArrayList<>();
		content.path(field).forEach(item -> ids.add(item.path("id").asText()));
		return ids;
	}
	
	private static boolean hasItemInItsCorrectPlace(JsonNode content, JsonNode validation) {
		List<String> ids = itemIds(content, "items");
		JsonNode correctOrder = validation.path("correctOrder");
		for (int place = 0; place < ids.size(); place++) {
			if (ids.get(place).equals(correctOrder.path(place).asText(null))) {
				return true;
			}
		}
		return false;
	}
	
	private static boolean hasMatchBesideItsRow(JsonNode content, JsonNode validation) {
		List<String> leftIds = itemIds(content, "leftItems");
		List<String> rightIds = itemIds(content, "rightItems");
		JsonNode correctMatches = validation.path("correctMatches");
		for (int row = 0; row < Math.min(leftIds.size(), rightIds.size()); row++) {
			if (rightIds.get(row).equals(correctMatches.path(leftIds.get(row)).asText(null))) {
				return true;
			}
		}
		return false;
	}
	
	/**
	 * Shuffles the items, then swaps each one that is in its correct place with the next one, or the
	 * last one with the first. Neither item then is in its correct place. A single item stays.
	 */
	private static void putItemsOutOfOrder(ObjectNode content, JsonNode validation) {
		if (!content.path("items").isArray()) {
			return;
		}
		List<JsonNode> items = new ArrayList<>();
		content.path("items").forEach(items::add);
		Collections.shuffle(items);
		JsonNode correctOrder = validation.path("correctOrder");
		for (int place = 0; place < items.size(); place++) {
			if (items.get(place).path("id").asText().equals(correctOrder.path(place).asText(null))) {
				Collections.swap(items, place, (place + 1) % items.size());
			}
		}
		content.putArray("items").addAll(items);
	}
	
	/**
	 * Shuffles the right items, then swaps each one that sits beside the left item it matches with one
	 * that sits beside a left item matching something else, or beside no left item. Neither item then
	 * sits beside its match. Only when there are no more right items than rows and every row's left
	 * item matches the same right item, such as with a single pair, is there nothing to swap with, and
	 * that right item stays beside its match.
	 */
	private static void putMatchesOffTheirRows(ObjectNode content, JsonNode validation) {
		if (!content.path("leftItems").isArray() || !content.path("rightItems").isArray()) {
			return;
		}
		JsonNode correctMatches = validation.path("correctMatches");
		List<String> rowMatches = new ArrayList<>();
		content.path("leftItems")
		        .forEach(item -> rowMatches.add(correctMatches.path(item.path("id").asText()).asText(null)));
		List<JsonNode> rightItems = new ArrayList<>();
		content.path("rightItems").forEach(rightItems::add);
		Collections.shuffle(rightItems);
		for (int row = 0; row < Math.min(rowMatches.size(), rightItems.size()); row++) {
			String match = rowMatches.get(row);
			if (match == null || !match.equals(rightItems.get(row).path("id").asText())) {
				continue;
			}
			for (int other = 0; other < rightItems.size(); other++) {
				if (other >= rowMatches.size() || !match.equals(rowMatches.get(other))) {
					Collections.swap(rightItems, row, other);
					break;
				}
			}
		}
		content.putArray("rightItems").addAll(rightItems);
	}
	
	/**
	 * Reads what other requests committed after the locks, as the reset of an enrollment and a
	 * student's answer take the same locks.
	 */
	@Override
	@Transactional(isolation = Isolation.READ_COMMITTED)
	public ExerciseRegradeResult regradeExercise(Exercise exercise) {
		List<CourseEnrollment> enrollments = dao.getGradedAttempts(exercise).stream().map(ExerciseAttempt::getEnrollment)
		        .distinct().collect(Collectors.toList());
		// Either call locks the authenticated user before the exercise row; locking that user apart from
		// and before the students would take the users out of their order.
		if (enrollments.isEmpty()) {
			enrollmentDao.lockUsers();
		} else {
			enrollmentDao.lockCourseEnrollments(enrollments);
		}
		// So that the key is the one saved last.
		dao.lockExercise(exercise);
		Set<CourseEnrollment> locked = new HashSet<>(enrollments);
		Map<CourseEnrollment, ExerciseAttempt> firstGradedAttempts = new LinkedHashMap<>();
		for (ExerciseAttempt attempt : dao.getGradedAttempts(exercise)) {
			if (locked.contains(attempt.getEnrollment())) {
				firstGradedAttempts.putIfAbsent(attempt.getEnrollment(), attempt);
			}
		}
		
		int regraded = 0;
		int changed = 0;
		for (ExerciseAttempt attempt : firstGradedAttempts.values()) {
			dao.refreshExerciseAttempt(attempt);
			EvaluationResult evaluation = gradeAgain(exercise, attempt);
			if (evaluation == null) {
				continue;
			}
			regraded++;
			boolean gradeChanged = !isSameGrade(attempt, evaluation);
			attempt.setCorrect(evaluation.isCorrect());
			attempt.setEvaluation(TrainingJsonUtil.toJson(evaluation));
			dao.saveExerciseAttempt(attempt);
			if (gradeChanged) {
				changed++;
				if (attempt.getEnrollment().getDateCompleted() != null) {
					updateResult(attempt.getEnrollment());
				}
			}
		}
		dao.saveRegrade(exercise, Context.getAuthenticatedUser(), new Date());
		return new ExerciseRegradeResult(regraded, changed);
	}
	
	private static boolean isSameGrade(ExerciseAttempt attempt, EvaluationResult evaluation) {
		return attempt.getCorrect().equals(evaluation.isCorrect()) && questionGrades(evaluation)
		        .equals(questionGrades(TrainingJsonUtil.fromJson(attempt.getEvaluation(), EvaluationResult.class)));
	}
	
	private static Map<String, Boolean> questionGrades(EvaluationResult evaluation) {
		return evaluation.getQuestions().entrySet().stream()
		        .collect(Collectors.toMap(Map.Entry::getKey, question -> question.getValue().isCorrect()));
	}
	
	/**
	 * A practical task is graded against the concept, form or patient as it is now. A student who
	 * started another attempt since has most likely changed it, which would grade the first try by the
	 * fixed one, so such an attempt is left as it was.
	 * 
	 * @return the grade by the exercise's current answer, or null if the attempt cannot be graded
	 *         again, such as when what it was graded against was deleted since
	 */
	private EvaluationResult gradeAgain(Exercise exercise, ExerciseAttempt attempt) {
		User student = attempt.getEnrollment().getUser();
		ObjectNode response = (ObjectNode) TrainingJsonUtil.parseJsonNode(attempt.getResponse());
		if (!exercise.getExerciseType().isGradedByValidation()
		        && (dao.getExerciseAttempts(attempt.getEnrollment(), exercise).size() > 1
		                || !isStillThere(exercise.getExerciseType(), response))) {
			return null;
		}
		return ExerciseResponseEvaluator.evaluateResponse(exercise, response, student, attempt.getDateStarted(),
		    getDefaultLocale(student), dao);
	}
	
	/**
	 * @return whether the concept, form or patient that a practical task was graded against was not
	 *         deleted since
	 */
	private static boolean isStillThere(ExerciseType type, JsonNode response) {
		if (type == ExerciseType.CLINIC_TASK) {
			Patient patient = Context.getPatientService().getPatientByUuid(response.path("patientUuid").asText());
			return patient != null && !patient.getVoided();
		}
		String uuid = getMetadataUuid(type, response);
		return type == ExerciseType.CONCEPT_CREATION ? Context.getConceptService().getConceptByUuid(uuid) != null
		        : Context.getFormService().getFormByUuid(uuid) != null;
	}
	
	/**
	 * The language the student answered in is not kept, so a practical task is graded again in the
	 * student's default language, which O3 signs the student in with.
	 */
	private static Locale getDefaultLocale(User student) {
		// Core gives an empty string for a property the user does not have.
		String specification = student.getUserProperty(OpenmrsConstants.USER_PROPERTY_DEFAULT_LOCALE);
		Locale locale = StringUtils.isBlank(specification) ? null : LocaleUtility.fromSpecification(specification);
		return locale != null ? locale : LocaleUtility.getDefaultLocale();
	}
	
	/**
	 * Works the completed course's result out again with the pass mark the course was completed with,
	 * in the enrollment and its current completion record. An answer given after the course was
	 * completed, such as to an exercise that counted as wrong without one, is not part of the result.
	 */
	private void updateResult(CourseEnrollment enrollment) {
		List<ExerciseAttempt> attempts = dao.getExerciseAttempts(enrollment, null).stream()
		        .filter(attempt -> attempt.getDateCompleted() != null
		                && attempt.getDateCompleted().getTime() <= enrollment.getDateCompleted().getTime())
		        .collect(Collectors.toList());
		EnrollmentScore score = EnrollmentScore.of(courseDao.getCourseModulesByCourse(enrollment.getCourse()), attempts);
		enrollment.setScore(score.getPercent());
		Boolean passed = score.passes(enrollment.getPassMark());
		if (!Objects.equals(passed, enrollment.getPassed())) {
			enrollment.setPassed(passed);
			enrollment.setDateExpires(enrollment.calculateDateExpires());
		}
		enrollmentDao.saveCourseEnrollment(enrollment);
		CourseCompletion completion = enrollmentDao.getLatestCourseCompletion(enrollment);
		if (completion != null) {
			completion.setScore(enrollment.getScore());
			completion.setPassed(enrollment.getPassed());
			completion.setDateExpires(enrollment.getDateExpires());
			enrollmentDao.saveCourseCompletion(completion);
		}
	}
	
	@Override
	public Exercise retireExercise(Exercise exercise, String reason) {
		lockUsersBeforeExercise();
		ValidateUtil.validate(exercise);
		return dao.saveExercise(exercise);
	}
	
	@Override
	public Exercise unretireExercise(Exercise exercise) {
		lockUsersBeforeExercise();
		return dao.saveExercise(exercise);
	}
	
	/**
	 * Writing the exercise row locks it and then reads the authenticated user's row for its foreign
	 * key, while {@link #regradeExercise} locks users first and the exercise last; locking the user
	 * first keeps the order users, then exercise.
	 */
	private void lockUsersBeforeExercise() {
		enrollmentDao.lockUsers();
	}
	
	@Override
	public void purgeExercise(Exercise exercise) {
		if (dao.hasExerciseAttempts(exercise)) {
			throw new TrainingRuleException("training.exercise.purge.inUse");
		}
		List<CourseModule> modules = courseDao.getCourseModulesByExercise(exercise);
		for (CourseModule module : modules) {
			if (!module.getVoided() || enrollmentDao.isCourseModuleStarted(module)) {
				throw new TrainingRuleException("training.exercise.purge.inUse");
			}
		}
		modules.forEach(courseDao::deleteCourseModule);
		dao.deleteExercise(exercise);
	}
	
	@Override
	@Transactional(readOnly = true)
	public ExerciseAttempt getExerciseAttemptByUuid(String uuid) {
		ExerciseAttempt attempt = dao.getExerciseAttemptByUuid(uuid);
		if (attempt != null) {
			EnrollmentAccess.requireSelfOrAnalyst(attempt.getEnrollment().getUser());
		}
		return attempt;
	}
	
	@Override
	@Transactional(readOnly = true)
	public List<ExerciseAttempt> getExerciseAttempts(CourseEnrollment enrollment) {
		EnrollmentAccess.requireSelfOrAnalyst(enrollment.getUser());
		return dao.getExerciseAttempts(enrollment, null);
	}
	
	@Override
	public ExerciseAttempt startExerciseAttempt(CourseEnrollment enrollment, Exercise exercise) {
		EnrollmentAccess.requireOwner(enrollment);
		enrollmentDao.lockCourseEnrollment(enrollment);
		// Opening the module checks that the required modules before it are completed.
		Context.getService(TrainingEnrollmentService.class).startModule(enrollment, getCourseModule(enrollment, exercise));
		
		List<ExerciseAttempt> attempts = dao.getExerciseAttempts(enrollment, exercise);
		ExerciseAttempt openAttempt = attempts.stream().filter(a -> a.getStatus() == ExerciseAttemptStatus.IN_PROGRESS)
		        .findFirst().orElse(null);
		if (openAttempt != null) {
			if (System.currentTimeMillis() - openAttempt.getDateStarted().getTime() >= ABANDONED_ATTEMPT_MILLIS) {
				openAttempt.setDateStarted(new Date());
				dao.saveExerciseAttempt(openAttempt);
			}
			return openAttempt;
		}
		if (!exercise.getAllowRetry() && !attempts.isEmpty()) {
			throw new TrainingRuleException("training.exercise.noRetryAllowed");
		}
		
		ExerciseAttempt attempt = newAttempt(enrollment, exercise, dao.getHighestAttemptNumber(enrollment, exercise) + 1);
		ValidateUtil.validate(attempt);
		return dao.saveExerciseAttempt(attempt);
	}
	
	private static ExerciseAttempt newAttempt(CourseEnrollment enrollment, Exercise exercise, int attemptNumber) {
		ExerciseAttempt attempt = new ExerciseAttempt();
		attempt.setExercise(exercise);
		attempt.setEnrollment(enrollment);
		attempt.setAttemptNumber(attemptNumber);
		attempt.setDateStarted(new Date());
		attempt.setStatus(ExerciseAttemptStatus.IN_PROGRESS);
		return attempt;
	}
	
	@Override
	public ExerciseAttempt saveDraftResponse(ExerciseAttempt attempt, String response) {
		requireOpenAttempt(attempt, response);
		attempt.setResponse(response);
		return dao.saveExerciseAttempt(attempt);
	}
	
	@Override
	public ExerciseAttempt submitExerciseAttempt(ExerciseAttempt attempt, String response) {
		requireOpenAttempt(attempt, response);
		CourseEnrollment enrollment = attempt.getEnrollment();
		grade(attempt, response, getDateBegun(attempt));
		dao.saveExerciseAttempt(attempt);
		
		Exercise exercise = attempt.getExercise();
		CourseModule courseModule = getCourseModule(enrollment, exercise);
		if (attempt.getCorrect() || !exercise.getAllowRetry() || !courseModule.getRequired()) {
			Context.getService(TrainingEnrollmentService.class).completeModule(enrollment, courseModule);
		}
		return attempt;
	}
	
	/**
	 * Locks the enrollment and checks that the caller can still answer the attempt.
	 */
	private void requireOpenAttempt(ExerciseAttempt attempt, String response) {
		EnrollmentAccess.requireOwner(attempt.getEnrollment());
		requireResponse(response);
		enrollmentDao.lockCourseEnrollment(attempt.getEnrollment());
		// The attempt may have been loaded before the lock, and changed by another request since.
		dao.refreshExerciseAttempt(attempt);
		// A reset voids the attempts, which a page opened before it can still submit.
		if (attempt.getStatus() != ExerciseAttemptStatus.IN_PROGRESS || attempt.getVoided()) {
			throw new TrainingRuleException("training.exercise.attempt.notInProgress");
		}
	}
	
	private static void requireResponse(String response) {
		if (StringUtils.isBlank(response)) {
			throw new TrainingRuleException("training.attempt.response.required");
		}
		if (response.getBytes(StandardCharsets.UTF_8).length > MAX_RESPONSE_BYTES) {
			throw new TrainingRuleException("training.attempt.response.tooLarge", MAX_RESPONSE_BYTES);
		}
	}
	
	/**
	 * Completes the attempt with the response and its grade.
	 * 
	 * @param since when the student began the course
	 */
	private void grade(ExerciseAttempt attempt, String response, Date since) {
		attempt.setResponse(response);
		ValidateUtil.validate(attempt);
		
		ExerciseType type = attempt.getExercise().getExerciseType();
		ObjectNode graded = (ObjectNode) TrainingJsonUtil.parseJsonNode(response);
		// Grading adds it to the kept answer. A student who sent it could name a patient from before a retake.
		graded.remove("patientUuid");
		EvaluationResult evaluation = ExerciseResponseEvaluator.evaluateResponse(attempt.getExercise(), graded,
		    Context.getAuthenticatedUser(), since, Context.getLocale(), dao);
		attempt.setResponse(graded.toString());
		attempt.setMetadataUuid(getMetadataUuid(type, graded));
		attempt.setCorrect(evaluation.isCorrect());
		attempt.setEvaluation(TrainingJsonUtil.toJson(evaluation));
		attempt.setDateCompleted(new Date());
		attempt.setStatus(ExerciseAttemptStatus.COMPLETED);
	}
	
	/**
	 * @return when the student opened the first module, or when a manager last reset the exercise if
	 *         that is later. A reset of the course or a retake deletes the progress, so that what the
	 *         student did before it does not count either.
	 */
	private Date getDateBegun(ExerciseAttempt attempt) {
		Date opened = enrollmentDao.getModuleProgressByEnrollment(attempt.getEnrollment()).stream()
		        .map(ModuleProgress::getDateStarted).min(Comparator.naturalOrder()).get();
		Date reset = dao.getDateLastVoided(attempt.getEnrollment(), attempt.getExercise());
		return reset != null && reset.after(opened) ? reset : opened;
	}
	
	@Override
	@Transactional(readOnly = true)
	public ExerciseAttempt checkResponse(Exercise exercise, String response) {
		requireResponse(response);
		CourseEnrollment enrollment = new CourseEnrollment();
		enrollment.setUser(Context.getAuthenticatedUser());
		ExerciseAttempt attempt = newAttempt(enrollment, exercise, 1);
		grade(attempt, response, DateUtils.addDays(new Date(), -1));
		return attempt;
	}
	
	@Override
	@Transactional(readOnly = true)
	public String getCorrectAnswer(ExerciseAttempt attempt) {
		EnrollmentAccess.requireSelfOrAnalyst(attempt.getEnrollment().getUser());
		if (attempt.getStatus() != ExerciseAttemptStatus.COMPLETED) {
			return null;
		}
		boolean shown = Boolean.TRUE.equals(attempt.getCorrect()) || cannotAnswerAgain(attempt);
		return shown ? ExerciseResponseEvaluator.getCorrectAnswer(attempt.getExercise()) : null;
	}
	
	/**
	 * Retries can be turned off while an attempt is open, and an exercise can be in several courses,
	 * each of which gives the student a new try.
	 */
	private boolean cannotAnswerAgain(ExerciseAttempt attempt) {
		Exercise exercise = attempt.getExercise();
		return !exercise.getAllowRetry()
		        && dao.getExerciseAttempts(attempt.getEnrollment(), exercise).stream()
		                .noneMatch(a -> a.getStatus() == ExerciseAttemptStatus.IN_PROGRESS)
		        && courseDao.getCourseModulesByExercise(exercise).stream().allMatch(
		            module -> module.getVoided() || module.getCourse().equals(attempt.getEnrollment().getCourse()));
	}
	
	@Override
	@Transactional(readOnly = true)
	public List<StudentMetadata> getStudentMetadata(String query, Integer startIndex, Integer limit) {
		return toStudentMetadata(dao.getStudentMetadataAttempts(null, query, startIndex, limit));
	}
	
	@Override
	@Transactional(readOnly = true)
	public long getCountOfStudentMetadata(String query) {
		return dao.getCountOfStudentMetadataAttempts(query);
	}
	
	/**
	 * Leaves the finding to the daemon too, so that the caller holds no database connection while it
	 * waits, and so that the daemon retires only what it finds a student created.
	 */
	@Override
	@Transactional(propagation = Propagation.SUPPORTS)
	public boolean retireStudentMetadata(String uuid, String reason) {
		String retireReason = StringUtils.isBlank(reason) ? RETIRE_REASON : reason;
		if (retireReason.length() > RETIRE_REASON_MAX_LENGTH) {
			throw new TrainingRuleException("training.studentMetadata.reason.tooLong", RETIRE_REASON_MAX_LENGTH);
		}
		String retiredByUuid = Context.getAuthenticatedUser().getUuid();
		return daemon.runAndWait(() -> {
			Optional<StudentMetadata> found = toStudentMetadata(dao.getStudentMetadataAttempts(uuid, null, null, null))
			        .stream().findFirst();
			if (!found.isPresent()) {
				return false;
			}
			if (found.get().isRetired()) {
				return true;
			}
			User retiredBy = Context.getUserService().getUserByUuid(retiredByUuid);
			// Null if purged since it was found.
			if (found.get().getType() == StudentMetadata.Type.CONCEPT) {
				Concept concept = Context.getConceptService().getConceptByUuid(uuid);
				if (concept == null) {
					return false;
				}
				concept.setRetiredBy(retiredBy);
				Context.getConceptService().retireConcept(concept, retireReason);
			} else {
				Form form = Context.getFormService().getFormByUuid(uuid);
				if (form == null) {
					return false;
				}
				form.setRetiredBy(retiredBy);
				Context.getFormService().retireForm(form, retireReason);
			}
			return true;
		});
	}
	
	/**
	 * Takes a concept creation attempt's uuid as a concept's and a form creation attempt's as a form's,
	 * as {@link TrainingExerciseDao#getStudentMetadataAttempts} does.
	 *
	 * @param attempts the attempts that {@link TrainingExerciseDao#getStudentMetadataAttempts} found
	 */
	private List<StudentMetadata> toStudentMetadata(List<ExerciseAttempt> attempts) {
		Map<ExerciseType, Set<String>> uuids = attempts.stream()
		        .collect(Collectors.groupingBy(attempt -> attempt.getExercise().getExerciseType(),
		            Collectors.mapping(ExerciseAttempt::getMetadataUuid, Collectors.toSet())));
		Map<String, Concept> concepts = dao
		        .getConceptsByUuids(uuids.getOrDefault(ExerciseType.CONCEPT_CREATION, Collections.emptySet())).stream()
		        .collect(Collectors.toMap(Concept::getUuid, Function.identity()));
		Map<String, Form> forms = dao.getFormsByUuids(uuids.getOrDefault(ExerciseType.FORM_CREATION, Collections.emptySet()))
		        .stream().collect(Collectors.toMap(Form::getUuid, Function.identity()));
		List<StudentMetadata> found = new ArrayList<>();
		for (ExerciseAttempt attempt : attempts) {
			String uuid = attempt.getMetadataUuid();
			// Null if purged since the attempt was found.
			Concept concept = attempt.getExercise().getExerciseType() == ExerciseType.CONCEPT_CREATION ? concepts.get(uuid)
			        : null;
			Form form = attempt.getExercise().getExerciseType() == ExerciseType.FORM_CREATION ? forms.get(uuid) : null;
			if (concept != null) {
				String name = concept.getName() != null ? concept.getName().getName() : uuid;
				found.add(new StudentMetadata(StudentMetadata.Type.CONCEPT, uuid, name, concept.getRetired(), attempt));
			} else if (form != null) {
				found.add(new StudentMetadata(StudentMetadata.Type.FORM, uuid, form.getName(), form.getRetired(), attempt));
			}
		}
		return found;
	}
	
	/**
	 * @return the uuid of the concept or form that a creation attempt with this response was graded
	 *         against, or null for another type of exercise
	 */
	private static String getMetadataUuid(ExerciseType type, JsonNode response) {
		if (type != ExerciseType.CONCEPT_CREATION && type != ExerciseType.FORM_CREATION) {
			return null;
		}
		return response.path(type == ExerciseType.CONCEPT_CREATION ? "conceptUuid" : "formUuid").asText(null);
	}
	
	/**
	 * @throws TrainingRuleException if the exercise is not part of the enrollment's course
	 */
	private CourseModule getCourseModule(CourseEnrollment enrollment, Exercise exercise) {
		return courseDao.getCourseModulesByCourse(enrollment.getCourse()).stream()
		        .filter(module -> exercise.equals(module.getExercise())).findFirst()
		        .orElseThrow(() -> new TrainingRuleException("training.exercise.notInCourse"));
	}
}
