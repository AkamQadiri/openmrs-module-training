/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.training.web.rest.resources;

import org.openmrs.api.context.Context;
import org.openmrs.module.webservices.rest.web.response.ResponseException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * Refuses an update made from an older version of a course, lesson or exercise, which would undo
 * what someone else saved since.
 */
@ResponseStatus(HttpStatus.CONFLICT)
public class ConflictException extends ResponseException {
	
	private static final long serialVersionUID = 1L;
	
	public ConflictException() {
		super(Context.getMessageSourceService().getMessage("training.version.conflict"));
	}
}
