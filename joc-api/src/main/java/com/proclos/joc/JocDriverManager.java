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

import java.io.IOException;
import java.io.InputStream;
import java.lang.System.Logger.Level;
import java.net.MalformedURLException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.ServiceConfigurationError;
import java.util.ServiceLoader;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.jar.JarFile;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;


/**
 * Finds the driver for a connection URL, as {@code java.sql.DriverManager} does for JDBC. Drivers come from two
 * places:
 * <ul>
 * <li><b>discovery</b>: every {@link JocDriver} declared in a {@code META-INF/services/com.proclos.joc.JocDriver} file
 * on the class path, loaded once on first use ({@link ServiceLoader}, through the thread's context class loader and
 * this class's own);</li>
 * <li><b>a driver folder</b>, if one is named ({@value #DRIVERS_DIR_PROPERTY}, or the environment variable
 * {@value #DRIVERS_DIR_ENV}): every jar in it gets a class loader of its own whose parent is this class's loader, so
 * the driver shares the JOC API with the application. For a driver delivered apart from the application, whose class
 * path is fixed when it is built (a Quarkus application). A jar there must name the JOC API version it was built
 * against in its manifest ({@value #API_VERSION_ATTRIBUTE}); it is loaded only for the same major version and a minor
 * version no newer than this API's ({@link #apiVersion()}). A driver class also on the class path is taken from there:
 * the class path wins. A jar that is not loaded is named in {@link #rejectedDrivers()} with the reason;</li>
 * <li><b>registration by hand</b> ({@link #register}): for tests, and for programs that choose their drivers
 * themselves. A registered driver is asked before the discovered ones.</li>
 * </ul>
 */
public final class JocDriverManager {

	private static final System.Logger log = System.getLogger(JocDriverManager.class.getName());

	/** The system property naming a folder of driver jars. */
	public static final String DRIVERS_DIR_PROPERTY = "joc.drivers.dir";
	/** The environment variable naming a folder of driver jars, read when the system property is not set. */
	public static final String DRIVERS_DIR_ENV = "JOC_DRIVERS_DIR";
	/** The manifest attribute in which a jar of the driver folder names the JOC API version it was built against. */
	public static final String API_VERSION_ATTRIBUTE = "JOC-API-Version";

	private static final Pattern MAJOR_MINOR = Pattern.compile("^(\\d+)\\.(\\d+)");
	private static final String API_VERSION = readApiVersion();

	private static final List<JocDriver> registered = new CopyOnWriteArrayList<>();
	private static volatile List<JocDriver> discovered;
	private static volatile List<String> rejected = List.of();
	/** The driver folder's drivers by class name, loaded once: each load makes new class loaders and drivers that know no open connection. */
	private static Map<String, JocDriver> folderDrivers;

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

	/**
	 * This JOC API's version (the Maven version of {@code joc-api}, for example {@code 1.0.0}); {@code null} where the
	 * build did not fill it in (an IDE build), and then the driver folder's version check is skipped with a warning.
	 */
	public static String apiVersion() {
		return API_VERSION;
	}

	/**
	 * The jars of the driver folder that were not loaded at the last lookup, each as {@code "<file>: <reason>"}; empty
	 * without a driver folder. For a status page: a driver delivered apart from the application that is not used.
	 */
	public static List<String> rejectedDrivers() {
		discovered();
		return rejected;
	}

	/** The driver folder named by {@value #DRIVERS_DIR_PROPERTY} or {@value #DRIVERS_DIR_ENV}, or {@code null}. */
	public static Path driversDir() {
		String dir = System.getProperty(DRIVERS_DIR_PROPERTY);
		if (dir == null || dir.isBlank()) {
			dir = System.getenv(DRIVERS_DIR_ENV);
		}
		return dir == null || dir.isBlank() ? null : Path.of(dir.strip());
	}

	/** Forgets the discovered drivers, so the next use looks again. For tests. */
	public static synchronized void rediscover() {
		folderDrivers = null;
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
		// after the class path, so a driver class on both is taken from the class path (putIfAbsent); a jar of the folder
		// that can't be loaded is a lasting state, not a reason to look again at every use
		if (folderDrivers == null) {
			List<String> folderRejected = new ArrayList<>();
			Map<String, JocDriver> withFolder = new LinkedHashMap<>(found);
			loadFolder(withFolder, folderRejected);
			rejected = List.copyOf(folderRejected);
			withFolder.keySet().removeAll(found.keySet());
			folderDrivers = withFolder;
		}
		folderDrivers.forEach(found::putIfAbsent);
		boolean complete = !failed && !found.isEmpty();
		log.log(complete ? Level.INFO : Level.WARNING, "OLAP drivers found: " + found.values().stream().map(JocDriver::name).toList()
				+ (complete ? "" : " (incomplete, looked up again at the next use; thread " + Thread.currentThread().getName() + ")"));
		return new Discovery(List.copyOf(found.values()), complete);
	}

