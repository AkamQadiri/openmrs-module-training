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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.apache.commons.io.IOUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.api.impl.TrainingMediaServiceImpl;
import org.openmrs.module.training.api.util.TrainingMediaConstants;
import org.openmrs.module.training.model.TrainingMedia;
import org.openmrs.test.jupiter.BaseModuleContextSensitiveTest;
import org.openmrs.util.OpenmrsUtil;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

public class TrainingMediaServiceTest extends BaseModuleContextSensitiveTest {
	
	private static final byte[] PNG = { (byte) 0x89, 'P', 'N', 'G', 1, 2, 3 };
	
	private TrainingMediaService service;
	
	@BeforeEach
	public void setUp() {
		service = Context.getService(TrainingMediaService.class);
	}
	
	@Test
	public void uploadMedia_shouldStoreTheFileInTheApplicationDataDirectoryUnderTheMediaUuid() throws IOException {
		byte[] pdf = "%PDF-1.4 minimal".getBytes(StandardCharsets.US_ASCII);
		
		TrainingMedia media = service.uploadTrainingMedia(pdf, "handout.pdf", "application/pdf");
		
		TrainingMedia saved = service.getTrainingMediaByUuid(media.getUuid());
		assertEquals("handout.pdf", saved.getFilename());
		assertEquals("application/pdf", saved.getContentType());
		assertEquals(pdf.length, saved.getFileSize().longValue());
		assertArrayEquals(pdf, Files.readAllBytes(storedFile(media)));
		try (InputStream content = service.getTrainingMediaContent(saved)) {
			assertArrayEquals(pdf, IOUtils.toByteArray(content));
		}
	}
	
	@Test
	public void uploadMedia_shouldKeepOnlyTheNameOfAFilenameThatHoldsAPath() {
		TrainingMedia media = service.uploadTrainingMedia(PNG, "../../webapps/chart.png", "image/png");
		
		assertEquals("chart.png", media.getFilename());
		assertTrue(Files.exists(storedFile(media)));
		assertThrows(TrainingRuleException.class, () -> service.uploadTrainingMedia(PNG, "../", "image/png"));
	}
	
	@Test
	public void uploadMedia_shouldDeleteTheFileWhenTheTransactionRollsBack() {
		TrainingMedia media = service.uploadTrainingMedia(PNG, "chart.png", "image/png");
		assertTrue(Files.exists(storedFile(media)));
		
		TransactionSynchronizationManager.getSynchronizations().stream().filter(
		    synchronization -> synchronization.getClass().getName().startsWith(TrainingMediaServiceImpl.class.getName()))
		        .forEach(synchronization -> synchronization.afterCompletion(TransactionSynchronization.STATUS_ROLLED_BACK));
		
		assertFalse(Files.exists(storedFile(media)));
	}
	
	@Test
	public void uploadMedia_shouldRejectATypeThatIsNotAllowed() {
		byte[] page = "<script>alert(1)</script>".getBytes(StandardCharsets.US_ASCII);
		assertThrows(TrainingRuleException.class, () -> service.uploadTrainingMedia(page, "page.html", "text/html"));
	}
	
	@Test
	public void uploadMedia_shouldCheckAndStoreTheTypeWithoutItsParametersInLowercase() {
		TrainingMedia media = service.uploadTrainingMedia(PNG, "note.webm", "Audio/WebM; codecs=opus");
		
		assertEquals("audio/webm", media.getContentType());
	}
	
	@Test
	public void uploadMedia_shouldAllowATypeListedOnTheNextLineOfTheSetting() {
		Context.getAdministrationService().setGlobalProperty(TrainingMediaConstants.GP_ALLOWED_MIME_TYPES,
		    "image/png,\n\timage/jpeg");
		
		assertEquals("image/jpeg", service.uploadTrainingMedia(PNG, "photo.jpg", "image/jpeg").getContentType());
	}
	
	@Test
	public void uploadMedia_shouldRejectAFilenameWithAControlCharacter() {
		// The course archive schema refuses such a name, so the course could be exported but not imported.
		assertThrows(TrainingRuleException.class, () -> service.uploadTrainingMedia(PNG, "chart\u0007.png", "image/png"));
		assertThrows(TrainingRuleException.class, () -> service.uploadTrainingMedia(PNG, "chart\u0000.png", "image/png"));
	}
	
	@Test
	public void uploadMedia_shouldRejectAFileLargerThanTheLimit() {
		Context.getAdministrationService().setGlobalProperty(TrainingMediaConstants.GP_MAX_FILE_SIZE, "6");
		
		assertThrows(TrainingRuleException.class, () -> service.uploadTrainingMedia(PNG, "chart.png", "image/png"));
	}
	
	@Test
	public void voidMedia_shouldVoidTheRecordAndKeepTheFile() {
		TrainingMedia media = service.uploadTrainingMedia(PNG, "chart.png", "image/png");
		
		service.voidTrainingMedia(media, "Replaced");
		
		TrainingMedia voided = service.getTrainingMediaByUuid(media.getUuid());
		assertTrue(voided.getVoided());
		assertEquals("Replaced", voided.getVoidReason());
		assertTrue(Files.exists(storedFile(media)));
	}
	
	private static Path storedFile(TrainingMedia media) {
		return Paths.get(OpenmrsUtil.getApplicationDataDirectory(), "training", "media", media.getUuid());
	}
}
