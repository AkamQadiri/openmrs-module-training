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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.openmrs.Privilege;
import org.openmrs.Role;
import org.openmrs.api.UserService;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.api.util.TrainingRoleConstants;
import org.openmrs.test.jupiter.BaseModuleContextSensitiveTest;

public class TrainingModuleActivatorTest extends BaseModuleContextSensitiveTest {
	
	@Test
	public void started_shouldLetStudentsAndAnalystsSignInToO3() {
		new TrainingModuleActivator().started();
		
		assertTrue(Context.getUserService().getRole(TrainingRoleConstants.STUDENT).hasPrivilege("Get People"));
		assertTrue(Context.getUserService().getRole(TrainingRoleConstants.ANALYST).hasPrivilege("Get People"));
		assertTrue(Context.getUserService().getRole(TrainingRoleConstants.STUDENT).hasPrivilege("Get Providers"));
		assertTrue(Context.getUserService().getRole(TrainingRoleConstants.ANALYST).hasPrivilege("Get Providers"));
	}
	
	@Test
	public void started_shouldLetAnalystsFilterTheAssignedTrainingByRoleAndLocation() {
		new TrainingModuleActivator().started();
		
		assertTrue(Context.getUserService().getRole(TrainingRoleConstants.ANALYST).hasPrivilege("Get Roles"));
		assertTrue(Context.getUserService().getRole(TrainingRoleConstants.ANALYST).hasPrivilege("Get Locations"));
	}
	
	@Test
	public void started_shouldLetStudentsStartAVisitInO3() {
		new TrainingModuleActivator().started();
		
		Role student = Context.getUserService().getRole(TrainingRoleConstants.STUDENT);
		for (String privilege : new String[] { "Add Visits", "Get Visit Types", "Get Admission Locations", "Get Beds" }) {
			assertTrue(student.hasPrivilege(privilege), privilege);
		}
	}
	
	@Test
	public void started_shouldLetStudentsGetQueueEntriesOnlyWhereTheQueueModuleDefinesThePrivilege() {
		new TrainingModuleActivator().started();
		
		UserService userService = Context.getUserService();
		assertFalse(userService.getRole(TrainingRoleConstants.STUDENT).hasPrivilege("Get Queue Entries"));
		
		privilege("Get Queue Entries");
		Context.getAdministrationService().setGlobalProperty(TrainingModuleActivator.ROLE_VERSION_PROPERTY, "0");
		new TrainingModuleActivator().started();
		
		assertTrue(userService.getRole(TrainingRoleConstants.STUDENT).hasPrivilege("Get Queue Entries"));
	}
	
	@Test
	public void started_shouldGiveNoRoleThePrivilegesToAddEditOrDeletePeopleOrUsers() {
		new TrainingModuleActivator().started();
		
		UserService userService = Context.getUserService();
		for (String role : new String[] { TrainingRoleConstants.STUDENT, TrainingRoleConstants.ANALYST,
		        TrainingRoleConstants.INSTRUCTOR }) {
			for (String privilege : new String[] { "Add Users", "Edit Users", "Edit User Passwords", "Delete Users",
			        "Add People", "Edit People", "Delete People" }) {
				assertFalse(userService.getRole(role).hasPrivilege(privilege), role + " has " + privilege);
			}
		}
	}
	
	@Test
	public void started_shouldCreateTheRolesOnAFreshInstallAndRecordTheRoleVersion() {
		new TrainingModuleActivator().started();
		
		UserService userService = Context.getUserService();
		assertTrue(userService.getRole(TrainingRoleConstants.STUDENT).hasPrivilege("Take Training Courses"));
		assertTrue(userService.getRole(TrainingRoleConstants.INSTRUCTOR).hasPrivilege("Manage Training Courses"));
		assertEquals(String.valueOf(TrainingModuleActivator.ROLE_VERSION),
		    Context.getAdministrationService().getGlobalProperty(TrainingModuleActivator.ROLE_VERSION_PROPERTY));
	}
	
	@Test
	public void started_shouldKeepThePrivilegesAnAdministratorAddedOrTookAway() {
		UserService userService = Context.getUserService();
		new TrainingModuleActivator().started();
		Role instructor = userService.getRole(TrainingRoleConstants.INSTRUCTOR);
		instructor.addPrivilege(privilege("Edit Users"));
		instructor.removePrivilege(userService.getPrivilege("View People"));
		userService.saveRole(instructor);
		
		new TrainingModuleActivator().started();
		
		assertTrue(userService.getRole(TrainingRoleConstants.INSTRUCTOR).hasPrivilege("Edit Users"));
		assertFalse(userService.getRole(TrainingRoleConstants.INSTRUCTOR).hasPrivilege("View People"));
	}
	
	@Test
	public void started_shouldGiveTheExistingRolesTheMissingPrivilegesOncePerRoleVersion() {
		UserService userService = Context.getUserService();
		new TrainingModuleActivator().started();
		Role instructor = userService.getRole(TrainingRoleConstants.INSTRUCTOR);
		instructor.addPrivilege(privilege("Edit User Passwords"));
		instructor.removePrivilege(userService.getPrivilege("View People"));
		userService.saveRole(instructor);
		Context.getAdministrationService().setGlobalProperty(TrainingModuleActivator.ROLE_VERSION_PROPERTY, "0");
		
		new TrainingModuleActivator().started();
		
		assertTrue(userService.getRole(TrainingRoleConstants.INSTRUCTOR).hasPrivilege("View People"));
		assertTrue(userService.getRole(TrainingRoleConstants.INSTRUCTOR).hasPrivilege("Edit User Passwords"));
		instructor.removePrivilege(userService.getPrivilege("View People"));
		userService.saveRole(instructor);
		
		new TrainingModuleActivator().started();
		
		assertFalse(userService.getRole(TrainingRoleConstants.INSTRUCTOR).hasPrivilege("View People"));
	}
	
	@Test
	public void createOrUpdateRole_shouldGiveAnExistingRoleOnlyThePrivilegesOfTheNewerRoleVersions() {
		UserService userService = Context.getUserService();
		String[][] privilegesByVersion = { { "Get Providers", "Delete Observations" }, { "Get Locations" } };
		Role role = userService.saveRole(new Role("Trainee", "Existing"));
		
		TrainingModuleActivator.createOrUpdateRole(role.getRole(), role.getUuid(), role.getDescription(),
		    privilegesByVersion, 1, userService);
		
		assertTrue(userService.getRole("Trainee").hasPrivilege("Get Locations"));
		assertFalse(userService.getRole("Trainee").hasPrivilege("Delete Observations"));
	}
	
	@Test
	public void started_shouldStartWhateverRoleVersionTheAdministratorRecorded() {
		new TrainingModuleActivator().started();
		for (String version : new String[] { " ", "-1", String.valueOf(Integer.MAX_VALUE) }) {
			Context.getAdministrationService().setGlobalProperty(TrainingModuleActivator.ROLE_VERSION_PROPERTY, version);
			
			new TrainingModuleActivator().started();
		}
		
		assertTrue(Context.getUserService().getRole(TrainingRoleConstants.STUDENT).hasPrivilege("Get Providers"));
	}
	
	private static Privilege privilege(String name) {
		Privilege privilege = Context.getUserService().getPrivilege(name);
		return privilege != null ? privilege : Context.getUserService().savePrivilege(new Privilege(name, null));
	}
}
