/*
 * This Source Code Form is subject to the terms of the Mozilla Public License,
 * v. 2.0. If a copy of the MPL was not distributed with this file, You can
 * obtain one at http://mozilla.org/MPL/2.0/. OpenMRS is also distributed under
 * the terms of the Healthcare Disclaimer located at http://openmrs.org/license.
 *
 * Copyright (C) OpenMRS Inc. OpenMRS is a registered trademark and the OpenMRS
 * graphic logo is a trademark of OpenMRS Inc.
 */
package org.openmrs.module.training.api.util;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Locale;
import java.util.function.Supplier;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openmrs.GlobalProperty;
import org.openmrs.api.context.Context;
import org.openmrs.api.context.Daemon;
import org.openmrs.api.context.UserContext;
import org.openmrs.module.TrainingDaemonTokens;
import org.openmrs.module.training.TrainingModuleActivator;
import org.openmrs.test.jupiter.BaseModuleContextSensitiveTest;
import org.openmrs.util.PrivilegeConstants;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.DefaultTransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Runs real daemon threads, outside the tests' transactions, as the daemon requires. The daemon's
 * transactions commit, unlike the tests', so the tests clean up after themselves.
 */
public class TrainingDaemonTest extends BaseModuleContextSensitiveTest {
	
	private static final String PROPERTY = "training.daemonTest";
	
	private final TrainingDaemon daemon = new TrainingDaemon();
	
	@Autowired
	private PlatformTransactionManager transactionManager;
	
	@BeforeEach
	public void passDaemonToken() {
		TrainingDaemonTokens.pass(new TrainingModuleActivator());
	}
	
	@AfterEach
	public void deleteProperty() {
		runAndWait(() -> {
			GlobalProperty property = Context.getAdministrationService().getGlobalPropertyObject(PROPERTY);
			if (property != null) {
				Context.getAdministrationService().purgeGlobalProperty(property);
			}
			return null;
		});
	}
	
	@Test
	public void runAndWait_shouldGiveTheDaemonsPrivilegesToTheWorkButNotToTheCallersUserContext() {
		Context.logout();
		UserContext caller = Context.getUserContext();
		
		Boolean[] seen = runAndWait(() -> new Boolean[] { Daemon.isDaemonThread(),
		        Context.hasPrivilege(PrivilegeConstants.ADD_PERSONS), caller.hasPrivilege(PrivilegeConstants.ADD_PERSONS) });
		
		assertArrayEquals(new Boolean[] { true, true, false }, seen);
	}
	
	@Test
	public void runAndWait_shouldWaitForTheWorkAndReturnWhatItReturns() {
		assertEquals("Done", runAndWait(() -> {
			try {
				Thread.sleep(200);
			}
			catch (InterruptedException e) {
				throw new IllegalStateException(e);
			}
			return "Done";
		}));
	}
	
	@Test
	public void runAndWait_shouldRethrowWhatTheWorkThrowsInTheCallersThread() {
		IllegalStateException thrown = new IllegalStateException("Broken");
		
		assertSame(thrown, assertThrows(IllegalStateException.class, () -> runAndWait(() -> {
			throw thrown;
		})));
	}
	
	@Test
	public void runAndWait_shouldCommitTheWorkOrRollItBackIfItThrows() {
		assertThrows(IllegalStateException.class, () -> runAndWait(() -> {
			Context.getAdministrationService().saveGlobalProperty(new GlobalProperty(PROPERTY, "rolled back"));
			throw new IllegalStateException();
		}));
		assertNull(runAndWait(() -> Context.getAdministrationService().getGlobalProperty(PROPERTY)));
		
		runAndWait(() -> Context.getAdministrationService().saveGlobalProperty(new GlobalProperty(PROPERTY, "committed")));
		
		assertEquals("committed", runAndWait(() -> Context.getAdministrationService().getGlobalProperty(PROPERTY)));
	}
	
	@Test
	public void runAndWait_shouldGiveTheWorkTheCallersLocale() {
		Locale before = Context.getLocale();
		Context.setLocale(Locale.FRENCH);
		try {
			assertEquals(Locale.FRENCH, runAndWait(Context::getLocale));
		}
		finally {
			Context.setLocale(before);
		}
	}
	
	@Test
	public void runAndWait_shouldRefuseToWaitInATransaction() {
		assertThrows(IllegalStateException.class, () -> daemon.runAndWait(() -> "Done"));
	}
	
	private <T> T runAndWait(Supplier<T> work) {
		TransactionTemplate outside = new TransactionTemplate(transactionManager,
		        new DefaultTransactionDefinition(TransactionDefinition.PROPAGATION_NOT_SUPPORTED));
		return outside.execute(status -> daemon.runAndWait(work));
	}
}
