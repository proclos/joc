/*
 * JOC (Java OLAP Connectivity) -- fluxolap-server driver
 * Copyright (C) 2026 proclos flexco, Wien, Austria
 *
 * Licensed under either of the MIT License (LICENSE-MIT) or the Apache License, Version 2.0 (LICENSE-APACHE), at your
 * option.
 *
 * SPDX-License-Identifier: MIT OR Apache-2.0
 */

package com.proclos.joc.fluxhttp;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import com.fasterxml.jackson.databind.JsonNode;
import com.proclos.joc.IConnection;
import com.proclos.joc.IConnectionConfiguration;
import com.proclos.joc.IConnectionInfo;
import com.proclos.joc.IDatabase;
import com.proclos.joc.IUserInfo;
import com.proclos.joc.JocCapability;
import com.proclos.joc.JocException;
import com.proclos.joc.JocUnsupportedException;
import com.proclos.joc.OlapException;
import com.proclos.joc.core.ConnectionConfiguration;
import com.proclos.joc.core.ConnectionInfo;

/**
 * A connection to a fluxolap server. Holds the server's database list (read on {@link #open()}, again after
 * {@link #reload()}); each database reads its dimensions and cubes on first use. The server creates, renames and deletes
 * a dimension's attribute dimension and cube and its element of the system dimension itself, so the driver only reads
 * them back.
 *
 * <p>Writes stay in the server's memory until it saves: {@link #save()} asks it to write every changed database to disk.
 */
public final class FluxHttpConnection implements IConnection {

	private final FluxHttpClient client;
	private final int batch;
	private final ConnectionConfiguration configuration = new ConnectionConfiguration();
	private String version;
	private Map<String, FluxHttpDatabase> databasesByName;
	private Map<Integer, FluxHttpDatabase> databasesById;

	FluxHttpConnection(FluxHttpClient client, int batch) {
		this.client = client;
		this.batch = batch;
		configuration.setHost(client.base().getHost());
		configuration.setPort(String.valueOf(client.base().getPort()));
	}

	FluxHttpClient client() {
		return client;
	}

	int batch() {
		return batch;
	}

	/** The number of HTTP requests sent (for tests and monitoring). */
	public long getRequestCount() {
		return client.requestCount();
	}

	static String key(String name) {
		return name.toLowerCase(Locale.ROOT);
	}

	@Override
	public IConnectionConfiguration getConnectionConfiguration() {
		return configuration;
	}

	@Override
	public IConnectionInfo getServerInfo() {
		String[] v = (version == null ? "0.0.0" : version).split("[.\\-+]");
		return new ConnectionInfo(part(v, 0), part(v, 1), part(v, 2), "0", "https".equals(client.base().getScheme()) ? "2" : "0", "0");
	}

	private static String part(String[] parts, int i) {
		return i < parts.length && parts[i].matches("\\d+") ? parts[i] : "0";
	}

	@Override
	public synchronized boolean isConnected() {
		return databasesByName != null;
	}

	@Override
	public synchronized String open() throws OlapException {
		if (databasesByName == null) {
			JsonNode server = client.get("");
			version = server == null ? null : server.path("version").asText(null);
			readDatabases();
		}
		return NAME;
	}

	private static final String NAME = FluxHttpDriver.NAME;

	/** Reads the database list, keeping the objects of databases still there. */
	private void readDatabases() {
		Map<String, FluxHttpDatabase> byName = new LinkedHashMap<>();
		Map<Integer, FluxHttpDatabase> byId = new HashMap<>();
		for (JsonNode d : client.get("/databases?limit=1000000").path("items")) {
			int id = d.get("id").asInt();
			FluxHttpDatabase db = databasesById == null ? null : databasesById.get(id);
			if (db == null) {
				db = new FluxHttpDatabase(this, id, d.get("name").asText(), Wire.databaseType(d.path("type").asText("normal")));
			} else {
				db.renamed(d.get("name").asText());
			}
			byName.put(key(db.getName()), db);
			byId.put(id, db);
		}
		databasesByName = byName;
		databasesById = byId;
	}

	private synchronized Map<String, FluxHttpDatabase> databases() {
		open();
		return databasesByName;
	}

	@Override
	public synchronized void close() {
		databasesByName = null;
		databasesById = null;
	}

	@Override
	public synchronized void reload() {
		if (databasesByName != null) {
			readDatabases();
		}
	}

	@Override
	public IDatabase[] getDatabases() {
		return databases().values().toArray(new IDatabase[0]);
	}

	@Override
	public IDatabase getDatabaseByName(String name) {
		return name == null ? null : databases().get(key(name));
	}

	@Override
	public IDatabase addDatabase(String name) {
		return addDatabase(name, IDatabase.DatabaseType.DATABASE_NORMAL);
	}

