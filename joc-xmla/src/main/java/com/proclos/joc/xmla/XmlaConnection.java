/*
 * JOC (Java OLAP Connectivity) -- XMLA driver and client
 * Copyright (C) 2026 proclos flexco, Wien, Austria
 *
 * Licensed under either of the MIT License (LICENSE-MIT) or the Apache License, Version 2.0 (LICENSE-APACHE), at your
 * option.
 *
 * SPDX-License-Identifier: MIT OR Apache-2.0
 */

package com.proclos.joc.xmla;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.proclos.joc.JocCapability;
import com.proclos.joc.JocUnsupportedException;
import com.proclos.joc.core.ConnectionConfiguration;
import com.proclos.joc.core.ConnectionInfo;
import com.proclos.joc.IConnection;
import com.proclos.joc.IConnectionConfiguration;
import com.proclos.joc.IConnectionInfo;
import com.proclos.joc.IDatabase;
import com.proclos.joc.IDatabase.DatabaseType;
import com.proclos.joc.IUserInfo;
import com.proclos.joc.JocException;
import com.proclos.joc.xmla.client.Row;
import com.proclos.joc.xmla.client.XmlaClient;
import com.proclos.joc.xmla.client.XmlaException;

/** An XMLA server: its catalogs are the databases. Read-only. */
public final class XmlaConnection implements IConnection {

	private final XmlaClient client;
	private final ConnectionConfiguration configuration = new ConnectionConfiguration();
	private final long maxCells;
	private Map<String, XmlaDatabase> databases;

	XmlaConnection(XmlaClient client, String endpoint, String user, long maxCells) {
		this.client = client;
		this.maxCells = maxCells;
		configuration.setHost(endpoint);
		configuration.setUsername(user);
	}

	XmlaClient client() {
		return client;
	}

	long maxCells() {
		return maxCells;
	}

	/** The requests sent so far: for measurements. */
	public long getRequestCount() {
		return client.getRequestCount();
	}

	static JocException failed(String what, XmlaException e) {
		JocException j = new JocException(what + ": " + e.getMessage());
		j.initCause(e);
		return j;
	}

	@Override
	public IConnectionConfiguration getConnectionConfiguration() {
		return configuration;
	}

	@Override
	public IConnectionInfo getServerInfo() {
		return new ConnectionInfo("1", "0", "0", "0", configuration.getHost().startsWith("https") ? "2" : "0", "0");
	}

	@Override
	public boolean isConnected() {
		return databases != null;
	}

	/** Forgets the catalogs read; XMLA over HTTP keeps no session to end. */
	@Override
	public synchronized void close() {
		databases = null;
	}

	/** Reads the catalogs; fails if the server can't be reached. */
	@Override
	public synchronized String open() {
		if (databases == null) {
			try {
				Map<String, XmlaDatabase> result = new LinkedHashMap<>();
				for (Row row : client.catalogs()) {
					String name = row.get("CATALOG_NAME");
					if (name != null) {
						result.put(name.toLowerCase(), new XmlaDatabase(this, result.size(), name));
					}
				}
				databases = result;
			} catch (XmlaException e) {
				throw failed("Cannot read the catalogs of " + configuration.getHost(), e);
			}
		}
		return "xmla";
	}

	private Map<String, XmlaDatabase> databases() {
		open();
		return databases;
	}

	@Override
	public IDatabase[] getDatabases() {
		return databases().values().toArray(new IDatabase[0]);
	}

	@Override
	public IDatabase getDatabaseByName(String name) {
		return name == null ? null : databases().get(name.toLowerCase());
	}

	/** Forgets what was read, so the next access reads the server again. */
	@Override
	public synchronized void reload() {
		databases = null;
	}

	@Override
	public void checkCleanup(long dbExpiry, long dimExpiry) {
		if (databases != null) {
			for (XmlaDatabase db : new ArrayList<>(databases.values())) {
				db.checkUnload(dimExpiry);
			}
		}
	}

	@Override
	public void save() {
	}

	@Override
	public void save(boolean complete) {
	}

	@Override
	public IUserInfo getUserInfo(boolean withPermission) {
		throw new JocUnsupportedException(JocCapability.USER_INFO, "XMLA has no user model to report.");
	}

	@Override
	public IDatabase addDatabase(String name) {
		throw ReadOnly.refused("add database " + name);
	}

	@Override
	public IDatabase addDatabase(String name, DatabaseType type) {
		throw ReadOnly.refused("add database " + name);
	}

	@Override
	public void removeDatabase(IDatabase database) {
		throw ReadOnly.refused("remove database " + database.getName());
	}

	@Override
	public void renameDatabase(String oldName, String newName) {
		throw ReadOnly.refused("rename database " + oldName);
	}

	@Override
	public void restoreDatabase(String name, DatabaseType type, String filename) {
		throw ReadOnly.refused(JocCapability.BACKUP_RESTORE, "restore database " + name);
	}

	List<XmlaDatabase> loadedDatabases() {
		return databases == null ? List.of() : new ArrayList<>(databases.values());
	}
}
