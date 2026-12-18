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
import java.util.Locale;

import org.openmrs.ConceptClass;
import org.openmrs.ConceptComplex;
import org.openmrs.ConceptDatatype;
import org.openmrs.ConceptDescription;
import org.openmrs.ConceptName;
import org.openmrs.Privilege;
import org.openmrs.Role;
import org.openmrs.api.ConceptNameType;
import org.openmrs.api.ConceptService;
import org.openmrs.api.UserService;
import org.openmrs.api.context.Context;
import org.openmrs.module.BaseModuleActivator;
import org.openmrs.module.training.api.util.TrainingMediaConstants;
import org.openmrs.module.training.api.util.TrainingPrivilegeConstants;
import org.openmrs.module.training.api.util.TrainingRoleConstants;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Creates the training roles and the concept for training media when the module starts, if they do
 * not exist yet.
 */
public class TrainingModuleActivator extends BaseModuleActivator {
	
	private static final Logger log = LoggerFactory.getLogger(TrainingModuleActivator.class);
	
	/**
	 * The O3 app shell treats a session without the user's person as signed out, and the REST module
	 * includes the person only for users with this privilege.
	 */
	private static final String SIGN_IN_TO_O3 = "Get People";
	
	/**
	 * Students practice in the same system they are trained on, so the role also grants what the
	 * exercises need: registering patients, recording observations, and building concepts and forms.
	 */
	private static final String[] STUDENT_PRIVILEGES = { TrainingPrivilegeConstants.GET_COURSES,
	        TrainingPrivilegeConstants.TAKE_COURSES, SIGN_IN_TO_O3, "App: coreapps.systemAdministration",
	        "App: referenceapplication.legacyAdmin", "View Administration Functions", "App: adminui.configuremetadata",
	        "View Navigation Menu", "App: coreapps.findPatient", "App: coreapps.patientDashboard", "Get Users", "Get Visits",
	        "Add Patients", "Delete Patients", "Edit Patients", "Get Patients", "View Patients", "Add Observations",
	        "Delete Observations", "Edit Observations", "Get Observations", "View Observations", "Add Encounters",
	        "Delete Encounters", "Edit Encounters", "Get Encounter Roles", "Get Encounters", "Get Encounter Types",
	        "Manage Encounter Roles", "Manage Encounter Types", "View Encounter Types", "View Encounters", "Get Concepts",
	        "Manage Concepts", "Manage Concept Attribute Types", "Manage Concept Classes", "Manage Concept Datatypes",
	        "Manage Concept Map Types", "Manage Concept Name tags", "Manage Concept Reference Terms",
	        "Manage Concept Sources", "Manage Concept Stop Words", "View Concepts", "View Concept Classes",
	        "View Concept Datatypes", "View Concept Sources", "Get Concept Attribute Types", "Get Concept Classes",
	        "Get Concept Datatypes", "Get Concept Map Types", "Get Concept Reference Terms", "Get Concept Sources",
	        "App: formentryapp.forms", "Get Forms", "Edit Forms", "Manage Forms", "View Forms", "View Unpublished Forms",
	        "Preview Forms", "Get Field Types", "Manage Field Types", "View Field Types" };
	
	private static final String[] ANALYST_PRIVILEGES = { TrainingPrivilegeConstants.GET_COURSES,
	        TrainingPrivilegeConstants.VIEW_ANALYTICS, SIGN_IN_TO_O3, "Get Users" };
	
	/** Instructors also create student accounts. */
	private static final String[] INSTRUCTOR_PRIVILEGES = { TrainingPrivilegeConstants.MANAGE_COURSES, "Add Users",
	        "Delete Users", "Edit Users", "View Users", "Edit User Passwords", "Provider Management API",
	        "Provider Management - Admin", "Manage Providers", "Get Providers", "Add People", "Delete People", "Edit People",
	        "Get People", "View People", "Get Roles", "Get Locations" };
	
	@Override
	public void started() {
		UserService userService = Context.getUserService();
		Role student = ensureRoleExists(TrainingRoleConstants.STUDENT, TrainingRoleConstants.STUDENT_UUID,
		    "Can view and take training courses", STUDENT_PRIVILEGES, userService);
		Role analyst = ensureRoleExists(TrainingRoleConstants.ANALYST, TrainingRoleConstants.ANALYST_UUID,
		    "Can view training analytics", ANALYST_PRIVILEGES, userService);
		ensureRoleExists(TrainingRoleConstants.INSTRUCTOR, TrainingRoleConstants.INSTRUCTOR_UUID,
		    "Can manage training content and view analytics", INSTRUCTOR_PRIVILEGES, userService, student, analyst);
		ensureMediaConceptExists();
		log.info("Started the training module");
	}
	
	private Role ensureRoleExists(String name, String uuid, String description, String[] privilegeNames,
	        UserService userService, Role... inheritedRoles) {
		Role role = userService.getRole(name);
		if (role != null) {
			return role;
		}
		
		role = new Role(name, description);
		role.setUuid(uuid);
		role.setInheritedRoles(new HashSet<>(Arrays.asList(inheritedRoles)));
		for (String privilegeName : privilegeNames) {
			role.addPrivilege(getOrCreatePrivilege(privilegeName, userService));
		}
		log.info("Creating the {} role", name);
		return userService.saveRole(role);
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
	
	private void ensureMediaConceptExists() {
		ConceptService conceptService = Context.getConceptService();
		if (conceptService.getConceptByUuid(TrainingMediaConstants.CONCEPT_UUID) != null) {
			return;
		}
		
		ConceptDatatype complex = conceptService.getConceptDatatypeByUuid(ConceptDatatype.COMPLEX_UUID);
		ConceptClass misc = conceptService.getConceptClassByUuid(ConceptClass.MISC_UUID);
		
		ConceptComplex concept = new ConceptComplex();
		concept.setUuid(TrainingMediaConstants.CONCEPT_UUID);
		concept.setDatatype(complex);
		concept.setConceptClass(misc);
		concept.setSet(false);
		concept.setHandler("BinaryDataHandler");
		
		ConceptName name = new ConceptName("Training Media", Locale.ENGLISH);
		name.setLocalePreferred(true);
		name.setConceptNameType(ConceptNameType.FULLY_SPECIFIED);
		concept.addName(name);
		concept.addDescription(new ConceptDescription("Complex obs for training module media files", Locale.ENGLISH));
		
		log.info("Creating the training media concept");
		conceptService.saveConcept(concept);
	}
}
