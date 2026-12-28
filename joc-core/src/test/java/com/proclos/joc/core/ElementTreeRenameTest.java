/*
 * Copyright (C) 2026 proclos flexco
 *
 * SPDX-License-Identifier: LGPL-2.1-or-later
 */
package com.proclos.joc.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Locale;

import org.junit.jupiter.api.Test;

import com.proclos.joc.IElement.ElementType;
import com.proclos.joc.JocException;

class ElementTreeRenameTest {

	@Test
	void aNameThatIsTakenIsRefused() {
		ElementTree tree = new ElementTree("d", n -> n == null ? null : n.toLowerCase(Locale.ROOT));
		TreeElement a = tree.provide("a", ElementType.ELEMENT_NUMERIC);
		TreeElement b = tree.provide("b", ElementType.ELEMENT_NUMERIC);
		assertThrows(JocException.class, () -> tree.rename(a, "B"));
		assertSame(a, tree.get("a"));
		assertSame(b, tree.get("b"));
		tree.rename(a, "A"); // its own name in another case
		assertEquals("A", tree.get("a").getName());
		tree.rename(a, "c");
		assertNull(tree.get("a"));
		assertSame(a, tree.get("C"));
	}
}
