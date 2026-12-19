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

import java.io.IOException;

import com.fasterxml.jackson.core.JsonGenerator;
import com.proclos.joc.ICube.CubeType;
import com.proclos.joc.IDatabase.DatabaseType;
import com.proclos.joc.IDimension.DimensionType;
import com.proclos.joc.IElement;
import com.proclos.joc.core.CellNumbers;
import com.proclos.joc.IElement.ElementType;
import com.proclos.joc.JocException;

/** The REST API's names for types, and the JSON forms the requests share. */
final class Wire {

	private Wire() {
	}

	static ElementType elementType(String wire) {
		return switch (wire) {
			case "numeric" -> ElementType.ELEMENT_NUMERIC;
			case "string" -> ElementType.ELEMENT_STRING;
			case "consolidated" -> ElementType.ELEMENT_CONSOLIDATED;
			default -> throw new JocException("Unknown fluxolap element type " + wire);
		};
	}

	/**
	 * An element type to create or set. A consolidated element is created as a numeric one and becomes consolidated with
	 * its children; the server leaves an existing consolidated element as it is when asked for {@code numeric}.
	 */
	static String elementType(ElementType type) {
		return switch (type) {
			case ELEMENT_NUMERIC, ELEMENT_CONSOLIDATED -> "numeric";
			case ELEMENT_STRING -> "string";
			default -> throw new JocException("Cannot create an element of type " + type + ".");
		};
	}

	static DimensionType dimensionType(String wire) {
		return switch (wire) {
			case "normal" -> DimensionType.DIMENSION_NORMAL;
			case "system" -> DimensionType.DIMENSION_SYSTEM;
			case "attribute" -> DimensionType.DIMENSION_ATTRIBUTE;
			case "user_info" -> DimensionType.DIMENSION_USERINFO;
			default -> throw new JocException("Unknown fluxolap dimension type " + wire);
		};
	}

	static String dimensionType(DimensionType type) {
		return switch (type) {
			case DIMENSION_NORMAL -> "normal";
			case DIMENSION_USERINFO -> "user_info";
			default -> throw new JocException("Cannot create a dimension of type " + type + " -- only normal and user info dimensions can be created.");
		};
	}

	static CubeType cubeType(String wire) {
		return switch (wire) {
			case "normal" -> CubeType.CUBE_NORMAL;
			case "system" -> CubeType.CUBE_SYSTEM;
			case "attribute" -> CubeType.CUBE_ATTRIBUTE;
			case "user_info" -> CubeType.CUBE_USERINFO;
			default -> throw new JocException("Unknown fluxolap cube type " + wire);
		};
	}

	static String cubeType(CubeType type) {
		return switch (type) {
			case CUBE_NORMAL -> "normal";
			case CUBE_USERINFO -> "user_info";
			default -> throw new JocException("Cannot create a cube of type " + type + " -- only normal and user info cubes can be created.");
		};
	}

	/** The code joc-core's {@code CubeInfo} reads (0 normal, 1 system, 2 attribute, 3 user info). */
	static String cubeTypeCode(CubeType type) {
		return switch (type) {
			case CUBE_NORMAL -> "0";
			case CUBE_SYSTEM -> "1";
			case CUBE_ATTRIBUTE -> "2";
			case CUBE_USERINFO -> "3";
			default -> "4";
		};
	}

	static DatabaseType databaseType(String wire) {
		return "user_info".equals(wire) ? DatabaseType.DATABASE_USERINFO : DatabaseType.DATABASE_NORMAL;
	}

	static String databaseType(DatabaseType type) {
		return type == DatabaseType.DATABASE_USERINFO ? "user_info" : "normal";
	}

	/** {@code "area": [[id, ...], ...]}: one list per dimension, an empty one where {@code area} has none (all elements). */
	static void writeArea(JsonGenerator g, IElement[][] area, int dimensions) throws IOException {
		g.writeArrayFieldStart("area");
		for (int d = 0; d < dimensions; d++) {
			g.writeStartArray();
			if (area != null && d < area.length && area[d] != null) {
				for (IElement e : area[d]) {
					g.writeNumber(e.getId().longValue());
				}
			}
			g.writeEndArray();
		}
		g.writeEndArray();
	}

	/** {@code [id, ...]}: one element per dimension. */
	static void writePath(JsonGenerator g, IElement[] path) throws IOException {
		g.writeStartArray();
		for (IElement e : path) {
			g.writeNumber(e.getId().longValue());
		}
		g.writeEndArray();
	}

	/** A value written as a string, even when it reads as a number. */
	record Text(String value) {
	}

	/** A cell value as a load gives it: a number, or a string that is a number, else a string; {@link Text} always as a string. */
	static void writeValue(JsonGenerator g, Object value) throws IOException {
		if (value == null) {
			g.writeNull();
		} else if (value instanceof Text t) {
			g.writeString(t.value());
		} else if (value instanceof Number n) {
			g.writeNumber(n.doubleValue());
		} else {
			String s = String.valueOf(value);
			Double number = CellNumbers.parse(s);
			if (number != null) {
				g.writeNumber(number);
			} else {
				g.writeString(s);
			}
		}
	}
}
