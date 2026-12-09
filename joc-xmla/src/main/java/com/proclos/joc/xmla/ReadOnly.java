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

import com.proclos.joc.JocCapability;
import com.proclos.joc.JocUnsupportedException;

/** The one message of every write on an XMLA connection (no {@link JocCapability#WRITE}). */
final class ReadOnly {

	static final String MESSAGE = "XMLA connections are read-only";

	private ReadOnly() {
	}

	static JocUnsupportedException refused(String what) {
		return refused(JocCapability.WRITE, what);
	}

	static JocUnsupportedException refused(JocCapability capability, String what) {
		return new JocUnsupportedException(capability, MESSAGE + " (" + what + ").");
	}
}
