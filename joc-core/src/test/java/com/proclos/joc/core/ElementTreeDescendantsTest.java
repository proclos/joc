/*
 * Copyright (C) 2026 proclos flexco
 *
 * SPDX-License-Identifier: LGPL-2.1-or-later
 */
package com.proclos.joc.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import com.proclos.joc.IConsolidation;
import com.proclos.joc.IElement.ElementType;

class ElementTreeDescendantsTest {

	private static ElementTree tree(List<String> links) {
		ElementTree tree = new ElementTree("d");
		List<IConsolidation> consolidations = new ArrayList<>();
		for (String link : links) {
			String[] names = link.split(">");
			consolidations.add(new TreeConsolidation(tree.provide(names[0], ElementType.ELEMENT_CONSOLIDATED), tree.provide(names[1], ElementType.ELEMENT_CONSOLIDATED), 1.0));
		}
		tree.link(consolidations);
		return tree;
	}

	private static List<String> names(List<TreeElement> elements) {
		return elements.stream().map(TreeElement::getName).toList();
	}

	@Test
	void depthFirstEachOnceWhereItComesFirst() {
		ElementTree tree = tree(List.of("r>x", "r>y", "r>c", "x>c", "x>b", "y>b", "y>x", "c>d"));
		assertEquals(List.of("x", "c", "d", "b", "y"), names(tree.descendants(tree.get("r"), false)));
		assertEquals(List.of("y", "b", "x", "c", "d"), names(tree.descendants(tree.get("y"), true)));
	}

	/** Two parents each, 40 levels: about a billion paths over 80 elements. */
	@Test
	@Timeout(20)
	void anElementWithSeveralParentsIsWalkedOnce() {
		List<String> links = new ArrayList<>();
		for (int i = 0; i < 39; i++) {
			for (String link : List.of("a%d>a%d", "a%d>b%d", "b%d>a%d", "b%d>b%d")) {
				links.add(link.formatted(i, i + 1));
			}
		}
		ElementTree tree = tree(links);
		assertEquals(78, tree.descendants(tree.get("a0"), false).size());
	}
}