	@Override
	public synchronized IDatabase addDatabase(String name, IDatabase.DatabaseType type) {
		databases();
		JsonNode d = client.post("/databases", g -> {
			g.writeStartObject();
			g.writeStringField("name", name);
			g.writeStringField("type", Wire.databaseType(type));
			g.writeEndObject();
		});
		FluxHttpDatabase db = new FluxHttpDatabase(this, d.get("id").asInt(), d.get("name").asText(), type);
		databasesByName.put(key(db.getName()), db);
		databasesById.put(db.getId(), db);
		return db;
	}

	@Override
	public synchronized void removeDatabase(IDatabase database) {
		databases();
		client.delete("/databases/" + database.getId());
		databasesById.remove(database.getId());
		databasesByName.remove(key(database.getName()));
	}

	@Override
	public synchronized void renameDatabase(String oldName, String newName) {
		IDatabase db = getDatabaseByName(oldName);
		if (db == null) {
			throw new JocException("Database " + oldName + " does not exist.");
		}
		db.rename(newName);
		databasesByName.remove(key(oldName));
		databasesByName.put(key(newName), (FluxHttpDatabase) db);
	}

	/**
	 * Imports a database file ({@link IDatabase#backup}) as {@code name}. The server takes the name stored in the file:
	 * <ul>
	 * <li>a database already called {@code name} is replaced: moved aside first, deleted only once the import has its
	 * name, and put back if the import fails;</li>
	 * <li>another database that only has the file's name is parked under a temporary name during the import and gets its
	 * name back afterwards.</li>
	 * </ul>
	 */
	@Override
	public synchronized void restoreDatabase(String name, IDatabase.DatabaseType type, String filename) {
		databases();
		String stamp = "_restore" + System.currentTimeMillis();
		String replaced = null;
		if (getDatabaseByName(name) != null) {
			replaced = name + stamp;
			renameDatabase(name, replaced);
		}
		String parked = null;
		JsonNode imported;
		try {
			try {
				imported = client.upload("/databases/import", Path.of(filename));
			} catch (OlapException e) {
				String inFile = nameTaken(e.getMessage());
				if (inFile == null) {
					throw e;
				}
				parked = inFile + stamp;
				renameDatabase(inFile, parked);
				imported = client.upload("/databases/import", Path.of(filename));
			}
		} catch (RuntimeException e) {
			if (parked != null) {
				renameDatabase(parked, parked.substring(0, parked.length() - stamp.length()));
			}
			if (replaced != null) {
				renameDatabase(replaced, name);
			}
			throw e;
		}
		readDatabases();
		IDatabase restored = databasesById.get(imported.get("id").asInt());
		if (!restored.getName().equals(name)) {
			renameDatabase(restored.getName(), name);
		}
		if (parked != null) {
			renameDatabase(parked, parked.substring(0, parked.length() - stamp.length()));
		}
		if (replaced != null) {
			removeDatabase(getDatabaseByName(replaced));
		}
	}

	/** The server's answer when an import's name is taken: {@code database '<name>' already exists}. */
	private static final java.util.regex.Pattern NAME_IN_USE = java.util.regex.Pattern.compile("database '(.*)' already exists");

	/** The name of an existing database the server's answer to an import says is taken, if it says so. */
	private String nameTaken(String message) {
		java.util.regex.Matcher m = message == null ? null : NAME_IN_USE.matcher(message);
		return m != null && m.find() && getDatabaseByName(m.group(1)) != null ? m.group(1) : null;
	}

	/** Every changed database to disk ({@code POST /save}). */
	@Override
	public void save() {
		save(true);
	}

	@Override
	public void save(boolean complete) {
		List<FluxHttpDatabase> open = loadedDatabases();
		long[] covered = open.stream().mapToLong(FluxHttpDatabase::writes).toArray();
		client.post("/save", null);
		for (int i = 0; i < covered.length; i++) {
			open.get(i).saved(covered[i]);
		}
	}

	private synchronized List<FluxHttpDatabase> loadedDatabases() {
		return databasesByName == null ? List.of() : new ArrayList<>(databasesByName.values());
	}

	/** A fluxolap server is not restarted from here: it saves every changed database instead. */
	@Override
	public void shutdownServer() {
		save(true);
	}

	@Override
	public IUserInfo getUserInfo(boolean withPermission) {
		throw new JocUnsupportedException(JocCapability.USER_INFO, "fluxolap has no users (no authentication).");
	}

	@Override
	public void checkCleanup(long dbExpiry, long dimExpiry) {
		for (FluxHttpDatabase db : loadedDatabases()) {
			db.checkUnload(dimExpiry);
		}
	}

	@Override
	public Set<JocCapability> capabilities() {
		return FluxHttpDriver.CAPABILITIES;
	}

	/** {@code {"engine": <the server's GET /stats>}}: the form the embedded driver reports, without its {@code activity}. */
	@Override
	public String getEngineStatistics() {
		JsonNode stats = client.get("/stats");
		return stats == null ? null : "{\"engine\":" + stats + "}";
	}
}
