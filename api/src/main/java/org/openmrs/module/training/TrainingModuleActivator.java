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
import java.util.HashSet;

import org.openmrs.GlobalProperty;
import org.openmrs.Privilege;
import org.openmrs.Role;
import org.openmrs.api.AdministrationService;
import org.openmrs.api.UserService;
import org.openmrs.api.context.Context;
import org.openmrs.module.BaseModuleActivator;
import org.openmrs.module.DaemonToken;
import org.openmrs.module.DaemonTokenAware;
import org.openmrs.module.training.api.util.TrainingDaemon;
import org.openmrs.module.training.api.util.TrainingPrivilegeConstants;
import org.openmrs.module.training.api.util.TrainingRoleConstants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Creates the training roles when the module starts. Existing roles get the privileges they lack
 * only once per {@link #ROLE_VERSION}, so that the privileges an administrator adds or takes away
 * stay.
 */
public class TrainingModuleActivator extends BaseModuleActivator implements DaemonTokenAware {
	
	private static final Logger log = LoggerFactory.getLogger(TrainingModuleActivator.class);
	
	/**
	 * Raise it when privileges are added below, so that the next start gives them once to the existing
	 * roles.
	 */
	static final int ROLE_VERSION = 1;
	
	/** The role version last applied to the existing roles; absent before the first. */
	static final String ROLE_VERSION_PROPERTY = "training.roleVersion";
	
	/**
	 * The O3 app shell treats a session without the user's person as signed out, and the REST module
	 * includes the person only for users with this privilege.
	 */
	private static final String SIGN_IN_TO_O3 = "Get People";
	
	/**
	 * Students practice in the same system they are trained on, so the role also grants what the
	 * exercises need: registering patients, recording observations, and building concepts and forms.
	 * Building them reads concept classes, datatypes, sources and map types, field types, and encounter
	 * types and roles, which needs only the privileges to get them.
	 */
	private static final String[] STUDENT_PRIVILEGES = { TrainingPrivilegeConstants.GET_COURSES,
	        TrainingPrivilegeConstants.TAKE_COURSES, SIGN_IN_TO_O3, "App: coreapps.systemAdministration",
	        "App: referenceapplication.legacyAdmin", "View Administration Functions", "App: adminui.configuremetadata",
	        "View Navigation Menu", "App: coreapps.findPatient", "App: coreapps.patientDashboard", "Get Users", "Get Visits",
	        "Add Patients", "Edit Patients", "Get Patients", "View Patients", "Add Observations", "Delete Observations",
	        "Edit Observations", "Get Observations", "View Observations", "Add Encounters", "Delete Encounters",
	        "Edit Encounters", "Get Encounter Roles", "Get Encounters", "Get Encounter Types", "View Encounter Types",
	        "View Encounters", "Get Concepts", "Manage Concepts", "Manage Concept Reference Terms", "View Concepts",
	        "View Concept Classes", "View Concept Datatypes", "View Concept Sources", "Get Concept Attribute Types",
	        "Get Concept Classes", "Get Concept Datatypes", "Get Concept Map Types", "Get Concept Reference Terms",
	        "Get Concept Sources", "App: formentryapp.forms", "Get Forms", "Edit Forms", "Manage Forms", "View Forms",
	        "View Unpublished Forms", "Preview Forms", "Get Field Types", "View Field Types" };
	
	/** Roles filter the report of assigned training. */
	private static final String[] ANALYST_PRIVILEGES = { TrainingPrivilegeConstants.GET_COURSES,
	        TrainingPrivilegeConstants.VIEW_ANALYTICS, SIGN_IN_TO_O3, "Get Users", "Get Roles" };
	
	/**
	 * Instructors also create student accounts, through the module, which adds the person and the user
	 * for them. The role has no privilege to add or edit people or users, since core lets whoever may
	 * add people edit any person, whoever may add users give them any role whose privileges they hold,
	 * and whoever may edit users change any user's password, an administrator's included.
	 */
	private static final String[] INSTRUCTOR_PRIVILEGES = { TrainingPrivilegeConstants.MANAGE_COURSES, "View Users",
	        "Get Providers", "Get People", "View People", "Get Roles", "Get Locations" };
	
	@Override
	public void setDaemonToken(DaemonToken token) {
		TrainingDaemon.setDaemonToken(token);
	}
	
	@Override
	public void started() {
		UserService userService = Context.getUserService();
		AdministrationService administrationService = Context.getAdministrationService();
		boolean update = Integer
		        .parseInt(administrationService.getGlobalProperty(ROLE_VERSION_PROPERTY, "0")) < ROLE_VERSION;
		Role student = createOrUpdateRole(TrainingRoleConstants.STUDENT, TrainingRoleConstants.STUDENT_UUID,
		    "Can view and take training courses", STUDENT_PRIVILEGES, update, userService);
		Role analyst = createOrUpdateRole(TrainingRoleConstants.ANALYST, TrainingRoleConstants.ANALYST_UUID,
		    "Can view training analytics", ANALYST_PRIVILEGES, update, userService);
		createOrUpdateRole(TrainingRoleConstants.INSTRUCTOR, TrainingRoleConstants.INSTRUCTOR_UUID,
		    "Can manage training content and view analytics", INSTRUCTOR_PRIVILEGES, update, userService, student, analyst);
		if (update) {
			administrationService.saveGlobalProperty(new GlobalProperty(ROLE_VERSION_PROPERTY, String.valueOf(ROLE_VERSION),
			        "The version of the training roles' privileges last applied to them"));
		}
		log.info("Started the training module");
	}
	
	/**
	 * Creates the role with the privileges listed, or, to apply a new role version, gives an existing
	 * one the privileges listed that it lacks.
	 */
	private Role createOrUpdateRole(String name, String uuid, String description, String[] privilegeNames, boolean update,
	        UserService userService, Role... inheritedRoles) {
		Role role = userService.getRole(name);
		if (role != null && !update) {
			return role;
		}
		boolean changed = role == null;
		if (role == null) {
			role = new Role(name, description);
			role.setUuid(uuid);
			role.setInheritedRoles(new HashSet<>(Arrays.asList(inheritedRoles)));
			role.setPrivileges(new HashSet<>());
			log.info("Creating the {} role", name);
		}
		
		for (String privilegeName : privilegeNames) {
			if (!role.hasPrivilege(privilegeName)) {
				role.addPrivilege(getOrCreatePrivilege(privilegeName, userService));
				changed = true;
			}
		}
		return changed ? userService.saveRole(role) : role;
	}
	
	/**
	 * Some privileges the roles need, such as "Edit Forms", are checked by frontend modules but not
	 * defined by any module on the server, so they are created here.
	 */
	private Privilege getOrCreatePrivilege(String name, UserService userService) {
		Privilege privilege = userService.getPrivilege(name);
		if (privilege == null) {
			privilege = userService.savePrivilege(new Privilege(name, null));
		}
		return privilege;
	}
}
