/*
 * JOC (Java OLAP Connectivity) -- XMLA driver and client
 * Copyright (C) 2026 proclos flexco, Wien, Austria
 *
 * Licensed under either of the MIT License (LICENSE-MIT) or the Apache License, Version 2.0 (LICENSE-APACHE), at your
 * option.
 *
 * SPDX-License-Identifier: MIT OR Apache-2.0
 */

package com.proclos.joc.xmla.client;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A member on an axis of an Execute result: its unique name, caption, level and the further properties the query asked
 * for ({@code DIMENSION PROPERTIES}), by property name (decoded, see {@link XmlNames}).
 *
 * @param hierarchy      the hierarchy the member belongs to, as the axis names it
 * @param uniqueName     {@code UName}
 * @param caption        {@code Caption}
 * @param levelName      {@code LName}, the level's unique name
 * @param levelNumber    {@code LNum}, -1 if the server sent none
 * @param properties     every other value the server sent for the member; a property without a value is absent
 */
public record Member(String hierarchy, String uniqueName, String caption, String levelName, int levelNumber, Map<String, String> properties) {

	public Member {
		properties = Collections.unmodifiableMap(new LinkedHashMap<>(properties));
	}

	/** A property's value, null if the member has none. */
	public String property(String name) {
		return properties.get(name);
	}
}
