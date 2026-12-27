/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.training;

import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.concurrent.TimeUnit;

import org.apache.commons.lang3.math.NumberUtils;
import org.openmrs.GlobalProperty;
import org.openmrs.Privilege;
import org.openmrs.Role;
import org.openmrs.api.APIException;
import org.openmrs.api.AdministrationService;
import org.openmrs.api.UserService;
import org.openmrs.api.context.Context;
import org.openmrs.module.BaseModuleActivator;
import org.openmrs.module.DaemonToken;
import org.openmrs.module.DaemonTokenAware;
import org.openmrs.module.training.api.RetakeTask;
import org.openmrs.module.training.api.util.TrainingDaemon;
import org.openmrs.module.training.api.util.TrainingPrivilegeConstants;
import org.openmrs.module.training.api.util.TrainingRoleConstants;
import org.openmrs.scheduler.SchedulerException;
import org.openmrs.scheduler.SchedulerService;
import org.openmrs.scheduler.TaskDefinition;
import org.openmrs.util.PrivilegeConstants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Creates the training roles when the module starts. Existing roles get only the privileges that
 * the role versions after the one last applied added, so that the privileges an administrator adds
 * or takes away stay.
 */
public class TrainingModuleActivator extends BaseModuleActivator implements DaemonTokenAware {
	
	private static final Logger log = LoggerFactory.getLogger(TrainingModuleActivator.class);
	
	/**
	 * Raise it when a role's privileges get a new version below, so that the next start gives them to
	 * the existing roles.
	 */
	static final int ROLE_VERSION = 1;
	
	/** The role version last applied to the existing roles; absent before the first. */
	static final String ROLE_VERSION_PROPERTY = "training.roleVersion";
	
	/**
	 * The O3 app shell treats a session without the user's person as signed out, and the REST module
	 * includes the person only for users with this privilege.
	 */
	private static final String SIGN_IN_TO_O3 = PrivilegeConstants.GET_PERSONS;
	
	/**
	 * REST module versions before 3.x refuse the session to users who may not look up their provider.
	 */
	private static final String GET_SESSION = PrivilegeConstants.GET_PROVIDERS;
	
	/**
	 * Given only where the queue module has defined it. When that module is installed, it gives the
	 * privilege to every role with "Get Visits", students included, but only if no role has it yet.
	 */
	private static final String GET_QUEUE_ENTRIES = "Get Queue Entries";
	
