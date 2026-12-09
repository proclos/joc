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

package com.proclos.joc.core;

import com.proclos.joc.IRule;


public class Rule implements IRule {

	private final int identifier;
	private final String definition;
	private final String externalIdentifier;
	private final String comment;
	private final long timestamp;
	private final boolean active;
	private final int position;

	public Rule(int identifier, String definition, String externalIdentifier, String comment, long timestamp, boolean active, int position) {
		this.identifier = identifier;
		this.definition = definition;
		this.externalIdentifier = externalIdentifier;
		this.comment = comment;
		this.timestamp = timestamp;
		this.active = active;
		this.position = position;

	}

	public int getIdentifier() {
		return identifier;
	}

	public String getDefinition() {
		return definition;
	}

	public String getExternalIdentifier() {
		return externalIdentifier;
	}

	public long getTimestamp() {
		return timestamp;
	}

	public String getComment() {
		return comment;
	}

	public boolean isActive() {
		return active;
	}

	public int getPosition() {
		return position;
	}

}
