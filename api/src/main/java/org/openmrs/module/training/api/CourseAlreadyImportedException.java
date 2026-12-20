/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.training.api;

/**
 * Thrown when something in a course archive already has its uuid on this server, mostly because the
 * course was imported before. The archive can then be imported as a copy.
 */
public class CourseAlreadyImportedException extends TrainingRuleException {
	
	private static final long serialVersionUID = 1L;
	
	/**
	 * @param uuid the uuid that is taken
	 */
	public CourseAlreadyImportedException(String uuid) {
		super("training.course.archive.uuidTaken", uuid);
	}
}
