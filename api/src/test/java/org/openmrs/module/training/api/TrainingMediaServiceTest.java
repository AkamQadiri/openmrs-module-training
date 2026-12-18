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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.openmrs.module.training.api.TrainingCourseServiceTest.DAO_DATASET;
import static org.openmrs.module.training.api.TrainingCourseServiceTest.SERVICE_DATASET;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openmrs.api.context.Context;
import org.openmrs.test.jupiter.BaseModuleContextSensitiveTest;
import org.openmrs.util.OpenmrsConstants;

public class TrainingMediaServiceTest extends BaseModuleContextSensitiveTest {
	
	private TrainingMediaService service;
	
	@BeforeEach
	public void setUp() {
		executeDataSet(DAO_DATASET);
		executeDataSet(SERVICE_DATASET);
		// Relative to the application data directory: core 2.8 stores complex obs only inside it.
		Context.getAdministrationService().setGlobalProperty(OpenmrsConstants.GLOBAL_PROPERTY_COMPLEX_OBS_DIR,
		    "training_test_complex_obs");
		service = Context.getService(TrainingMediaService.class);
	}
	
	@Test
	public void uploadMedia_shouldStoreAFileThatIsNotAnImage() {
		byte[] pdf = "%PDF-1.4 minimal".getBytes(StandardCharsets.US_ASCII);
		
		String uuid = service.uploadMedia(pdf, "handout.pdf", "application/pdf");
		
		assertEquals("handout.pdf", service.getMediaInfo(uuid).get("filename"));
	}
	
	@Test
	public void uploadMedia_shouldRejectATypeThatIsNotAllowed() {
		byte[] page = "<script>alert(1)</script>".getBytes(StandardCharsets.US_ASCII);
		assertThrows(TrainingRuleException.class, () -> service.uploadMedia(page, "page.html", "text/html"));
	}
}
