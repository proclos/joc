/*
 * JOC (Java OLAP Connectivity)
 * Copyright (C) 2018-2026 proclos flexco, Wien, Austria
 *
 * This library is free software; you can redistribute it and/or modify it under the terms of the GNU Lesser General
 * Public License as published by the Free Software Foundation; either version 2.1 of the License, or (at your option)
 * any later version.
 *
 * This library is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied
 * warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU Lesser General Public License for more
 * details.
 *
 * You should have received a copy of the GNU Lesser General Public License along with this library; if not, see
 * <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: LGPL-2.1-or-later
 */

package com.proclos.joc;

import java.lang.System.Logger.Level;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.ServiceConfigurationError;
import java.util.ServiceLoader;
import java.util.concurrent.CopyOnWriteArrayList;


/**
 * Finds the driver for a connection URL, as {@code java.sql.DriverManager} does for JDBC. Drivers come from two
 * places:
 * <ul>
 * <li><b>discovery</b>: every {@link JocDriver} declared in a {@code META-INF/services/com.proclos.joc.JocDriver} file
 * on the class path, loaded once on first use ({@link ServiceLoader}, through the thread's context class loader and
 * this class's own);</li>
 * <li><b>registration by hand</b> ({@link #register}): for tests, and for programs that choose their drivers
 * themselves. A registered driver is asked before the discovered ones.</li>
 * </ul>
 * No class loader of its own and no folder of jars: a driver is a dependency like any other.
 */
public final class JocDriverManager {

	private static final System.Logger log = System.getLogger(JocDriverManager.class.getName());

	private static final List<JocDriver> registered = new CopyOnWriteArrayList<>();
	private static volatile List<JocDriver> discovered;

	private JocDriverManager() {
	}

	/** Adds a driver, asked before the discovered ones and before those registered earlier. */
	public static void register(JocDriver driver) {
		registered.addFirst(driver);
	}

	/** Removes a driver registered by hand (this very instance); discovered drivers are not affected. */
	public static void deregister(JocDriver driver) {
		registered.removeIf(d -> d == driver);
	}

	/** Every driver: those registered by hand first, then the discovered ones. */
	public static List<JocDriver> drivers() {
		List<JocDriver> result = new ArrayList<>(registered);
		result.addAll(discovered());
		return result;
	}

	/** The first driver that accepts the URL. */
	public static Optional<JocDriver> findDriver(String url) {
		for (JocDriver driver : drivers()) {
			if (driver.acceptsUrl(url)) {
				return Optional.of(driver);
			}
		}
		return Optional.empty();
	}

	/**
	 * The first driver that accepts the URL.
	 *
	 * @throws JocException if none does
	 */
	public static JocDriver getDriver(String url) throws JocException {
		return findDriver(url).orElseThrow(() -> new JocException("No OLAP driver for " + url + " (drivers found: " + names() + ")."));
	}

	/**
	 * A connection from the first driver that accepts the URL.
	 *
	 * @throws JocException if no driver accepts it
	 * @throws OlapException if the driver can't connect
	 */
	public static IConnection getConnection(String url, JocConnectionProperties properties) throws OlapException, JocException {
		return getDriver(url).connect(url, properties == null ? JocConnectionProperties.empty() : properties);
	}

	/** Shuts every driver down ({@link JocDriver#shutdown()}); a failing driver doesn't stop the others. */
	public static void shutdown() {
		for (JocDriver driver : drivers()) {
			try {
				driver.shutdown();
			} catch (RuntimeException e) {
				log.log(Level.ERROR, "OLAP driver " + driver.name() + " failed to shut down", e);
			}
		}
	}

	/** Forgets the discovered drivers, so the next use looks again. For tests. */
	public static void rediscover() {
		discovered = null;
	}

	private static List<String> names() {
		return drivers().stream().map(JocDriver::name).toList();
	}

	private static List<JocDriver> discovered() {
		List<JocDriver> result = discovered;
		if (result == null) {
			synchronized (JocDriverManager.class) {
				result = discovered;
				if (result == null) {
					Discovery d = discover();
					result = d.drivers();
					if (d.complete()) {
						discovered = result;
					}
					// else not kept: a lookup that could not load a listed driver (on dev 2026-11-25 the driver modules'
					// classes were missing for a while, the service files not) kept nothing, and every OLAP connection
					// failed until a restart even after the classes were back; the next call looks again
				}
			}
		}
		return result;
	}

	/** The drivers found, and whether the lookup went without a loading error and found any. */
	private record Discovery(List<JocDriver> drivers, boolean complete) {
	}

	private static Discovery discover() {
		// keyed by class name: the context class loader and this class's own often see the same drivers
		Map<String, JocDriver> found = new LinkedHashMap<>();
		boolean failed = false;
		ClassLoader context = Thread.currentThread().getContextClassLoader();
		if (context != null) {
			failed |= !load(ServiceLoader.load(JocDriver.class, context), found);
		}
		failed |= !load(ServiceLoader.load(JocDriver.class, JocDriverManager.class.getClassLoader()), found);
		boolean complete = !failed && !found.isEmpty();
		log.log(complete ? Level.INFO : Level.WARNING, "OLAP drivers found: " + found.values().stream().map(JocDriver::name).toList()
				+ (complete ? "" : " (incomplete, looked up again at the next use; thread " + Thread.currentThread().getName() + ")"));
		return new Discovery(List.copyOf(found.values()), complete);
	}

	/** False if a driver listed in a service file could not be loaded. */
	private static boolean load(ServiceLoader<JocDriver> loader, Map<String, JocDriver> found) {
		boolean ok = true;
		for (var iterator = loader.iterator();;) {
			try {
				if (!iterator.hasNext()) {
					return ok;
				}
				JocDriver driver = iterator.next();
				found.putIfAbsent(driver.getClass().getName(), driver);
			} catch (ServiceConfigurationError e) {
				// one broken driver must not hide the others
				ok = false;
				log.log(Level.ERROR, "An OLAP driver could not be loaded: " + e.getMessage());
			}
		}
	}
}
