/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.training.web.rest.controller;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Paths;

import org.junit.jupiter.api.Test;
import org.openmrs.api.APIAuthenticationException;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.api.util.TrainingMediaConstants;
import org.openmrs.module.training.web.rest.BaseTrainingResourceTest;
import org.openmrs.module.webservices.rest.SimpleObject;
import org.openmrs.module.webservices.rest.web.response.IllegalRequestException;
import org.openmrs.module.webservices.rest.web.response.ObjectNotFoundException;
import org.openmrs.util.OpenmrsUtil;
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
		assertEquals(200, response.getStatus());
		assertEquals("bytes", response.getHeader("Accept-Ranges"));
		assertEquals("image/png", response.getContentType());
		assertEquals("nosniff", response.getHeader("X-Content-Type-Options"));
		assertEquals("sandbox", response.getHeader("Content-Security-Policy"));
		assertTrue(response.getHeader("Content-Disposition").startsWith("inline;"));
		assertTrue(response.getHeader("Content-Disposition").contains("UTF-8''chart%201.png"));
	}
	
	@Test
	public void download_shouldServeAFileForSavingWhenAsked() throws Exception {
		String uuid = upload("media", new MockMultipartFile("file", "chart.png", "image/png", PNG)).get("uuid");
		
		MockHttpServletResponse response = download("media/" + uuid + "?download=true");
		
		assertTrue(response.getHeader("Content-Disposition").startsWith("attachment;"));
		assertArrayEquals(PNG, response.getContentAsByteArray());
	}
	
	@Test
	public void download_shouldServeAPdfOutsideTheSandboxSoThatBrowsersShowIt() throws Exception {
		String uuid = upload("media", new MockMultipartFile("file", "guide.pdf", "application/pdf", PNG)).get("uuid");
		
		MockHttpServletResponse response = download("media/" + uuid);
		
		assertEquals("application/pdf", response.getContentType());
		assertNull(response.getHeader("Content-Security-Policy"));
		assertEquals("nosniff", response.getHeader("X-Content-Type-Options"));
	}
	
	@Test
	public void download_shouldServeTheRequestedRange() throws Exception {
		String uuid = upload("media", new MockMultipartFile("file", "clip.mp4", "video/mp4", PNG)).get("uuid");
		
		MockHttpServletResponse response = download("media/" + uuid, "bytes=2-4");
		
		assertEquals(206, response.getStatus());
		assertEquals("bytes 2-4/7", response.getHeader("Content-Range"));
		assertEquals(3, response.getContentLength());
		assertArrayEquals(new byte[] { 'N', 'G', 1 }, response.getContentAsByteArray());
	}
	
	@Test
	public void download_shouldRefuseARangeThatStartsAfterTheEnd() throws Exception {
		String uuid = upload("media", new MockMultipartFile("file", "clip.mp4", "video/mp4", PNG)).get("uuid");
		
		MockHttpServletResponse response = download("media/" + uuid, "bytes=7-");
		
		assertEquals(416, response.getStatus());
		assertEquals("bytes */7", response.getHeader("Content-Range"));
		assertEquals(0, response.getContentAsByteArray().length);
	}
	
	@Test
	public void download_shouldServeTheWholeFileForARangeInAnotherUnit() throws Exception {
		String uuid = upload("media", new MockMultipartFile("file", "clip.mp4", "video/mp4", PNG)).get("uuid");
		
		MockHttpServletResponse response = download("media/" + uuid, "items=0-1");
		
		assertEquals(200, response.getStatus());
		assertArrayEquals(PNG, response.getContentAsByteArray());
	}
	
	@Test
	public void download_shouldAnswerNotFoundWhenTheFileIsMissing() throws Exception {
		String uuid = upload("media", new MockMultipartFile("file", "chart.png", "image/png", PNG)).get("uuid");
		Files.delete(Paths.get(OpenmrsUtil.getApplicationDataDirectory(), "training", "media", uuid));
		
		assertThrows(ObjectNotFoundException.class, () -> download("media/" + uuid));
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
