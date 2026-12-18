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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.openmrs.module.training.api.TrainingCourseServiceTest.DAO_DATASET;
import static org.openmrs.module.training.api.TrainingCourseServiceTest.SERVICE_DATASET;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openmrs.Obs;
import org.openmrs.api.APIException;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.api.impl.TrainingMediaServiceImpl;
import org.openmrs.obs.ComplexObsHandler;
import org.openmrs.test.jupiter.BaseModuleContextSensitiveTest;
import org.openmrs.util.OpenmrsConstants;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

public class TrainingMediaServiceTest extends BaseModuleContextSensitiveTest {
	
	private static final byte[] PNG = { (byte) 0x89, 'P', 'N', 'G', 1, 2, 3 };
	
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
	public void uploadMedia_shouldKeepOnlyTheNameOfAFilenameThatHoldsAPath() {
		String uuid = service.uploadMedia(PNG, "../../webapps/chart.png", "image/png");
		
		assertEquals("chart.png", service.getMediaInfo(uuid).get("filename"));
		assertThrows(TrainingRuleException.class, () -> service.uploadMedia(PNG, "../", "image/png"));
	}
	
	@Test
	public void uploadMedia_shouldReplaceCharactersThatSomeFileSystemsRefuse() {
		String uuid = service.uploadMedia(PNG, "Screen Shot 10:30 <a|b>?\u0000.png", "image/png");
		
		assertEquals("Screen Shot 10_30 _a_b___.png", service.getMediaInfo(uuid).get("filename"));
	}
	
	@Test
	public void uploadMedia_shouldDeleteTheFileWhenTheTransactionRollsBack() {
		Obs obs = Context.getObsService().getObsByUuid(service.uploadMedia(PNG, "chart.png", "image/png"));
		String storedFile = obs.getValueComplex();
		assertTrue(hasStoredFile(obs, storedFile));
		
		TransactionSynchronizationManager.getSynchronizations().stream().filter(
		    synchronization -> synchronization.getClass().getName().startsWith(TrainingMediaServiceImpl.class.getName()))
		        .forEach(synchronization -> synchronization.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));
		
		assertFalse(hasStoredFile(obs, storedFile));
	}
	
	/**
	 * Whether the handler can read the stored file. It asks through a new obs, because purging also
	 * changes the obs it purges.
	 */
	private static boolean hasStoredFile(Obs obs, String storedFile) {
		Obs probe = new Obs();
		probe.setConcept(obs.getConcept());
		probe.setValueComplex(storedFile);
		try {
			Obs loaded = Context.getObsService().getHandler(probe).getObs(probe, ComplexObsHandler.RAW_VIEW);
			return loaded.getComplexData() != null && loaded.getComplexData().getData() != null;
		}
		catch (APIException | IllegalArgumentException e) {
			// Core 2.8 throws when the file is missing, where core 2.6 returns no data.
			return false;
		}
	}
	
	@Test
	public void uploadMedia_shouldRejectATypeThatIsNotAllowed() {
		byte[] page = "<script>alert(1)</script>".getBytes(StandardCharsets.US_ASCII);
		assertThrows(TrainingRuleException.class, () -> service.uploadMedia(page, "page.html", "text/html"));
	}
}
