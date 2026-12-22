/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.training.model;

/**
 * What regrading the answers to an exercise did.
 */
public class ExerciseRegradeResult {
	
	private final int regraded;
	
	private final int changed;
	
	public ExerciseRegradeResult(int regraded, int changed) {
		this.regraded = regraded;
		this.changed = changed;
	}
	
	/**
	 * @return the number of attempts graded again
	 */
	public int getRegraded() {
		return regraded;
	}
	
	/**
	 * @return the number of attempts whose grade changed
	 */
	public int getChanged() {
		return changed;
	}
}
