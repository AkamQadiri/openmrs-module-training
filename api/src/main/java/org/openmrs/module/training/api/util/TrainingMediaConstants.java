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

/**
 * Where the module stores media files, and the settings that limit them.
 */
public final class TrainingMediaConstants {
	
	/** The folder in the application data directory that holds the media files. */
	public static final String MEDIA_FOLDER = "training/media";
	
	public static final String GP_MAX_FILE_SIZE = "training.media.maxFileSize";
	
	public static final long DEFAULT_MAX_FILE_SIZE = 50L * 1024 * 1024;
	
	public static final String GP_ALLOWED_MIME_TYPES = "training.media.allowedMimeTypes";
	
	/**
	 * SVG is left out because an SVG file can contain scripts, which would run when the file is opened
	 * from the server.
	 */
	public static final String DEFAULT_ALLOWED_MIME_TYPES = "image/jpeg,image/png,image/gif,image/webp,video/mp4,video/webm,"
	        + "application/pdf,audio/mpeg,audio/webm,audio/mp4,audio/ogg,text/vtt";
	
	private TrainingMediaConstants() {
	}
}
