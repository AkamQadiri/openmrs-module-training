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
	
	private static final Pattern CHOICE = Pattern.compile("\\{\\s*\\d+\\s*,\\s*choice\\s*,");
	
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
			if (hasApostropheInChoiceWithArgument(message)) {
				problems.add(where + "has an apostrophe in a choice option with an argument, which formatting loses");
			}
		}
	}
	
	/**
	 * Whether a choice option that holds an argument also holds an apostrophe. Formatting reads such an
	 * option a second time, where the apostrophe that is left of '' starts a quote that takes the
	 * argument and the rest of the option with it.
	 */
	private static boolean hasApostropheInChoiceWithArgument(String message) {
		Matcher matcher = CHOICE.matcher(message);
		while (matcher.find()) {
			int depth = 0;
			StringBuilder option = new StringBuilder();
			for (int i = matcher.end(); i < message.length(); i++) {
				char c = message.charAt(i);
				if (depth == 0 && (c == '|' || c == '}')) {
					String text = option.toString();
					if (text.contains("{") && text.contains("'")) {
						return true;
					}
					if (c == '}') {
						break;
					}
					option.setLength(0);
					continue;
				}
				if (c == '{') {
					depth++;
				} else if (c == '}') {
					depth--;
				}
				option.append(c);
			}
		}
		return false;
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
