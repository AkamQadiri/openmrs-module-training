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
 * Where the certificate of a completed course stands.
 */
public enum CertificateStatus {
	VALID,
	/** The last day it was valid has passed. */
	EXPIRED,
	/** A manager took it back. */
	REVOKED,
	/** The score was below the pass mark, so there is no certificate. */
	NOT_PASSED
}
