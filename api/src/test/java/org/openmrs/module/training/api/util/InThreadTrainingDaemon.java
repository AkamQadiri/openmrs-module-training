/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.training.api.util;

import java.util.function.Supplier;

import org.openmrs.api.context.Context;
import org.openmrs.api.context.UserContext;
import org.openmrs.api.context.UsernamePasswordCredentials;
import org.springframework.test.util.AopTestUtils;

/**
 * Runs the work of a {@link TrainingDaemon} in the test's thread, since the daemon thread has a
 * transaction of its own, which cannot see the test's data, as a test does not commit it. The work
 * runs in a user context of its own, as the test data's superuser, so that it does not run as the
 * caller, as in a daemon thread.
 */
public class InThreadTrainingDaemon extends TrainingDaemon {
	
	private int runs;
	
	/** Allows the test's transaction, which the work joins. */
	@Override
	public void requireNoTransaction() {
	}
	
	@Override
	public <T> T runAndWait(Supplier<T> work) {
		runs++;
		UserContext caller = Context.getUserContext();
		try {
			Context.setUserContext(new UserContext(Context.getAuthenticationScheme()));
			Context.authenticate(new UsernamePasswordCredentials("admin", "test"));
			return work.get();
		}
		finally {
			Context.setUserContext(caller);
		}
	}
	
	/**
	 * @return how many times work was run
	 */
	public int getRuns() {
		return runs;
	}
	
	/**
	 * @return the implementation behind the service's proxies, which a test gives this daemon
	 */
	public static <T> T implementationOf(Object service) {
		return AopTestUtils.getUltimateTargetObject(service);
	}
	
	/**
	 * @return the daemon the services get outside tests
	 */
	public static TrainingDaemon realDaemon() {
		return Context.getRegisteredComponent("trainingDaemon", TrainingDaemon.class);
	}
}
