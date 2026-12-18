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

import java.io.IOException;
import java.io.InputStream;

import org.openmrs.annotation.Authorized;
import org.openmrs.api.OpenmrsService;
import org.openmrs.module.training.model.TrainingMedia;

/**
 * Stores the media files used in lessons. Each file has a {@link TrainingMedia} record, and the
 * file itself is kept in the training/media folder of the application data directory, named by the
 * record's uuid.
 */
public interface TrainingMediaService extends OpenmrsService {
	
	/**
	 * Checks the file against the allowed MIME types and the size limit in the module's global
	 * properties, and stores it. The file name keeps only its last part, without a path, and the
	 * content type only its type and subtype, in lowercase.
	 * 
	 * @param content the file's bytes
	 * @param filename the name of the uploaded file
	 * @param contentType the file's MIME type, which may have parameters such as
	 *            {@code audio/webm;codecs=opus}
	 * @return the record of the stored file
	 * @throws TrainingRuleException if the file type is not allowed, the file is too large, or the name
	 *             is blank or longer than 255 characters
	 */
	@Authorized(MANAGE_COURSES)
	TrainingMedia uploadTrainingMedia(byte[] content, String filename, String contentType);
	
	/**
	 * @return the largest file in bytes that can be uploaded, from the training.media.maxFileSize
	 *         global property
	 */
	@Authorized(MANAGE_COURSES)
	long getMaxFileSize();
	
	/**
	 * @return the media record with the given uuid, voided or not, or null if there is none
	 */
	@Authorized(GET_COURSES)
	TrainingMedia getTrainingMediaByUuid(String uuid);
	
	/**
	 * Opens the stored file of the media. The caller closes the stream.
	 * 
	 * @throws java.nio.file.NoSuchFileException if the file is missing, such as when the database was
	 *             restored without the application data directory
	 * @throws IOException if the file cannot be read
	 */
	@Authorized(GET_COURSES)
	InputStream getTrainingMediaContent(TrainingMedia media) throws IOException;
	
	/**
	 * Voids the media record with the reason. The file stays on the disk, as voided data stays in the
	 * database, but is no longer served.
	 */
	@Authorized(MANAGE_COURSES)
	TrainingMedia voidTrainingMedia(TrainingMedia media, String reason);
}
