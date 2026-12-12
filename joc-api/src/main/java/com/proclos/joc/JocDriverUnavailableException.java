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

/**
 * A driver that is there but can't serve now, for a reason that a restart alone won't change: the embedded fluxolap
 * driver without a valid licence, for example. The application can fall back to another driver; {@link #getState()}
 * says why, in a word a program can act on ({@code unlicensed}, {@code revoked}, {@code ended}, ...).
 */
public class JocDriverUnavailableException extends JocException {

	private static final long serialVersionUID = 1L;

	private final String state;

	public JocDriverUnavailableException(String state, String message) {
		super(message);
		this.state = state;
	}

	/** Why, in one word. */
	public String getState() {
		return state;
	}
}
