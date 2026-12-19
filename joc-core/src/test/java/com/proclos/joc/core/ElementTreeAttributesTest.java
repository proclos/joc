/*
 * Copyright (C) 2026 proclos flexco
 *
 * SPDX-License-Identifier: LGPL-2.1-or-later
 */
package com.proclos.joc.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import com.proclos.joc.IElement.ElementType;

class ElementTreeAttributesTest {

	@Test
	void attributesKeepTheirOrderAndAreRemoved() {
		ElementTree tree = new ElementTree("d");
		tree.defineAttribute("b", ElementType.ELEMENT_STRING);
		tree.defineAttribute("a", ElementType.ELEMENT_STRING);
		tree.defineAttribute("c", ElementType.ELEMENT_NUMERIC);
		tree.removeAttribute(tree.attribute("a"));
		assertEquals(List.of("b", "c"), tree.attributes().stream().map(TreeAttribute::getName).toList());
		assertNull(tree.attribute("a"));
		tree.clear();
		assertEquals(List.of(), tree.attributes());
	}

	/** A load adds attributes while others read the dimension. */
	@Test
	void attributesCanBeReadWhileOthersAreAdded() throws InterruptedException {
		ElementTree tree = new ElementTree("d");
		AtomicReference<Throwable> failure = new AtomicReference<>();
		CountDownLatch reading = new CountDownLatch(1);
		Thread reader = new Thread(() -> {
			try {
				while (tree.attributes().size() < 3000) {
					reading.countDown();
					if (Thread.interrupted()) {
						return;
					}
				}
			} catch (Throwable t) {
				failure.set(t);
			}
		});
		reader.start();
		reading.await();
		for (int i = 0; i < 3000; i++) {
			tree.defineAttribute("a" + i, ElementType.ELEMENT_STRING);
		}
		reader.join(10_000);
		reader.interrupt();
		assertNull(failure.get());
	}
}
