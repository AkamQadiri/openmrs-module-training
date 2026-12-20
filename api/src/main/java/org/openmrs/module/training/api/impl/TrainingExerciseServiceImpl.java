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
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import org.apache.commons.lang3.StringUtils;
import org.openmrs.Concept;
import org.openmrs.Form;
import org.openmrs.api.context.Context;
import org.openmrs.api.impl.BaseOpenmrsService;
import org.openmrs.module.training.api.TrainingEnrollmentService;
import org.openmrs.module.training.api.TrainingExerciseService;
import org.openmrs.module.training.api.TrainingRuleException;
import org.openmrs.module.training.api.dao.TrainingCourseDao;
import org.openmrs.module.training.api.dao.TrainingEnrollmentDao;
import org.openmrs.module.training.api.dao.TrainingExerciseDao;
import org.openmrs.module.training.api.util.TrainingJsonUtil;
import org.openmrs.module.training.model.CourseEnrollment;
import org.openmrs.module.training.model.CourseModule;
import org.openmrs.module.training.model.EvaluationResult;
import org.openmrs.module.training.model.Exercise;
import org.openmrs.module.training.model.ExerciseAttempt;
import org.openmrs.module.training.model.ExerciseAttemptStatus;
import org.openmrs.module.training.model.ExerciseSubmissionResult;
import org.openmrs.module.training.model.ExerciseType;
import org.openmrs.module.training.model.StudentMetadata;
import org.openmrs.util.PrivilegeConstants;
import org.openmrs.validator.ValidateUtil;
import org.springframework.transaction.annotation.Transactional;

