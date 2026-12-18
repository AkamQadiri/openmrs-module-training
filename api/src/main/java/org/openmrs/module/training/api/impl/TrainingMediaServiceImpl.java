/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.training.api.impl;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.openmrs.api.APIException;
import org.openmrs.api.context.Context;
import org.openmrs.api.impl.BaseOpenmrsService;
import org.openmrs.module.training.api.TrainingMediaService;
import org.openmrs.module.training.api.TrainingRuleException;
import org.openmrs.module.training.api.dao.TrainingMediaDao;
import org.openmrs.module.training.api.util.TrainingMediaConstants;
import org.openmrs.module.training.model.TrainingMedia;
import org.openmrs.util.OpenmrsUtil;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationAdapter;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Default implementation of {@link TrainingMediaService}.
 */
@Transactional
public class TrainingMediaServiceImpl extends BaseOpenmrsService implements TrainingMediaService {
	
	private static final int MAX_FILENAME_LENGTH = 255;
	
	private TrainingMediaDao dao;
	
	public void setDao(TrainingMediaDao dao) {
		this.dao = dao;
	}
	
	@Override
	public TrainingMedia uploadTrainingMedia(byte[] content, String filename, String contentType) {
		String type = StringUtils.substringBefore(StringUtils.defaultString(contentType), ";").trim()
		        .toLowerCase(Locale.ROOT);
		if (!getAllowedMimeTypes().contains(type)) {
			throw new TrainingRuleException("training.media.invalidFileType", contentType);
		}
		long maxFileSize = getMaxFileSize();
		if (content.length > maxFileSize) {
			throw new TrainingRuleException("training.media.file.tooLarge", maxFileSize);
		}
		// Checked before getName, which throws on a NUL character.
		if (StringUtils.defaultString(filename).chars().anyMatch(Character::isISOControl)) {
			throw new TrainingRuleException("training.media.invalidFilename", filename);
		}
		String name = FilenameUtils.getName(StringUtils.defaultString(filename)).trim();
		if (name.isEmpty() || name.length() > MAX_FILENAME_LENGTH) {
			throw new TrainingRuleException("training.media.invalidFilename", filename);
		}
		
		TrainingMedia media = new TrainingMedia();
		media.setFilename(name);
		media.setContentType(type);
		media.setFileSize((long) content.length);
		dao.saveTrainingMedia(media);
		
		Path file = getMediaFile(media);
		deleteFileOnRollback(file);
		try {
			Files.write(file, content, StandardOpenOption.CREATE_NEW);
		}
		catch (IOException e) {
			throw new APIException("training.media.storeFailed", new Object[] { media.getUuid() }, e);
		}
		return media;
	}
	
	@Override
	@Transactional(readOnly = true)
	public long getMaxFileSize() {
		String value = Context.getAdministrationService().getGlobalProperty(TrainingMediaConstants.GP_MAX_FILE_SIZE);
		return StringUtils.isBlank(value) ? TrainingMediaConstants.DEFAULT_MAX_FILE_SIZE : Long.parseLong(value.trim());
	}
	
	@Override
	@Transactional(readOnly = true)
	public TrainingMedia getTrainingMediaByUuid(String uuid) {
		return dao.getTrainingMediaByUuid(uuid);
	}
	
	@Override
	@Transactional(readOnly = true)
	public InputStream getTrainingMediaContent(TrainingMedia media) throws IOException {
		return Files.newInputStream(getMediaFile(media));
	}
	
	@Override
	public TrainingMedia voidTrainingMedia(TrainingMedia media, String reason) {
		return dao.saveTrainingMedia(media);
	}
	
	/**
	 * A rollback removes only the record, so for instance a course import that fails would otherwise
	 * leave the files of the media it stored.
	 */
	private static void deleteFileOnRollback(Path file) {
		if (!TransactionSynchronizationManager.isSynchronizationActive()) {
			return;
		}
		TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronizationAdapter() {
			
			@Override
			public void afterCompletion(int status) {
				if (status == STATUS_ROLLED_BACK) {
					try {
						Files.deleteIfExists(file);
					}
					catch (IOException e) {
						throw new APIException("training.media.deleteFailed", new Object[] { file }, e);
					}
				}
			}
		});
	}
	
	/**
	 * The file is named by the media's uuid, never by the uploaded file's name.
	 */
	private static Path getMediaFile(TrainingMedia media) {
		Path folder = OpenmrsUtil.getDirectoryInApplicationDataDirectory(TrainingMediaConstants.MEDIA_FOLDER).toPath()
		        .toAbsolutePath().normalize();
		Path file = folder.resolve(media.getUuid()).normalize();
		// Core gives new records a random uuid, but a uuid set otherwise could hold a path.
		if (!folder.equals(file.getParent())) {
			throw new APIException("training.media.invalidUuid", new Object[] { media.getUuid() });
		}
		return file;
	}
	
	private static List<String> getAllowedMimeTypes() {
		String value = Context.getAdministrationService().getGlobalProperty(TrainingMediaConstants.GP_ALLOWED_MIME_TYPES,
		    TrainingMediaConstants.DEFAULT_ALLOWED_MIME_TYPES);
		return Arrays.asList(StringUtils.split(value.toLowerCase(Locale.ROOT), ", \t\r\n"));
	}
}
