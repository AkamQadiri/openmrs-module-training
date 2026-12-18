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

import static org.openmrs.module.training.api.util.TrainingPrivilegeConstants.GET_COURSES;
import static org.openmrs.module.training.api.util.TrainingPrivilegeConstants.MANAGE_COURSES;

import java.util.Map;

import org.openmrs.annotation.Authorized;
import org.openmrs.api.OpenmrsService;

/**
 * Stores the media files used in lessons as complex obs on the uploading user.
 */
public interface TrainingMediaService extends OpenmrsService {
	
	/**
	 * Checks the file against the allowed MIME types and the size limit in the module's global
	 * properties, and stores it.
	 * 
	 * @return the uuid of the obs that holds the file
	 * @throws TrainingRuleException if the file type is not allowed or the file is too large
	 */
	@Authorized(MANAGE_COURSES)
	String uploadMedia(byte[] content, String filename, String mimeType);
	
	/**
	 * @return the media's uuid, file name, upload date and uploader, or null if the uuid does not
	 *         belong to training media
	 */
	@Authorized(GET_COURSES)
	Map<String, Object> getMediaInfo(String obsUuid);
	
	/**
	 * Voids the obs that holds the media.
	 * 
	 * @throws org.openmrs.api.APIException if the uuid does not belong to training media
	 */
	@Authorized(MANAGE_COURSES)
	void deleteMedia(String obsUuid);
}