	/**
	 * Students practice in the same system they are trained on, so the role also grants what the
	 * exercises need: registering patients, starting their visits, recording observations, allergies
	 * and conditions, and building concepts and forms. Building them reads concept classes, datatypes,
	 * sources and map types, field types, and encounter types and roles, which needs only the
	 * privileges to get them. Starting a visit in O3 reads admission locations and beds, and the
	 * patient chart shows an error for orders, programs, queue entries and appointments that the user
	 * may not read. The privileges are listed by the role version that added them, the first version
	 * first; the names without a core constant are checked by frontend modules or defined by other
	 * modules.
	 */
	private static final String[][] STUDENT_PRIVILEGES = { { TrainingPrivilegeConstants.GET_COURSES,
	        TrainingPrivilegeConstants.TAKE_COURSES, SIGN_IN_TO_O3, GET_SESSION, "App: coreapps.systemAdministration",
	        "App: referenceapplication.legacyAdmin", PrivilegeConstants.VIEW_ADMIN_FUNCTIONS,
	        "App: adminui.configuremetadata", PrivilegeConstants.VIEW_NAVIGATION_MENU, "App: coreapps.findPatient",
	        "App: coreapps.patientDashboard", PrivilegeConstants.GET_USERS, PrivilegeConstants.GET_VISITS,
	        PrivilegeConstants.ADD_PATIENTS, PrivilegeConstants.EDIT_PATIENTS, PrivilegeConstants.GET_PATIENTS,
	        "View Patients", PrivilegeConstants.ADD_OBS, PrivilegeConstants.DELETE_OBS, PrivilegeConstants.EDIT_OBS,
	        PrivilegeConstants.GET_OBS, "View Observations", PrivilegeConstants.ADD_ENCOUNTERS,
	        PrivilegeConstants.DELETE_ENCOUNTERS, PrivilegeConstants.EDIT_ENCOUNTERS, PrivilegeConstants.GET_ENCOUNTER_ROLES,
	        PrivilegeConstants.GET_ENCOUNTERS, PrivilegeConstants.GET_ENCOUNTER_TYPES, "View Encounter Types",
	        "View Encounters", PrivilegeConstants.GET_CONCEPTS, PrivilegeConstants.MANAGE_CONCEPTS,
	        PrivilegeConstants.MANAGE_CONCEPT_REFERENCE_TERMS, "View Concepts", "View Concept Classes",
	        "View Concept Datatypes", "View Concept Sources", PrivilegeConstants.GET_CONCEPT_ATTRIBUTE_TYPES,
	        PrivilegeConstants.GET_CONCEPT_CLASSES, PrivilegeConstants.GET_CONCEPT_DATATYPES,
	        PrivilegeConstants.GET_CONCEPT_MAP_TYPES, PrivilegeConstants.GET_CONCEPT_REFERENCE_TERMS,
	        PrivilegeConstants.GET_CONCEPT_SOURCES, "App: formentryapp.forms", PrivilegeConstants.GET_FORMS, "Edit Forms",
	        PrivilegeConstants.MANAGE_FORMS, "View Forms", PrivilegeConstants.VIEW_UNPUBLISHED_FORMS, "Preview Forms",
	        PrivilegeConstants.GET_FIELD_TYPES, "View Field Types", PrivilegeConstants.ADD_VISITS,
	        PrivilegeConstants.EDIT_VISITS, PrivilegeConstants.GET_VISIT_TYPES, PrivilegeConstants.GET_VISIT_ATTRIBUTE_TYPES,
	        PrivilegeConstants.GET_LOCATIONS, PrivilegeConstants.GET_IDENTIFIER_TYPES,
	        PrivilegeConstants.GET_PATIENT_IDENTIFIERS, PrivilegeConstants.ADD_PATIENT_IDENTIFIERS,
	        PrivilegeConstants.EDIT_PATIENT_IDENTIFIERS, PrivilegeConstants.GET_PERSON_ATTRIBUTE_TYPES,
	        PrivilegeConstants.GET_ALLERGIES, PrivilegeConstants.ADD_ALLERGIES, PrivilegeConstants.EDIT_ALLERGIES,
	        PrivilegeConstants.GET_CONDITIONS, PrivilegeConstants.EDIT_CONDITIONS, "Get Admission Locations", "Get Beds",
	        PrivilegeConstants.GET_CARE_SETTINGS, PrivilegeConstants.GET_ORDERS, PrivilegeConstants.GET_PATIENT_PROGRAMS,
	        GET_QUEUE_ENTRIES, "View Appointments" } };
	
	/** Roles and locations filter the report of assigned training. */
	private static final String[][] ANALYST_PRIVILEGES = {
	        { TrainingPrivilegeConstants.GET_COURSES, TrainingPrivilegeConstants.VIEW_ANALYTICS, SIGN_IN_TO_O3, GET_SESSION,
	                PrivilegeConstants.GET_USERS, PrivilegeConstants.GET_ROLES, PrivilegeConstants.GET_LOCATIONS } };
	
	/**
	 * Instructors also create student accounts, through the module, which adds the person and the user
	 * for them. The role has no privilege to add or edit people or users, since core lets whoever may
	 * add people edit any person, whoever may add users give them any role whose privileges they hold,
	 * and whoever may edit users change any user's password, an administrator's included.
	 */
	private static final String[][] INSTRUCTOR_PRIVILEGES = {
	        { TrainingPrivilegeConstants.MANAGE_COURSES, "View Users", PrivilegeConstants.GET_PROVIDERS,
	                PrivilegeConstants.GET_PERSONS, "View People", PrivilegeConstants.GET_ROLES } };
	
	@Override
	public void setDaemonToken(DaemonToken token) {
		TrainingDaemon.setDaemonToken(token);
	}
	
