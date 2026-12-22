/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module;

/**
 * Gives a module activator its daemon token, as core does when it starts the module, which tests do
 * not. In the package of {@link ModuleFactory}, which hands out tokens only there.
 */
public final class TrainingDaemonTokens {
	
	private TrainingDaemonTokens() {
	}
	
	public static void pass(ModuleActivator activator) {
		Module module = new Module("Training");
		module.setModuleId("training");
		module.setModuleActivator(activator);
		ModuleFactory.passDaemonToken(module);
	}
}
