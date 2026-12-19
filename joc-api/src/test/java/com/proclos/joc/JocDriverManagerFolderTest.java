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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.OutputStream;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.jar.Attributes;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;

import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The driver folder of {@link JocDriverManager}: a driver delivered as a jar apart from the application (the embedded
 * fluxolap driver of a colibri subscription). The driver class is compiled here, so it exists only in the jar, not on
 * the test's class path.
 */
class JocDriverManagerFolderTest {

	private static final String DRIVER_CLASS = "com.example.folder.FolderDriver";

	@TempDir
	static Path work;
	private static Path classes;

	@TempDir
	Path folder;

	@BeforeAll
	static void compileDriver() throws IOException {
		Path src = work.resolve("src/com/example/folder/FolderDriver.java");
		Files.createDirectories(src.getParent());
		Files.writeString(src, """
				package com.example.folder;
				import com.proclos.joc.*;
				public final class FolderDriver implements JocDriver {
					public String name() { return "folder-test"; }
					public IConnection connect(String url, JocConnectionProperties properties) throws OlapException {
						throw new OlapException("test driver");
					}
				}
				""");
		classes = work.resolve("classes");
		Files.createDirectories(classes);
		JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
		int rc = javac.run(null, null, null, "-d", classes.toString(), "-cp", System.getProperty("java.class.path"), src.toString());
		assertEquals(0, rc, "the test driver compiles");
	}

	@AfterEach
	void reset() {
		System.clearProperty(JocDriverManager.DRIVERS_DIR_PROPERTY);
		JocDriverManager.rediscover();
	}

	@Test
	void apiVersionComesFromTheBuild() {
		assertNotNull(JocDriverManager.apiVersion(), "joc-api.properties filtered by Maven");
		assertTrue(JocDriverManager.apiVersion().matches("\\d+\\.\\d+.*"), JocDriverManager.apiVersion());
	}

	@Test
	void driverFromTheFolderIsFoundWithItsOwnClassLoader() throws IOException {
		jar("flux.jar", JocDriverManager.apiVersion());
		JocDriver driver = use().orElseThrow();
		assertEquals(DRIVER_CLASS, driver.getClass().getName());
		assertInstanceOf(URLClassLoader.class, driver.getClass().getClassLoader());
		// it implements the application's JocDriver, not a copy of it: the API is shared through the parent loader
		assertTrue(driver instanceof JocDriver);
		assertEquals(List.of(), JocDriverManager.rejectedDrivers());
	}

	/** A driver listed on the class path that can't be loaded makes every use look again; the folder's drivers stay the same. */
	@Test
	void aBrokenDriverOnTheClassPathDoesNotReloadTheFolder() throws IOException {
		jar("flux.jar", JocDriverManager.apiVersion());
		Path broken = Files.createDirectories(work.resolve("broken/META-INF/services"));
		Files.writeString(broken.resolve(JocDriver.class.getName()), "com.example.Missing\n");
		Thread thread = Thread.currentThread();
		ClassLoader before = thread.getContextClassLoader();
		try (URLClassLoader context = new URLClassLoader(new java.net.URL[] { work.resolve("broken/").toUri().toURL() }, before)) {
			thread.setContextClassLoader(context);
			JocDriver first = use().orElseThrow();
			assertTrue(first == JocDriverManager.findDriver("joc:folder-test:").orElseThrow(), "the same driver object");
		} finally {
			thread.setContextClassLoader(before);
		}
	}

	@Test
	void jarWithoutApiVersionIsRejectedWithTheReason() throws IOException {
		jar("old.jar", null);
		assertTrue(use().isEmpty());
		List<String> rejected = JocDriverManager.rejectedDrivers();
		assertEquals(1, rejected.size(), rejected.toString());
		assertTrue(rejected.getFirst().startsWith("old.jar: ") && rejected.getFirst().contains(JocDriverManager.API_VERSION_ATTRIBUTE), rejected.getFirst());
	}