	@Override
	public void started() {
		UserService userService = Context.getUserService();
		AdministrationService administrationService = Context.getAdministrationService();
		// An administrator who blanks the property or sets it below 1, as one who deletes it, applies every version
		// again; one above the current version applies none.
		int appliedVersion = Math.min(ROLE_VERSION,
		    Math.max(0, NumberUtils.toInt(administrationService.getGlobalProperty(ROLE_VERSION_PROPERTY), 0)));
		Role student = createOrUpdateRole(TrainingRoleConstants.STUDENT, TrainingRoleConstants.STUDENT_UUID,
		    "Can view and take training courses", STUDENT_PRIVILEGES, appliedVersion, userService);
		Role analyst = createOrUpdateRole(TrainingRoleConstants.ANALYST, TrainingRoleConstants.ANALYST_UUID,
		    "Can view training analytics", ANALYST_PRIVILEGES, appliedVersion, userService);
		createOrUpdateRole(TrainingRoleConstants.INSTRUCTOR, TrainingRoleConstants.INSTRUCTOR_UUID,
		    "Can manage training content and view analytics", INSTRUCTOR_PRIVILEGES, appliedVersion, userService, student,
		    analyst);
		if (appliedVersion < ROLE_VERSION) {
			administrationService.saveGlobalProperty(new GlobalProperty(ROLE_VERSION_PROPERTY, String.valueOf(ROLE_VERSION),
			        "The version of the training roles' privileges last applied to them"));
		}
		scheduleRetakes();
		log.info("Started the training module");
	}
	
	@Override
	public void willStop() {
		SchedulerService scheduler = Context.getSchedulerService();
		TaskDefinition task = scheduler.getTaskByName(RetakeTask.NAME);
		if (task != null) {
			try {
				scheduler.shutdownTask(task);
			}
			catch (SchedulerException e) {
				throw new APIException("training.retakeTask.failed", new Object[] {}, e);
			}
		}
	}
	
	/**
	 * Registers the daily task at the first start. An administrator who changes its time, or turns it
	 * off, keeps the change.
	 */
	private static void scheduleRetakes() {
		SchedulerService scheduler = Context.getSchedulerService();
		TaskDefinition task = scheduler.getTaskByName(RetakeTask.NAME);
		if (task == null) {
			task = new TaskDefinition();
			task.setName(RetakeTask.NAME);
			task.setDescription(RetakeTask.DESCRIPTION);
			task.setTaskClass(RetakeTask.class.getName());
			task.setStartTime(new Date());
			task.setRepeatInterval(TimeUnit.DAYS.toSeconds(1));
			task.setStartOnStartup(true);
			scheduler.saveTaskDefinition(task);
		}
		if (Boolean.TRUE.equals(task.getStartOnStartup())) {
			try {
				scheduler.scheduleTask(task);
			}
			catch (SchedulerException e) {
				throw new APIException("training.retakeTask.failed", new Object[] {}, e);
			}
		}
	}
	
	/**
	 * Creates the role with all its privileges, or gives an existing one those of the role versions
	 * after the one applied that it lacks.
	 * 
	 * @param privilegesByVersion the privileges that each role version added, the first version first
	 */
	static Role createOrUpdateRole(String name, String uuid, String description, String[][] privilegesByVersion,
	        int appliedVersion, UserService userService, Role... inheritedRoles) {
		Role role = userService.getRole(name);
		boolean changed = role == null;
		int firstVersion = role == null ? 1 : appliedVersion + 1;
		if (role == null) {
			role = new Role(name, description);
			role.setUuid(uuid);
			role.setInheritedRoles(new HashSet<>(Arrays.asList(inheritedRoles)));
			role.setPrivileges(new HashSet<>());
			log.info("Creating the {} role", name);
		}
		for (int version = firstVersion; version <= privilegesByVersion.length; version++) {
			for (String privilegeName : privilegesByVersion[version - 1]) {
				boolean available = !GET_QUEUE_ENTRIES.equals(privilegeName)
				        || userService.getPrivilege(privilegeName) != null;
				if (available && !role.hasPrivilege(privilegeName)) {
					role.addPrivilege(getOrCreatePrivilege(privilegeName, userService));
					changed = true;
				}
			}
		}
		return changed ? userService.saveRole(role) : role;
	}
	
	/**
	 * Some privileges the roles need, such as "Edit Forms", are checked by frontend modules but not
	 * defined by any module on the server, so they are created here.
	 */
	private static Privilege getOrCreatePrivilege(String name, UserService userService) {
		Privilege privilege = userService.getPrivilege(name);
		if (privilege == null) {
			privilege = userService.savePrivilege(new Privilege(name, null));
		}
		return privilege;
	}
}
