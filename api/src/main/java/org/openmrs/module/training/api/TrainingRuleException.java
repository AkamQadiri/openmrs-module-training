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

import org.openmrs.api.APIException;

/**
 * Thrown when a request breaks a rule of the training workflow, such as starting a module before
 * the required modules before it are completed. The caller can fix the request; it is not an error
 * of the system.
 */
public class TrainingRuleException extends APIException {
	
	private static final long serialVersionUID = 1L;
	
	/**
	 * @param messageKey the key of the localized message
	 * @param parameters the values for the message's placeholders
	 */
	public TrainingRuleException(String messageKey, Object... parameters) {
		super(messageKey, parameters);
	}
}