	private static void loadFolder(Map<String, JocDriver> found, List<String> rejectedJars) {
		Path dir = driversDir();
		if (dir == null || !Files.isDirectory(dir)) {
			return; // no folder named, or none there (yet): nothing to deliver, nothing to report
		}
		List<Path> jars;
		try (Stream<Path> files = Files.list(dir)) {
			jars = files.filter(f -> f.getFileName().toString().endsWith(".jar") && Files.isRegularFile(f)).sorted().toList();
		} catch (IOException e) {
			rejectedJars.add(dir + ": the driver folder can't be read (" + e.getMessage() + ")");
			log.log(Level.ERROR, "The OLAP driver folder " + dir + " can't be read", e);
			return;
		}
		for (Path jar : jars) {
			String problem = loadJar(jar, found);
			if (problem != null) {
				rejectedJars.add(jar.getFileName() + ": " + problem);
				log.log(Level.WARNING, "OLAP driver " + jar + " not loaded: " + problem);
			}
		}
	}

	/** Loads the drivers of one jar of the folder; the reason it was not loaded, or {@code null}. */
	private static String loadJar(Path jar, Map<String, JocDriver> found) {
		String builtFor;
		try (JarFile file = new JarFile(jar.toFile())) {
			var manifest = file.getManifest();
			builtFor = manifest == null ? null : manifest.getMainAttributes().getValue(API_VERSION_ATTRIBUTE);
		} catch (IOException e) {
			return "not a readable jar (" + e.getMessage() + ")";
		}
		String incompatible = incompatibility(builtFor, API_VERSION);
		if (incompatible != null) {
			return incompatible;
		}
		URLClassLoader loader;
		try {
			loader = new URLClassLoader("joc-driver:" + jar.getFileName(), new URL[] { jar.toUri().toURL() }, JocDriverManager.class.getClassLoader());
		} catch (MalformedURLException e) {
			return "no URL for it (" + e.getMessage() + ")";
		}
		List<String> names = new ArrayList<>();
		try {
			for (JocDriver driver : ServiceLoader.load(JocDriver.class, loader)) {
				// the loader also sees its parent's service files: only the drivers whose classes come from this jar count
				if (driver.getClass().getClassLoader() == loader && found.putIfAbsent(driver.getClass().getName(), driver) == null) {
					names.add(driver.name());
				}
			}
		} catch (ServiceConfigurationError | LinkageError e) {
			closeQuietly(loader);
			return "its driver can't be loaded (" + e.getMessage() + ")";
		}
		if (names.isEmpty()) {
			closeQuietly(loader);
			return "no JOC driver in it that isn't on the class path already";
		}
		log.log(Level.INFO, "OLAP drivers " + names + " loaded from " + jar + " (built for JOC API " + builtFor + ")");
		return null; // the loader stays open: its drivers live as long as the process
	}

	/**
	 * Why a driver built for JOC API {@code builtFor} can't run with JOC API {@code running}, or {@code null} if it can:
	 * the same major version, and a minor version no newer.
	 */
	static String incompatibility(String builtFor, String running) {
		if (builtFor == null || builtFor.isBlank()) {
			return "its manifest doesn't name the JOC API version it was built against (" + API_VERSION_ATTRIBUTE + ")";
		}
		Matcher built = MAJOR_MINOR.matcher(builtFor.strip());
		if (!built.find()) {
			return "its JOC API version '" + builtFor + "' is not a version number";
		}
		Matcher run = running == null ? null : MAJOR_MINOR.matcher(running);
		if (run == null || !run.find()) {
			log.log(Level.WARNING, "This JOC API's version is unknown (an IDE build?): the driver folder's version check is skipped");
			return null;
		}
		int builtMajor = Integer.parseInt(built.group(1)), builtMinor = Integer.parseInt(built.group(2));
		int runMajor = Integer.parseInt(run.group(1)), runMinor = Integer.parseInt(run.group(2));
		if (builtMajor != runMajor || builtMinor > runMinor) {
			return "built for JOC API " + builtFor.strip() + ", this is " + running;
		}
		return null;
	}

	private static String readApiVersion() {
		try (InputStream in = JocDriverManager.class.getResourceAsStream("joc-api.properties")) {
			if (in == null) {
				return null;
			}
			Properties properties = new Properties();
			properties.load(in);
			String version = properties.getProperty("version");
			return version == null || version.startsWith("${") ? null : version.strip();
		} catch (IOException e) {
			return null;
		}
	}

	private static void closeQuietly(URLClassLoader loader) {
		try {
			loader.close();
		} catch (IOException e) {
			// nothing was loaded from it
		}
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
