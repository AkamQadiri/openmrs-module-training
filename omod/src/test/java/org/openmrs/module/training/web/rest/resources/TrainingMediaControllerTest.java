/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.training.web.rest.resources;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;

import org.junit.jupiter.api.Test;
import org.openmrs.api.APIAuthenticationException;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.api.util.TrainingMediaConstants;
import org.openmrs.module.webservices.rest.SimpleObject;
import org.openmrs.module.webservices.rest.web.response.IllegalRequestException;
import org.openmrs.module.webservices.rest.web.response.ObjectNotFoundException;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockMultipartFile;

public class TrainingMediaControllerTest extends BaseTrainingResourceTest {
	
	private static final byte[] PNG = { (byte) 0x89, 'P', 'N', 'G', 1, 2, 3 };
	
	@Test
	public void download_shouldServeTheUploadedFileToStudents() throws Exception {
		SimpleObject uploaded = upload("media", new MockMultipartFile("file", "chart 1.png", "image/png", PNG));
		assertEquals("chart 1.png", uploaded.get("filename"));
		assertEquals(PNG.length, ((Number) uploaded.get("size")).intValue());
		Context.becomeUser(STUDENT);
		
		MockHttpServletResponse response = download("media/" + uploaded.get("uuid"));
		
		assertArrayEquals(PNG, response.getContentAsByteArray());
		assertEquals("image/png", response.getContentType());
		assertEquals("nosniff", response.getHeader("X-Content-Type-Options"));
		assertEquals("sandbox", response.getHeader("Content-Security-Policy"));
		assertTrue(response.getHeader("Content-Disposition").startsWith("inline;"));
		assertTrue(response.getHeader("Content-Disposition").contains("UTF-8''chart%201.png"));
	}
	
	@Test
	public void delete_shouldStopServingTheFile() throws Exception {
		String uuid = upload("media", new MockMultipartFile("file", "chart.png", "image/png", PNG)).get("uuid");
		
		delete("media/" + uuid);
		
		assertThrows(ObjectNotFoundException.class, () -> download("media/" + uuid));
	}
	
	@Test
	public void upload_shouldRefuseAStudentBeforeReadingTheFile() {
		Context.becomeUser(STUDENT);
		
		assertThrows(APIAuthenticationException.class, () -> upload("media", new UnreadableFile(PNG)));
	}
	
	@Test
	public void upload_shouldRejectAFileLargerThanTheLimitBeforeReadingIt() {
		Context.getAdministrationService().setGlobalProperty(TrainingMediaConstants.GP_MAX_FILE_SIZE,
		    String.valueOf(PNG.length - 1));
		
		assertThrows(IllegalRequestException.class, () -> upload("media", new UnreadableFile(PNG)));
	}
	
	/**
	 * A file that fails the test if the controller reads it.
	 */
	private static class UnreadableFile extends MockMultipartFile {
		
		UnreadableFile(byte[] content) {
			super("file", "chart.png", "image/png", content);
		}
		
		@Override
		public byte[] getBytes() {
			throw new AssertionError("The file was read");
		}
		
		@Override
		public InputStream getInputStream() {
			throw new AssertionError("The file was read");
		}
	}
}
