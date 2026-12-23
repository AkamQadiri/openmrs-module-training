/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.training;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.InputStream;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.xpath.XPathFactory;

import org.junit.jupiter.api.Test;
import org.openmrs.module.training.api.util.TrainingMediaConstants;
import org.w3c.dom.Document;

/**
 * Core creates the global properties from config.xml when the module starts, so the code's
 * defaults, which apply only once a property is deleted, must match them.
 */
public class ConfigXmlTest {
	
	@Test
	public void globalPropertyDefaults_shouldMatchTheCodesDefaults() throws Exception {
		assertEquals(TrainingMediaConstants.DEFAULT_ALLOWED_MIME_TYPES,
		    defaultValue(TrainingMediaConstants.GP_ALLOWED_MIME_TYPES));
		assertEquals(String.valueOf(TrainingMediaConstants.DEFAULT_MAX_FILE_SIZE),
		    defaultValue(TrainingMediaConstants.GP_MAX_FILE_SIZE));
	}
	
	private String defaultValue(String property) throws Exception {
		DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
		factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", false);
		factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
		try (InputStream config = getClass().getResourceAsStream("/config.xml")) {
			Document document = factory.newDocumentBuilder().parse(config);
			return XPathFactory.newInstance().newXPath()
			        .evaluate("/module/globalProperty[property='" + property + "']/defaultValue", document);
		}
	}
}