import com.fasterxml.jackson.databind.JsonNode;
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
	
	/**
	 * What reading the concepts and forms that students created needs. A concept's name depends on the
	 * allowed locales, which are a global property.
	 */
	private static final String[] READ_METADATA_PRIVILEGES = { PrivilegeConstants.GET_CONCEPTS, PrivilegeConstants.GET_FORMS,
	        PrivilegeConstants.GET_GLOBAL_PROPERTIES };
	
	private static final String[] RETIRE_METADATA_PRIVILEGES = { PrivilegeConstants.GET_CONCEPTS,
	        PrivilegeConstants.GET_FORMS, PrivilegeConstants.GET_GLOBAL_PROPERTIES, PrivilegeConstants.MANAGE_CONCEPTS,
	        PrivilegeConstants.MANAGE_FORMS };
	
	/** Stored in English, as the reason does not depend on who retired the item. */
	private static final String RETIRE_REASON = "Created by a student in an exercise";
	
	private TrainingExerciseDao dao;
	
	private TrainingCourseDao courseDao;
	
	private TrainingEnrollmentDao enrollmentDao;
	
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
		ExerciseType savedType = dao.getSavedExerciseType(exercise);
		if (savedType != null && savedType != exercise.getExerciseType() && dao.hasExerciseAttempts(exercise)) {
			throw new TrainingRuleException("training.exercise.type.answered");
		}
		if (exercise.getExerciseType() == ExerciseType.ORDERING) {
			exercise.setContent(withItemsOutOfOrder(exercise.getContent(), exercise.getValidation()));
		}
		return dao.saveExercise(exercise);
	}
	
	/**
	 * Shuffles the items, and swaps the first two if the shuffle left them in the correct order.
	 */
	private static String withItemsOutOfOrder(String content, String validation) {
		JsonNode contentNode = TrainingJsonUtil.parseJsonNode(content);
		JsonNode validationNode = TrainingJsonUtil.parseJsonNode(validation);
		if (contentNode == null || validationNode == null || !contentNode.path("items").isArray()) {
			return content;
		}
		List<JsonNode> items = new ArrayList<>();
		contentNode.path("items").forEach(items::add);
		Collections.shuffle(items);
		List<String> correctOrder = new ArrayList<>();
		validationNode.path("correctOrder").forEach(id -> correctOrder.add(id.asText()));
		if (items.size() > 1
		        && items.stream().map(item -> item.path("id").asText()).collect(Collectors.toList()).equals(correctOrder)) {
			Collections.swap(items, 0, 1);
		}
		((ObjectNode) contentNode).putArray("items").addAll(items);
		return TrainingJsonUtil.toJson(contentNode);
	}
	
	@Override
	public Exercise retireExercise(Exercise exercise, String reason) {
		ValidateUtil.validate(exercise);
		return dao.saveExercise(exercise);
	}
	
	@Override
	public Exercise unretireExercise(Exercise exercise) {
		return dao.saveExercise(exercise);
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
		
		ExerciseAttempt attempt = new ExerciseAttempt();
		attempt.setExercise(exercise);
		attempt.setEnrollment(enrollment);
		attempt.setAttemptNumber(dao.getHighestAttemptNumber(enrollment, exercise) + 1);
		attempt.setDateStarted(new Date());
		attempt.setStatus(ExerciseAttemptStatus.IN_PROGRESS);
		ValidateUtil.validate(attempt);
		return dao.saveExerciseAttempt(attempt);
	}
	
	@Override
	public ExerciseSubmissionResult submitExerciseAttempt(ExerciseAttempt attempt, String response) {
		CourseEnrollment enrollment = attempt.getEnrollment();
		EnrollmentAccess.requireOwner(enrollment);
		if (StringUtils.isBlank(response)) {
			throw new TrainingRuleException("training.attempt.response.required");
		}
		if (response.getBytes(StandardCharsets.UTF_8).length > MAX_RESPONSE_BYTES) {
			throw new TrainingRuleException("training.attempt.response.tooLarge", MAX_RESPONSE_BYTES);
		}
		enrollmentDao.lockCourseEnrollment(enrollment);
		// The attempt may have been loaded before the lock, and changed by another request since.
		dao.refreshExerciseAttempt(attempt);
		// A reset voids the attempts, which a page opened before it can still submit.
		if (attempt.getStatus() != ExerciseAttemptStatus.IN_PROGRESS || attempt.getVoided()) {
			throw new TrainingRuleException("training.exercise.attempt.notInProgress");
		}
		
		attempt.setResponse(response);
		ValidateUtil.validate(attempt);
		
		Exercise exercise = attempt.getExercise();
		EvaluationResult evaluation = ExerciseResponseEvaluator.evaluateResponse(exercise, response, dao);
		attempt.setResponse(evaluation.getResponse());
		attempt.setMetadataUuid(getMetadataUuid(exercise.getExerciseType(), evaluation.getResponse()));
		attempt.setCorrect(evaluation.isCorrect());
		attempt.setDateCompleted(new Date());
		attempt.setStatus(ExerciseAttemptStatus.COMPLETED);
		dao.saveExerciseAttempt(attempt);
		
		if (evaluation.isCorrect() || !exercise.getAllowRetry()) {
			Context.getService(TrainingEnrollmentService.class).completeModule(enrollment,
			    getCourseModule(enrollment, exercise));
		}
		return new ExerciseSubmissionResult(attempt, evaluation);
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
	
	@Override
	public void retireStudentMetadata(String uuid, String reason) {
		StudentMetadata metadata = toStudentMetadata(dao.getStudentMetadataAttempts(uuid, null, null, null)).stream()
		        .findFirst().orElseThrow(() -> new TrainingRuleException("training.studentMetadata.notFound"));
		if (metadata.isRetired()) {
			return;
		}
		String retireReason = StringUtils.isBlank(reason) ? RETIRE_REASON : reason;
		withProxyPrivileges(RETIRE_METADATA_PRIVILEGES, () -> {
			if (metadata.getType() == StudentMetadata.Type.CONCEPT) {
				Context.getConceptService().retireConcept(Context.getConceptService().getConceptByUuid(uuid), retireReason);
			} else {
				Context.getFormService().retireForm(Context.getFormService().getFormByUuid(uuid), retireReason);
			}
			return null;
		});
	}
	
	/**
	 * @param attempts the attempts that {@link TrainingExerciseDao#getStudentMetadataAttempts} found
	 */
	private List<StudentMetadata> toStudentMetadata(List<ExerciseAttempt> attempts) {
		return withProxyPrivileges(READ_METADATA_PRIVILEGES, () -> {
			Map<String, Concept> concepts = dao
			        .getConceptsByUuids(attempts.stream().map(ExerciseAttempt::getMetadataUuid).collect(Collectors.toSet()))
			        .stream().collect(Collectors.toMap(Concept::getUuid, Function.identity()));
			Map<String, Form> forms = dao
			        .getFormsByUuids(attempts.stream().map(ExerciseAttempt::getMetadataUuid).collect(Collectors.toSet()))
			        .stream().collect(Collectors.toMap(Form::getUuid, Function.identity()));
			List<StudentMetadata> found = new ArrayList<>();
			for (ExerciseAttempt attempt : attempts) {
				String uuid = attempt.getMetadataUuid();
				Concept concept = concepts.get(uuid);
				Form form = forms.get(uuid);
				if (concept != null) {
					String name = concept.getName() != null ? concept.getName().getName() : uuid;
					found.add(new StudentMetadata(StudentMetadata.Type.CONCEPT, uuid, name, concept.getRetired(), attempt));
				} else if (form != null) {
					found.add(
					    new StudentMetadata(StudentMetadata.Type.FORM, uuid, form.getName(), form.getRetired(), attempt));
				}
			}
			return found;
		});
	}
	
	/**
	 * @return the uuid of the concept or form that a creation attempt with this response was graded
	 *         against, or null for another type of exercise or when the student created none
	 */
	private static String getMetadataUuid(ExerciseType type, String response) {
		if (type != ExerciseType.CONCEPT_CREATION && type != ExerciseType.FORM_CREATION) {
			return null;
		}
		return TrainingJsonUtil.parseJsonNode(response)
		        .path(type == ExerciseType.CONCEPT_CREATION ? "conceptUuid" : "formUuid").asText(null);
	}
	
	private static <T> T withProxyPrivileges(String[] privileges, Supplier<T> action) {
		try {
			for (String privilege : privileges) {
				Context.addProxyPrivilege(privilege);
			}
			return action.get();
		}
		finally {
			for (String privilege : privileges) {
				Context.removeProxyPrivilege(privilege);
			}
		}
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
