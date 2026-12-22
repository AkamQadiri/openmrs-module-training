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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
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
	}
	
	@Test
	public void started_shouldLetAnalystsFilterTheAssignedTrainingByRole() {
		new TrainingModuleActivator().started();
		
		assertTrue(Context.getUserService().getRole(TrainingRoleConstants.ANALYST).hasPrivilege("Get Roles"));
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
}
