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

import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import org.openmrs.api.APIException;
import org.openmrs.api.context.Context;
import org.openmrs.api.context.Daemon;
import org.openmrs.module.DaemonToken;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Runs work that needs core privileges the caller lacks, as the daemon user. Proxy privileges would
 * not do: they go on the caller's user context, which every request of the same HTTP session
 * shares, so those requests would hold them too while the work runs. A bean that the services get,
 * so that tests can give them one that runs the work in the test's transaction.
 */
public class TrainingDaemon {
	
	private static volatile DaemonToken daemonToken;
	
	/**
	 * Core passes the module its token when the module starts.
	 */
	public static void setDaemonToken(DaemonToken token) {
		daemonToken = token;
	}
	
	/**
	 * Fails if the caller is in a transaction, for a caller that would otherwise wait for something
	 * else before {@link #runAndWait(Supplier)} checks it.
	 *
	 * @throws IllegalStateException if the caller is in a transaction
	 */
	public void requireNoTransaction() {
		if (TransactionSynchronizationManager.isActualTransactionActive()) {
			throw new IllegalStateException("Waiting for the daemon thread in a transaction could run out of connections");
		}
	}
	
	/**
	 * Runs the work in a daemon thread, in a read-committed transaction of its own that is rolled back
	 * if the work throws, and waits for it. The daemon user is the authenticated user there, with the
	 * caller's locale for its messages, and the work cannot use objects of the caller's session.
	 *
	 * @return what the work returns, detached from any session
	 * @throws IllegalStateException if the caller is in a transaction: it would hold a database
	 *             connection while the daemon waits for another, and with every connection held so,
	 *             none would be left
	 * @throws RuntimeException whatever the work throws, rethrown in the caller's thread
	 */
	public <T> T runAndWait(Supplier<T> work) {
		requireNoTransaction();
		Locale locale = Context.getLocale();
		AtomicReference<T> result = new AtomicReference<>();
		AtomicReference<Throwable> thrown = new AtomicReference<>();
		AtomicBoolean finished = new AtomicBoolean();
		// Core 2.7 and later run the thread that runInDaemonThread returns in a pool, so joining it does not wait.
		Daemon.runInDaemonThreadAndWait(() -> {
			try {
				Context.setLocale(locale);
				PlatformTransactionManager transactionManager = Context.getRegisteredComponent("transactionManager",
				    PlatformTransactionManager.class);
				TransactionTemplate transaction = new TransactionTemplate(transactionManager);
				transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
				result.set(transaction.execute(status -> work.get()));
			}
			catch (Throwable e) {
				// Rethrown below, in the caller's thread.
				thrown.set(e);
			}
			finally {
				finished.set(true);
			}
		}, daemonToken);
		// Core returns early, without saying so, when the caller's thread is interrupted.
		if (!finished.get()) {
			throw new APIException(
			        "Stopped waiting for the daemon thread before its work ended: it may still finish, or may not have run");
		}
		Throwable e = thrown.get();
		if (e instanceof RuntimeException) {
			throw (RuntimeException) e;
		}
		if (e instanceof Error) {
			throw (Error) e;
		}
		if (e != null) {
			throw new APIException(e.getMessage(), e);
		}
		return result.get();
	}
}
