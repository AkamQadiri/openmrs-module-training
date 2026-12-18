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

import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.apache.commons.lang3.StringUtils;
import org.openmrs.Obs;
import org.openmrs.api.APIException;
import org.openmrs.api.context.Context;
import org.openmrs.api.impl.BaseOpenmrsService;
import org.openmrs.module.training.api.TrainingMediaService;
import org.openmrs.module.training.api.TrainingRuleException;
import org.openmrs.module.training.api.util.TrainingMediaConstants;
import org.openmrs.obs.ComplexData;
import org.springframework.transaction.annotation.Transactional;

/**
 * Default implementation of {@link TrainingMediaService}.
 */
@Transactional
public class TrainingMediaServiceImpl extends BaseOpenmrsService implements TrainingMediaService {
	
	@Override
	public String uploadMedia(byte[] content, String filename, String mimeType) {
		if (!getAllowedMimeTypes().contains(mimeType)) {
			throw new TrainingRuleException("training.media.invalidFileType", mimeType);
		}
		long maxFileSize = getMaxFileSize();
		if (content.length > maxFileSize) {
			throw new TrainingRuleException("training.media.file.tooLarge", maxFileSize);
		}
		
		Obs obs = new Obs();
		obs.setConcept(Context.getConceptService().getConceptByUuid(TrainingMediaConstants.CONCEPT_UUID));
		obs.setPerson(Context.getAuthenticatedUser().getPerson());
		obs.setObsDatetime(new Date());
		obs.setComplexData(new ComplexData(filename, content));
		// The handler stores the file under a generated name, so the obs comment keeps the original one.
		obs.setComment(filename);
		return Context.getObsService().saveObs(obs, null).getUuid();
	}
	
	@Override
	@Transactional(readOnly = true)
	public Map<String, Object> getMediaInfo(String obsUuid) {
		Obs obs = Context.getObsService().getObsByUuid(obsUuid);
		if (!isTrainingMedia(obs)) {
			return null;
		}
		
		Map<String, Object> info = new HashMap<>();
		info.put("uuid", obs.getUuid());
		info.put("filename", obs.getComment());
		info.put("uploadDate", obs.getObsDatetime());
		info.put("uploadedBy", obs.getCreator().getUsername());
		return info;
	}
	
	@Override
	public void deleteMedia(String obsUuid) {
		Obs obs = Context.getObsService().getObsByUuid(obsUuid);
		if (!isTrainingMedia(obs)) {
			throw new APIException("training.media.notFound", new Object[] { obsUuid });
		}
		Context.getObsService().voidObs(obs, "Deleted training media");
	}
	
	private static boolean isTrainingMedia(Obs obs) {
		return obs != null && !obs.getVoided() && obs.isComplex()
		        && TrainingMediaConstants.CONCEPT_UUID.equals(obs.getConcept().getUuid());
	}
	
	private static List<String> getAllowedMimeTypes() {
		String value = Context.getAdministrationService().getGlobalProperty(TrainingMediaConstants.GP_ALLOWED_MIME_TYPES,
		    TrainingMediaConstants.DEFAULT_ALLOWED_MIME_TYPES);
		return Arrays.asList(StringUtils.split(value.replace(" ", ""), ','));
	}
	
	private static long getMaxFileSize() {
		String value = Context.getAdministrationService().getGlobalProperty(TrainingMediaConstants.GP_MAX_FILE_SIZE);
		return StringUtils.isBlank(value) ? TrainingMediaConstants.DEFAULT_MAX_FILE_SIZE : Long.parseLong(value.trim());
	}
}
