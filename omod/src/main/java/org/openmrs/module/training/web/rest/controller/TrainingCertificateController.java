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

import java.awt.ComponentOrientation;
import java.text.DateFormat;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import javax.servlet.http.HttpServletRequest;

import org.apache.commons.lang3.StringUtils;
import org.openmrs.api.context.Context;
import org.openmrs.module.training.api.TrainingEnrollmentService;
import org.openmrs.module.training.model.Certificate;
import org.openmrs.module.webservices.rest.web.RestConstants;
import org.openmrs.module.webservices.rest.web.v1_0.controller.BaseRestController;
import org.openmrs.util.LocaleUtility;
import org.openmrs.util.PrivilegeConstants;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.util.HtmlUtils;

/**
 * The page where anyone, such as an employer the student showed a certificate to, checks it by its
 * verification code without signing in. The module serves the page itself, because the O3 frontend
 * sends a visitor who is not signed in to the login page.
 */
@Controller
@RequestMapping("/rest/" + RestConstants.VERSION_1 + "/training/certificate")
public class TrainingCertificateController extends BaseRestController {
	
	private static final String STYLES = "body{font-family:'IBM Plex Sans',Helvetica,Arial,sans-serif;background:#f4f4f4;"
	        + "color:#161616;margin:0;padding:2rem 1rem}main{max-width:36rem;margin:auto;background:#fff;"
	        + "border:1px solid #e0e0e0;padding:1.5rem}h1{font-size:1.75rem;font-weight:400;margin-top:0}"
	        + "label{display:block;margin-bottom:.5rem}form{margin-bottom:1.5rem}"
	        + "input,button{font:inherit;padding:.5rem;border:1px solid #6f6f6f;box-sizing:border-box}"
	        + "button{background:#005d5d;border-color:#005d5d;color:#fff;padding-inline:1rem}"
	        + "dt{color:#525252;margin-top:1rem}dd{margin:0}.status{font-weight:600}";
	
	/**
	 * @param code the verification code, or null to show only the field for it
	 */
	@RequestMapping(method = RequestMethod.GET, produces = MediaType.TEXT_HTML_VALUE + ";charset=UTF-8")
	@ResponseBody
	public String getPage(@RequestParam(value = "code", required = false) String code, HttpServletRequest request) {
		Locale locale = getLocale(request);
		String title = text("title", locale);
		String direction = ComponentOrientation.getOrientation(locale).isLeftToRight() ? "ltr" : "rtl";
		return "<!DOCTYPE html><html lang=\"" + escape(locale.toLanguageTag()) + "\" dir=\"" + direction
		        + "\"><head><meta charset=\"UTF-8\"><meta name=\"viewport\" content=\"width=device-width\">"
		        + "<meta name=\"robots\" content=\"noindex\"><title>" + title + "</title><style>" + STYLES
		        + "</style></head><body><main><h1>" + title + "</h1><form><label for=\"code\">" + text("code", locale)
		        + "</label><input id=\"code\" name=\"code\" required autocomplete=\"off\" value=\""
		        + escape(StringUtils.defaultString(code)) + "\"> <button>" + text("check", locale) + "</button></form>"
		        + (StringUtils.isBlank(code) ? "" : getResult(code, locale)) + "</main></body></html>";
	}
	
	/**
	 * @return the first of the browser's languages that the server has. Spring's own choice is the one
	 *         that a cookie holds for signed-in users.
	 */
	private static Locale getLocale(HttpServletRequest request) {
		try {
			// The server's languages are global properties, which visitors may not read.
			Context.addProxyPrivilege(PrivilegeConstants.GET_GLOBAL_PROPERTIES);
			List<Locale> allowed = Context.getAdministrationService().getAllowedLocales();
			return Collections.list(request.getLocales()).stream()
			        .flatMap(asked -> allowed.stream().filter(locale -> locale.getLanguage().equals(asked.getLanguage()))
			                // The one for the same country first.
			                .sorted(Comparator.comparing(locale -> !locale.equals(asked))))
			        .findFirst().orElseGet(LocaleUtility::getDefaultLocale);
		}
		finally {
			Context.removeProxyPrivilege(PrivilegeConstants.GET_GLOBAL_PROPERTIES);
		}
	}
	
	private static String getResult(String code, Locale locale) {
		Certificate certificate = Context.getService(TrainingEnrollmentService.class).getCertificate(code, locale);
		if (certificate == null) {
			return "<p class=\"status\">" + text("notFound", locale) + "</p>";
		}
		StringBuilder result = new StringBuilder("<p class=\"status\">")
		        .append(text("status." + certificate.getStatus().name(), locale)).append("</p><dl>");
		appendRow(result, text("student", locale), certificate.getStudentName());
		appendRow(result, text("course", locale), certificate.getCourseName());
		appendRow(result, text("dateCompleted", locale),
		    DateFormat.getDateInstance(DateFormat.LONG, locale).format(certificate.getDateCompleted()));
		if (certificate.getDateExpires() != null) {
			appendRow(result, text("dateExpires", locale),
			    DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).withLocale(locale).format(certificate.getDateExpires()));
		}
		return result.append("</dl>").toString();
	}
	
	private static void appendRow(StringBuilder result, String label, String value) {
		result.append("<dt>").append(label).append("</dt><dd dir=\"auto\">").append(escape(value)).append("</dd>");
	}
	
	private static String text(String key, Locale locale) {
		return escape(Context.getMessageSourceService().getMessage("training.certificate.page." + key, null, locale));
	}
	
	private static String escape(String text) {
		return HtmlUtils.htmlEscape(text, "UTF-8");
	}
}