	@Test
	void jarForANewerMinorOrAnotherMajorIsRejected() throws IOException {
		String[] v = JocDriverManager.apiVersion().split("\\.");
		int major = Integer.parseInt(v[0]), minor = Integer.parseInt(v[1]);
		jar("newer.jar", major + "." + (minor + 1) + ".0");
		jar("other-major.jar", (major + 1) + ".0.0");
		assertTrue(use().isEmpty());
		List<String> rejected = JocDriverManager.rejectedDrivers();
		assertEquals(2, rejected.size(), rejected.toString());
		assertTrue(rejected.stream().allMatch(r -> r.contains("built for JOC API")), rejected.toString());
	}

	@Test
	void jarForAnOlderMinorIsLoaded() throws IOException {
		String[] v = JocDriverManager.apiVersion().split("\\.");
		jar("same-major.jar", v[0] + ".0.0");
		assertTrue(use().isPresent());
	}

	@Test
	void jarWithoutADriverIsReported() throws IOException {
		Manifest manifest = new Manifest();
		manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
		manifest.getMainAttributes().putValue(JocDriverManager.API_VERSION_ATTRIBUTE, JocDriverManager.apiVersion());
		try (OutputStream out = Files.newOutputStream(folder.resolve("empty.jar")); JarOutputStream jar = new JarOutputStream(out, manifest)) {
			jar.putNextEntry(new JarEntry("readme.txt"));
			jar.write("nothing".getBytes(StandardCharsets.UTF_8));
		}
		assertTrue(use().isEmpty());
		assertEquals(1, JocDriverManager.rejectedDrivers().size());
	}

	@Test
	void missingFolderIsNoProblem() {
		System.setProperty(JocDriverManager.DRIVERS_DIR_PROPERTY, folder.resolve("not-there").toString());
		JocDriverManager.rediscover();
		assertTrue(JocDriverManager.findDriver("joc:folder-test:").isEmpty());
		assertEquals(List.of(), JocDriverManager.rejectedDrivers());
	}

	@Test
	void incompatibilityRules() {
		assertNull(JocDriverManager.incompatibility("1.0.0", "1.0.0-SNAPSHOT"));
		assertNull(JocDriverManager.incompatibility("1.2", "1.3.1"));
		assertNotNull(JocDriverManager.incompatibility("1.4", "1.3.1"));
		assertNotNull(JocDriverManager.incompatibility("2.0", "1.3.1"));
		assertNotNull(JocDriverManager.incompatibility("x", "1.3.1"));
		assertNotNull(JocDriverManager.incompatibility(null, "1.3.1"));
		assertNull(JocDriverManager.incompatibility("9.9", null), "unknown own version: check skipped");
	}

	private java.util.Optional<JocDriver> use() {
		System.setProperty(JocDriverManager.DRIVERS_DIR_PROPERTY, folder.toString());
		JocDriverManager.rediscover();
		return JocDriverManager.findDriver("joc:folder-test:");
	}

	/** A jar with the compiled test driver, its service file and, unless null, the JOC API version it was built for. */
	private void jar(String name, String apiVersion) throws IOException {
		Manifest manifest = new Manifest();
		manifest.getMainAttributes().put(Attributes.Name.MANIFEST_VERSION, "1.0");
		if (apiVersion != null) {
			manifest.getMainAttributes().putValue(JocDriverManager.API_VERSION_ATTRIBUTE, apiVersion);
		}
		try (OutputStream out = Files.newOutputStream(folder.resolve(name)); JarOutputStream jar = new JarOutputStream(out, manifest)) {
			String path = DRIVER_CLASS.replace('.', '/') + ".class";
			jar.putNextEntry(new JarEntry(path));
			jar.write(Files.readAllBytes(classes.resolve(path)));
			jar.putNextEntry(new JarEntry("META-INF/services/" + JocDriver.class.getName()));
			jar.write((DRIVER_CLASS + "\n").getBytes(StandardCharsets.UTF_8));
		}
	}
}
