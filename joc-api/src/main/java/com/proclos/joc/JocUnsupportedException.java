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

/**
 * A method of a {@link JocCapability} the backend lacks: an XMLA connection asked to write, a cube without a rule engine
 * asked for a rule. Callers that ask {@code supports(capability)} first never see it.
 */
public class JocUnsupportedException extends JocException {

	private static final long serialVersionUID = 1L;

	private final JocCapability capability;

	public JocUnsupportedException(JocCapability capability, String message) {
		super(message);
		this.capability = capability;
	}

	/** The capability the backend lacks. */
	public JocCapability getCapability() {
		return capability;
	}
}
