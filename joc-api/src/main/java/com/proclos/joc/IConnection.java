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

package com.proclos.joc;

import java.util.Set;

import com.proclos.joc.IDatabase.DatabaseType;

/**
 * represent a connection to server
 * 
 * @author khaddadin
 *
 */
public interface IConnection extends AutoCloseable {

	/**
	 * get the connection configuration of this connection. The configuration includes information like host,port,user name,password and timeout.
	 * 
	 * @return connection configuration of this connection
	 */
	public IConnectionConfiguration getConnectionConfiguration();

	/**
	 * get the server info object of this connection. Server info object include information like major,minor and bug fix version numbers.
	 * 
	 * @return server info object of this connection
	 */
	public IConnectionInfo getServerInfo();

	/**
	 * get the server connection status.
	 * 
	 * @return true if connection is opened, false otherwise
	 */
	public boolean isConnected();

	/**
	 * open the connection. This should be called before working on the connection.
	 * 
	 * @return the olap session
	 * @throws OlapException
	 *             exception from OLAP server
	 */
	public String open() throws OlapException;

	/**
	 * get a list of the databases on this server.
	 * 
	 * @return list of the databases.
	 * @throws OlapException
	 *             exception from OLAP server
	 * @throws JocException
	 *             exception from the library itself
	 */
	public IDatabase[] getDatabases() throws OlapException, JocException;

	/**
	 * create a new database
	 * 
	 * @param name
	 *            the name of the database
	 * @return the newly created database
	 * @throws OlapException
	 *             exception from OLAP server
	 * @throws JocException
	 *             exception from the library itself
	 */
	public IDatabase addDatabase(String name) throws OlapException, JocException;

	/**
	 * create a new database
	 * 
	 * @param name
	 *            the name of the database
	 * @param type
	 *            type of the database (normal, user info) *
	 * @return the newly created database
	 * @throws OlapException
	 *             exception from OLAP server
	 * @throws JocException
	 *             exception from the library itself
	 */
	public IDatabase addDatabase(String name, DatabaseType type) throws OlapException, JocException;

	/**
	 * get database using its name
	 * 
	 * @param name
	 *            database name
	 * @return database object or null if it does not exist
	 * @throws OlapException
	 *             exception from OLAP server
	 * @throws JocException
	 *             exception from the library itself
	 */
	public IDatabase getDatabaseByName(String name) throws JocException, OlapException;

	/**
	 * help method that calls {@link IDatabase#save(boolean) IDatabase.save(boolean)} with value false for all server databases, use {@link #save(boolean) save} instead to do save
	 * operations.
	 * 
	 * @throws OlapException
	 *             exception from OLAP server
	 * @throws JocException
	 *             exception from the library itself
	 */
	public void save() throws OlapException, JocException;

	/**
	 * saves the server data, i. e. identifiers and database names.
	 * 
	 * @param complete
	 *            when true then also databases and all cubes data will be saved, otherwise false.
	 * @throws OlapException
	 *             exception from OLAP server
	 * @throws JocException
	 *             exception from the library itself
	 */
	public void save(boolean complete) throws OlapException, JocException;

	/**
	 * get User info of the logged user.
	 * 
	 * @param withPermission
	 *            whether the right_object should also be returned
	 * @return user info for the logged user (colibri: {@code UserInfo})
	 * @throws OlapException
	 *             exception from OLAP server
	 * @throws JocException
	 *             exception from the library itself
	 */
	public IUserInfo getUserInfo(boolean withPermission) throws OlapException, JocException;

	/**
	 * delete a database
	 * 
	 * @param database
	 *            the database to be removed
	 * @throws OlapException
	 *             exception from OLAP server
	 * @throws JocException
	 *             exception from the library itself
	 */
	public void removeDatabase(IDatabase database) throws OlapException, JocException;

	public void renameDatabase(String oldName, String newName) throws OlapException, JocException;

	/**
	 * Restores a backup ({@link IDatabase#backup(String)}) as database {@code name}, replacing an existing one of that name. A
	 * driver deletes the existing database only after the backup was read: a bad file leaves it as it is.
	 */
	public void restoreDatabase(String name, DatabaseType type, String filename);

	/**
	 * Ends this connection: the server's session is closed and the connection is not used again. Whoever got it from
	 * {@link JocDriver#connect} closes it, as with JDBC. A connection the driver shares (the embedded engine's one per
	 * process) ignores it; the driver's {@link JocDriver#shutdown()} releases that one. Does nothing by default.
	 */
	@Override
	public default void close() {
	}

	public default void reload() {
	}

	public default void shutdownServer() {
	}

	public default void checkPreload(int delay) {
	}

	public default void checkCleanup(long dbExpiry, long dimExpiry) {
	}

	/**
	 * Whether the OLAP engine runs inside this JVM rather than as a separate
	 * server. File names passed to {@link IDatabase#backup(String)} and
	 * {@link #restoreDatabase(String, DatabaseType, String)} are opened by the
	 * engine itself, so an embedded engine needs local paths, not the path a
	 * separate server sees for the shared directory.
	 */
	public default boolean isEmbedded() {
		return supports(JocCapability.EMBEDDED);
	}

	/**
	 * What this connection offers ({@link JocCapability}): at most its driver's {@link JocDriver#capabilities()}, less where
	 * the server offers less. Empty by default: a driver that doesn't say is asked for nothing optional.
	 */
	public default Set<JocCapability> capabilities() {
		return Set.of();
	}

	/** Whether this connection offers the capability ({@link #capabilities()}). */
	public default boolean supports(JocCapability capability) {
		return capabilities().contains(capability);
	}

	/**
	 * The OLAP engine's statistics as JSON (memory, databases and cubes with their cells and memory, the host's calls), for
	 * the OLAP explorer's monitoring; null where the connector has none (without {@link JocCapability#ENGINE_STATISTICS}). The embedded fluxolap
	 * connector answers {@code {"engine": ..., "activity": ...}}, see its {@code fluxolap_stats}.
	 */
	public default String getEngineStatistics() {
		return null;
	}

}
