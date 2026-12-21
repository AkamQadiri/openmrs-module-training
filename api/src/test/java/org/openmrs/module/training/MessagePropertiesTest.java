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
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/**
 * Checks the message files against the English one. Core reads them as UTF-8 and formats a message
 * with {@link MessageFormat} only when it is given arguments, so an apostrophe is {@code ''} in a
 * message with arguments and {@code '} in one without.
 */
public class MessagePropertiesTest {
	
	private static final Path RESOURCES = Paths.get("src", "main", "resources");
	
	private static final Pattern ARGUMENT = Pattern.compile("\\{\\s*(\\d+)\\s*[,}]");
	
	private static final Pattern LONE_QUOTE = Pattern.compile("(?<!')'(?!')");
	
	@Test
	public void everyMessageFileShouldHaveTheKeysOfTheEnglishOneAndValidMessages() throws IOException {
		Properties english = load(RESOURCES.resolve("messages.properties"));
		List<Path> translations;
		try (Stream<Path> files = Files.list(RESOURCES)) {
			translations = files.filter(file -> file.getFileName().toString().matches("messages_.+\\.properties")).sorted()
			        .collect(Collectors.toList());
		}
		assertFalse(translations.isEmpty());
		
		List<String> problems = new ArrayList<>();
		checkMessages("messages.properties", english, english, problems);
		for (Path file : translations) {
			String name = file.getFileName().toString();
			Properties translation = load(file);
			for (String key : new TreeSet<>(english.stringPropertyNames())) {
				if (!translation.containsKey(key)) {
					problems.add(name + ": " + key + " is missing");
				}
			}
			for (String key : new TreeSet<>(translation.stringPropertyNames())) {
				if (!english.containsKey(key)) {
					problems.add(name + ": " + key + " is not in the English file");
				}
			}
			checkMessages(name, translation, english, problems);
		}
		
		assertEquals(Collections.emptyList(), problems);
	}
	
	private static void checkMessages(String file, Properties messages, Properties english, List<String> problems) {
		for (String key : new TreeSet<>(messages.stringPropertyNames())) {
			String message = messages.getProperty(key);
			String where = file + ": " + key + ": ";
			try {
				new MessageFormat(message);
			}
			catch (IllegalArgumentException e) {
				problems.add(where + "does not parse: " + e.getMessage());
				continue;
			}
			Set<String> arguments = arguments(message);
			Set<String> englishArguments = arguments(english.getProperty(key, ""));
			if (english.containsKey(key) && !arguments.equals(englishArguments)) {
				problems.add(where + "has the arguments " + arguments + " but English has " + englishArguments);
			}
			if (!arguments.isEmpty() && LONE_QUOTE.matcher(message).find()) {
				problems.add(where + "takes arguments, so an apostrophe must be ''");
			}
			if (arguments.isEmpty() && message.contains("''")) {
				problems.add(where + "takes no arguments, so an apostrophe must be a single '");
			}
		}
	}
	
	private static Set<String> arguments(String message) {
		Set<String> arguments = new TreeSet<>();
		Matcher matcher = ARGUMENT.matcher(message);
		while (matcher.find()) {
			arguments.add(matcher.group(1));
		}
		return arguments;
	}
	
	private static Properties load(Path file) throws IOException {
		Properties properties = new Properties();
		try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
			properties.load(reader);
		}
		return properties;
	}
}
