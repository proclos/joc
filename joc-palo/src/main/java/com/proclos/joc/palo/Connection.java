/*
 * JOC (Java OLAP Connectivity)
 * Copyright (C) 2008-2013 Jedox AG, Freiburg, Germany (palojlib, relicensed to the LGPL, see NOTICE)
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

package com.proclos.joc.palo;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.stream.Collectors;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.proclos.joc.JocCapability;
import com.proclos.joc.JocConnectionProperties;
import com.proclos.joc.OlapException;
import com.proclos.joc.JocException;
import com.proclos.joc.palo.http.ConnectionHandler;
import com.proclos.joc.IConnection;
import com.proclos.joc.IConnectionConfiguration;
import com.proclos.joc.IConnectionInfo;
import com.proclos.joc.IDatabase;
import com.proclos.joc.IDatabase.DatabaseType;
import com.proclos.joc.IDimension;
import com.proclos.joc.IUserInfo;

public class Connection implements IConnection {

	private static final Logger log = LogManager.getLogger(Connection.class);

	/** Databases to load after the connection opens ({@link #checkPreload}) or the server restarts, comma-separated. */
	public static final String PRELOAD = "preload";

	/** Seconds to wait after a server restart ({@link #shutdownServer}) before the preload; default 60. */
	public static final String PRELOAD_DELAY = "preload-delay";

	private final JocConnectionProperties properties;

	private boolean isConnected;
	private final ConnectionHandler connectionHandler;
	private final HttpHandlerInfo connectionConfiguration;
	private ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
	Map<String, IDatabase> databases = null; // change here to a cache with some expiry
	private IConnectionInfo info = null;

	private String getKey(String name) {
		return name.toLowerCase();
	}

	public IConnectionConfiguration getConnectionConfiguration() {
		return connectionConfiguration;
	}

	public Connection(IConnectionConfiguration connectionConfiguration) throws OlapException, JocException {
		this(connectionConfiguration, JocConnectionProperties.empty());
	}

	/** A connection with properties: {@value #PRELOAD} and {@value #PRELOAD_DELAY}. Not yet open. */
	public Connection(IConnectionConfiguration connectionConfiguration, JocConnectionProperties properties) throws OlapException, JocException {
		this.properties = properties == null ? JocConnectionProperties.empty() : properties;
		this.connectionConfiguration = new HttpHandlerInfo(connectionConfiguration);
		connectionHandler = new ConnectionHandler(this.connectionConfiguration);
		this.info = this.connectionConfiguration.getServerInfo();
		this.isConnected = false;
	}

	@Override
	public Set<JocCapability> capabilities() {
		return PaloDriver.CAPABILITIES;
	}

	@Override
	public boolean isConnected() {
		return isConnected;
	}

	public IConnectionInfo getServerInfo() {
		return info;
	}

	public String open() throws RuntimeException {
		try {
			lock.writeLock().lock();
			if (!isConnected) {
				try {
					connectionHandler.open();
					databases = new HashMap<>();
					databases.putAll(connectionHandler.getDatabases());
				} catch (Exception e) {
					throw new RuntimeException("Could not connect to OLAP server at host '" + connectionConfiguration.getHost() + "' as user '"
							+ connectionConfiguration.getUsername() + "', " + e.getMessage());
				}
				this.isConnected = true;
			}
			return connectionConfiguration.getSessionId();
		} finally {
			lock.writeLock().unlock();
		}
	}

	/** Logs out of the server and forgets the databases; the connection is not used again. */
	@Override
	public void close() {
		if (isConnected) {
			closeInternal(false);
		}
	}

	private void closeInternal(boolean stop) throws OlapException {
		try {
			lock.writeLock().lock();
			connectionHandler.close(stop);
			connectionConfiguration.close();
			this.isConnected = false;
			if (databases != null) {
				for (IDatabase d : databases.values()) {
					d.unload();
				}
				databases.clear();
			}
		} finally {
			lock.writeLock().unlock();
		}
	}

	public IDatabase[] getDatabases() throws OlapException, JocException {
		try {
			lock.readLock().lock();
			return databases.values().stream().sorted(Comparator.comparing(IDatabase::getName)).collect(Collectors.toList())
					.toArray(new Database[databases.size()]);
		} finally {
			lock.readLock().unlock();
		}
	}

	public IDatabase addDatabase(String name) throws OlapException, JocException {
		return addDatabase(name, DatabaseType.DATABASE_NORMAL);
	}

	public IDatabase addDatabase(String name, DatabaseType type) throws OlapException, JocException {
		try {
			lock.writeLock().lock();
			IDatabase db = connectionHandler.addDatabase(name, type);
			databases.put(getKey(name), db.load()); // load systems dimensions created by palo server
			return db;
		} finally {
			lock.writeLock().unlock();
		}
	}

	private IDatabase checkLoaded(IDatabase db) {
		return db != null ? (db.isLoaded() ? db : db.load()) : null;
	}

	public IDatabase getDatabaseByName(String name) throws OlapException, JocException {
		try {
			lock.readLock().lock();
			IDatabase db = databases.get(getKey(name));
			return checkLoaded(db);
		} finally {
			lock.readLock().unlock();
		}
	}

	public void save() throws OlapException, JocException {
		try {
			lock.writeLock().lock();
			IDatabase[] dbs = getDatabases();
			for (IDatabase db : dbs) {
				if (db.isDirty()) {
					db.save(true);
				}
			}
		} finally {
			lock.writeLock().unlock();
		}

	}

	@Override
	public void save(boolean complete) throws OlapException, JocException {
		try {
			lock.writeLock().lock();
			connectionHandler.save(complete);
		} finally {
			lock.writeLock().unlock();
		}
	}

	public IUserInfo getUserInfo(boolean withPermission) throws OlapException, JocException {
		try {
			lock.readLock().lock();
			return connectionHandler.getUserInfo(withPermission);
		} finally {
			lock.readLock().unlock();
		}
	}

	@Override
	public void removeDatabase(IDatabase db) throws OlapException, JocException {
		try {
			lock.writeLock().lock();
			connectionHandler.removeDatabase(db.getId());
			/*
			 * IDatabase systemDB = getDatabaseByName("System"); systemDB.save(true);
			 */
			databases.remove(getKey(db.getName()));
		} finally {
			lock.writeLock().unlock();
		}
	}

	/**
	 * Restores a backup as database {@code name}, replacing an existing database of that name. The file is imported under a
	 * temporary name first, so one that can't be read leaves the existing database untouched; only then is that one deleted and
	 * the new one renamed. During the import the server holds both.
	 */
	@Override
	public void restoreDatabase(String name, DatabaseType type, String filename) {
		try {
			lock.writeLock().lock();
			IDatabase existing = databases.get(getKey(name));
			if (existing == null) {
				databases.put(getKey(name), connectionHandler.restoreDatabase(name, type, filename));
				return;
			}
			String importName = name + "_restore" + System.currentTimeMillis();
			IDatabase restored = connectionHandler.restoreDatabase(importName, type, filename);
			databases.put(getKey(importName), restored);
			try {
				removeDatabase(existing);
			} catch (RuntimeException e) { // the old one stays, so the import goes
				try {
					removeDatabase(restored);
				} catch (RuntimeException cleanup) {
					e.addSuppressed(cleanup);
				}
				throw e;
			}
			try {
				restored.rename(name); // not renameDatabase, which would load it
				databases.remove(getKey(importName));
				databases.put(getKey(name), restored);
			} catch (RuntimeException e) {
				throw new JocException("The backup is restored, but under the name " + importName + ": it can't be renamed to " + name, e);
			}
		} finally {
			lock.writeLock().unlock();
		}
	}

	@Override
	public void renameDatabase(String oldName, String newName) throws OlapException, JocException {
		try {
			lock.writeLock().lock();
			IDatabase db = getDatabaseByName(oldName);
			db.rename(newName);
			databases.remove(getKey(oldName));
			databases.put(getKey(newName), db);
		} finally {
			lock.writeLock().unlock();
		}

	}

	public void reload() {
		try {
			lock.writeLock().lock();
			Map<String, IDatabase> current = new HashMap<>(connectionHandler.getDatabases());
			databases = current; // only once they are read: a failed reload keeps the databases
		} finally {
			lock.writeLock().unlock();
		}
	}

	public void preloadDatabases(String[] dbNames) throws OlapException, JocException {
		for (String dbName : dbNames) {
			IDatabase db = getDatabaseByName(dbName);
			if (db != null) {
				if (!db.isLoaded()) {
					db.load();
				}
				for (IDimension dim : db.getDimensions()) {
					if (!dim.isLoaded()) {
						dim.load();
					}
				}
				log.info("Preloaded OLAP database: " + dbName);
			}
		}
	}

	@Override
	public void checkPreload(int delay) {
		String config = properties.get(PRELOAD, "");
		if (!config.isEmpty()) {
			String[] dbNames = config.split(",");
			if (dbNames.length > 0) {
				var executor = CompletableFuture.delayedExecutor(delay, TimeUnit.SECONDS, PaloExecutors.POOL);
				CompletableFuture.runAsync(() -> {
					try {
						open();
						preloadDatabases(dbNames);
					} catch (Exception e) {
						log.warn("Palo databases not preloaded: " + e, e);
					}
				}, executor);
			}
		}
	}

	@Override
	public void shutdownServer() throws OlapException, JocException {
		try {
			lock.writeLock().lock();
			if (databases != null) {
				for (IDatabase d : databases.values()) {
					d.unload();
				}
				databases.clear();
			}
			closeInternal(false);
			connectionHandler.shutdownServer();
			int preloadDelay = Integer.parseInt(properties.get(PRELOAD_DELAY, "60").trim());
			checkPreload(preloadDelay);
		} finally {
			lock.writeLock().unlock();
		}
	}

	public void checkCleanup(long dbExpiry, long dimExpiry) {
		List<IDatabase> current;
		try {
			lock.readLock().lock();
			current = databases == null ? List.of() : List.copyOf(databases.values());
		} finally {
			lock.readLock().unlock();
		}
		for (IDatabase db : current) {
			for (IDimension dim : db.getDimensions()) {
				dim.checkUnload(dimExpiry);
			}
			db.checkUnload(dbExpiry);
		}
	}

}
