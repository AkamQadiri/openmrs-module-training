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

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.api.util.TrainingRoleConstants;
import org.openmrs.test.jupiter.BaseModuleContextSensitiveTest;

public class TrainingModuleActivatorTest extends BaseModuleContextSensitiveTest {
	
	@Test
	public void started_shouldLetStudentsAndAnalystsSignInToO3() {
		// The datasets hold the media concept, which the activator would otherwise create from server metadata.
		executeDataSet("org/openmrs/module/training/include/TrainingDaoTestDataset.xml");
		executeDataSet("org/openmrs/module/training/include/TrainingServiceTestDataset.xml");
		new TrainingModuleActivator().started();
		
		assertTrue(Context.getUserService().getRole(TrainingRoleConstants.STUDENT).hasPrivilege("Get People"));
		assertTrue(Context.getUserService().getRole(TrainingRoleConstants.ANALYST).hasPrivilege("Get People"));
	}
}
