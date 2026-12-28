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
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantReadWriteLock;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.JsonNode;
import com.proclos.joc.IAttribute;
import com.proclos.joc.IConsolidation;
import com.proclos.joc.IDatabase;
import com.proclos.joc.IDimensionInfo;
import com.proclos.joc.IElement;
import com.proclos.joc.IElement.ElementType;
import com.proclos.joc.JocCapability;
import com.proclos.joc.JocException;
import com.proclos.joc.JocUnsupportedException;
import com.proclos.joc.core.AttributeSource;
import com.proclos.joc.core.DimensionInfo;
import com.proclos.joc.core.ElementTree;
import com.proclos.joc.core.IcuKeys;
import com.proclos.joc.core.TreeAttribute;
import com.proclos.joc.core.TreeConsolidation;
import com.proclos.joc.core.TreeDimension;
import com.proclos.joc.core.TreeElement;

/**
 * A dimension of a fluxolap server on joc-core's {@link TreeDimension}: reads come from the element tree, read whole
 * from the server ({@code GET .../elements}) on first use; a write goes to the server and then reads the tree again,
 * as the embedded driver does. Names are looked up by {@link IcuKeys#key}.
 *
 * <p>Attributes: the definitions are the elements of the attribute dimension {@code #_<name>_}, read with the tree;
 * the values are cells of the attribute cube {@code #_<name>_} ({@code [attribute, element]}), read in one streamed
 * export the first time a value is asked for, and written as they are, without splashing.
 *
 * <p>Threads: readers take no lock. A reload builds a new tree and then puts it in the old one's place ({@link Content}),
 * so a reader sees the elements of before or after, never a part of them; a reload that fails leaves the dimension not
 * loaded, and the next read loads it. Whoever holds this dimension's lock may use the database's lists, which take no lock.
 */
final class FluxHttpDimension extends TreeDimension implements AttributeSource {

	private final FluxHttpDatabase database;
	private final int id;
	private final ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
	private final Object attributeValuesLock = new Object();
	/** What was read from the server; {@code null}: not loaded. */
	private volatile Content content;
	private volatile long lastUse;
	private volatile int attributeDimensionId = -1;
	private volatile int attributeCubeId = -1;
	/** The content whose elements hold their attribute values; another one than {@link #content}: not loaded yet. */
	private volatile Content attributeValuesOf;

	/** One reading of the dimension: its elements and attributes, and the attributes' element ids in the attribute dimension. */
	private record Content(ElementTree tree, Map<String, Integer> attributeElementIds, Map<Integer, String> attributeKeysById) {
	}

	FluxHttpDimension(FluxHttpDatabase database, int id, String name, DimensionType type) {
		super(new ElementTree(name, IcuKeys::key));
		setId((long) id);
		setType(type);
		this.database = database;
		this.id = id;
	}

	private String path() {
		return database.path() + "/dimensions/" + id;
	}

	private FluxHttpClient client() {
		return database.client();
	}

	void setAttributeBacking(int attributeDimensionId, int attributeCubeId) {
		this.attributeDimensionId = attributeDimensionId;
		this.attributeCubeId = attributeCubeId;
	}

	/** The server renamed it (a rename read back): the local name only. */
	void renamed(String newName) {
		super.rename(newName);
	}

	@Override
	public IDatabase getDatabase() {
		return database;
	}

	@Override
	public Instant getLastModified() {
		JsonNode modified = client().get(path()).get("modified");
		return modified == null || modified.isNull() ? null : Instant.ofEpochSecond(modified.asLong());
	}

	@Override
	public IDimensionInfo getDimensionInfo() {
		IDimensionInfo base = super.getDimensionInfo();
		return new DimensionInfo(String.valueOf(attributeDimensionId), String.valueOf(attributeCubeId), String.valueOf(base.getMaximumLevel()),
				String.valueOf(base.getMaximumIndent()), String.valueOf(base.getMaximumDepth()), String.valueOf(base.getToken()),
				String.valueOf(base.getNumberOfElements()));
	}

	// ---- loading

	@Override
	public FluxHttpDimension load() {
		content();
		return this;
	}

	/** The dimension's content, read from the server if it isn't there. */
	private Content content() {
		lastUse = System.currentTimeMillis();
		Content c = content;
		if (c != null) {
			return c;
		}
		lock.writeLock().lock();
		try {
			if (content == null) {
				content = read();
			}
			return content;
		} finally {
			lastUse = System.currentTimeMillis();
			lock.writeLock().unlock();
		}
	}

	@Override
	protected ElementTree tree() {
		return content().tree();
	}

	@Override
	public ElementTree getTree() {
		Content c = content;
		return c == null ? tree : c.tree();
	}

	@Override
	public void unload() {
		lock.writeLock().lock();
		try {
			content = null;
			attributeValuesOf = null;
		} finally {
			lock.writeLock().unlock();
		}
	}

	@Override
	public boolean isLoaded() {
		boolean loaded = content != null;
		if (loaded) {
			lastUse = System.currentTimeMillis();
		}
		return loaded;
	}

	@Override
	public void checkUnload(long expiry) {
		if (content != null && System.currentTimeMillis() - expiry * 1000 * 60 > lastUse) {
			unload();
		}
	}

	/** One element of {@code GET .../elements}. */
	private record Element(int id, String name, ElementType type, int position, int[] children, double[] weights) {
	}

	/** The elements of a dimension, streamed and parsed as they arrive. */
	private List<Element> readElements(int dimensionId) {
		List<Element> result = new ArrayList<>();
		try (InputStream in = client().stream("GET", database.path() + "/dimensions/" + dimensionId + "/elements?limit=100000000", null);
				JsonParser p = FluxHttpClient.FACTORY.createParser(in)) {
			if (p.nextToken() != JsonToken.START_OBJECT) {
				throw new JocException("Unreadable element list of dimension " + dimensionId);
			}
			while (p.nextToken() == JsonToken.FIELD_NAME) {
				String field = p.currentName();
				JsonToken t = p.nextToken();
				if ("items".equals(field) && t == JsonToken.START_ARRAY) {
					while (p.nextToken() == JsonToken.START_OBJECT) {
						result.add(readElement(p));
					}
				} else {
					p.skipChildren();
				}
			}
		} catch (IOException e) {
			throw new UncheckedIOException("Reading the elements of dimension " + dimensionId, e);
		}
		return result;
	}

	private static Element readElement(JsonParser p) throws IOException {
		int elementId = -1;
		int position = 0;
		String name = null;
		ElementType type = ElementType.ELEMENT_NUMERIC;
		int[] children = new int[0];
		double[] weights = new double[0];
		while (p.nextToken() == JsonToken.FIELD_NAME) {
			String field = p.currentName();
			JsonToken t = p.nextToken();
			switch (field) {
				case "id" -> elementId = p.getIntValue();
				case "name" -> name = p.getText();
				case "type" -> type = Wire.elementType(p.getText());
				case "position" -> position = p.getIntValue();
				case "children" -> {
					List<int[]> ids = new ArrayList<>();
					List<Double> ws = new ArrayList<>();
					while (p.nextToken() == JsonToken.START_OBJECT) {
						int child = -1;
						double weight = 1.0;
						while (p.nextToken() == JsonToken.FIELD_NAME) {
							String f = p.currentName();
							p.nextToken();
							if ("id".equals(f)) {
								child = p.getIntValue();
							} else if ("weight".equals(f)) {
								weight = p.getDoubleValue();
							} else {
								p.skipChildren();
							}
						}
						ids.add(new int[] { child });
						ws.add(weight);
					}
					children = new int[ids.size()];
					weights = new double[ids.size()];
					for (int i = 0; i < children.length; i++) {
						children[i] = ids.get(i)[0];
						weights[i] = ws.get(i);
					}
				}
				default -> {
					if (t == JsonToken.START_ARRAY || t == JsonToken.START_OBJECT) {
						p.skipChildren();
					}
				}
			}
		}
		return new Element(elementId, name, type, position, children, weights);
	}

	/** Reads the elements and the attributes' definitions into a new tree. */
	private Content read() {
		ElementTree tree = new ElementTree(getName(), IcuKeys::key);
		tree.setAttributeSource(this);
		List<Element> elements = readElements(id);
		Map<Integer, TreeElement> byId = new HashMap<>(elements.size() * 2);
		for (Element e : elements) {
			// put, not provide: fluxolap's names are case-sensitive, the tree's keys are not (see ElementTree.put)
			TreeElement element = tree.put(e.name(), e.type(), e.id());
			element.setPosition(e.position());
			byId.put(e.id(), element);
		}
		List<TreeConsolidation> links = new ArrayList<>();
		for (Element e : elements) {
			TreeElement parent = byId.get(e.id());
			for (int i = 0; i < e.children().length; i++) {
				TreeElement child = byId.get(e.children()[i]);
				if (child != null) {
					links.add(new TreeConsolidation(parent, child, e.weights()[i]));
				}
			}
		}
		tree.link(links);
		Map<String, Integer> attributeElementIds = new ConcurrentHashMap<>();
		Map<Integer, String> attributeKeysById = new ConcurrentHashMap<>();
		Content result = new Content(tree, attributeElementIds, attributeKeysById);
		if (attributeDimensionId < 0 || attributeCubeId < 0) {
			return result;
		}
		for (Element a : readElements(attributeDimensionId)) {
			TreeAttribute attribute = tree.defineAttribute(a.name(), a.type());
			attributeElementIds.put(attribute.getKey(), a.id());
			attributeKeysById.put(a.id(), attribute.getKey());
		}
		return result;
	}

	/**
	 * Runs a write: the server first, then the tree again. If either fails, what the server holds now is unknown: the
	 * dimension is read again on next use.
	 */
	private void write(Runnable serverCall) {
		database.checkWritable();
		lock.writeLock().lock();
		try {
			Content read = null;
			try {
				serverCall.run();
				read = read();
			} finally {
				content = read;
			}
		} finally {
			database.setDirty(true);
			lock.writeLock().unlock();
		}
	}

	// ---- elements

	@Override
	public TreeElement addBaseElement(String name, ElementType type) {
		write(() -> upsert(new String[] { name }, new ElementType[] { type }));
		return getElementByName(name);
	}

	@Override
	public void addElements(String[] names, ElementType[] types) {
		addElements(names, types, null);
	}

	/** Creates the elements, or changes the type of those that exist (by name). Explicit ids need the embedded engine. */
	@Override
	public void addElements(String[] names, ElementType[] types, int[] ids) {
		if (names.length != types.length || (ids != null && ids.length != names.length)) {
			throw new JocException("Arrays names, types and ids have to be of same size.");
		}
		if (ids != null) {
			throw new JocUnsupportedException(JocCapability.EXPLICIT_ELEMENT_IDS, "Elements with given ids need the embedded fluxolap engine.");
		}
		write(() -> upsert(names, types));
	}

	@Override
	public void appendElements(IElement[] elements) {
		String[] names = new String[elements.length];
		ElementType[] types = new ElementType[elements.length];
		for (int i = 0; i < elements.length; i++) {
			names[i] = elements[i].getName();
			types[i] = elements[i].getType();
		}
		write(() -> upsert(names, types));
	}

	/** {@code PUT .../elements}: create by name, or take the type (a consolidated element asked for numeric stays as it is). */
	private void upsert(String[] names, ElementType[] types) {
		int batch = database.connection().batch();
		for (int from = 0; from < names.length; from += batch) {
			int start = from;
			int end = Math.min(names.length, from + batch);
			client().put(path() + "/elements", g -> {
				g.writeStartObject();
				g.writeArrayFieldStart("items");
				for (int i = start; i < end; i++) {
					g.writeStartObject();
					g.writeStringField("name", names[i]);
					g.writeStringField("type", Wire.elementType(types[i]));
					g.writeEndObject();
				}
				g.writeEndArray();
				g.writeEndObject();
			});
		}
	}

	@Override
	public void removeElements(IElement[] elements) {
		write(() -> {
			long[] ids = new long[elements.length];
			for (int i = 0; i < elements.length; i++) {
				IElement existing = getElementById(elements[i].getId());
				if (existing == null) {
					throw new JocException("Element " + elements[i].getName() + " can not be deleted. It does not exist in dimension " + getName() + ".");
				}
				ids[i] = existing.getId();
			}
			client().post(path() + "/elements/delete", g -> {
				g.writeStartObject();
				g.writeArrayFieldStart("items");
				for (long e : ids) {
					g.writeNumber(e);
				}
				g.writeEndArray();
				g.writeEndObject();
			});
		});
	}

	@Override
	public TreeElement renameElement(String oldName, String newName) {
		database.checkWritable();
		lock.writeLock().lock();
		try {
			IElement existing = getElementByName(oldName);
			if (existing == null) {
				return null;
			}
			client().patch(path() + "/elements/" + existing.getId(), g -> {
				g.writeStartObject();
				g.writeStringField("name", newName);
				g.writeEndObject();
			});
			return super.renameElement(oldName, newName);
		} finally {
			database.setDirty(true);
			lock.writeLock().unlock();
		}
	}

	@Override
	public void moveElements(IElement[] elements, Integer[] positions) {
		if (elements.length != positions.length) {
			throw new JocException("Arrays elements and positions have to be of same size.");
		}
		write(() -> client().patch(path() + "/elements", g -> {
			g.writeStartObject();
			g.writeArrayFieldStart("items");
			for (int i = 0; i < elements.length; i++) {
				g.writeStartObject();
				g.writeNumberField("element", elements[i].getId());
				g.writeNumberField("position", positions[i]);
				g.writeEndObject();
			}
			g.writeEndArray();
			g.writeEndObject();
		}));
	}

	/** Renames the dimension; the server renames its attribute dimension, cube and system element with it. */
	@Override
	public void rename(String newName) {
		database.checkWritable();
		client().patch(path(), g -> {
			g.writeStartObject();
			g.writeStringField("name", newName);
			g.writeEndObject();
		});
		super.rename(newName);
		database.dimensionRenamed();
	}

	// ---- consolidations, as one PATCH batch each (the server applies a batch whole or not at all)

	/** Replaces the dimension's whole consolidation structure with exactly {@code consolidations}. */
	@Override
	public void updateConsolidations(IConsolidation[] consolidations) {
		Map<Long, List<IConsolidation>> byParent = byParent(consolidations);
		write(() -> {
			List<Long> emptied = new ArrayList<>();
			for (TreeElement e : getElements()) {
				if (e.getChildren().length > 0 && !byParent.containsKey(e.getId())) {
					emptied.add(e.getId());
				}
			}
			patchChildren(byParent, emptied, "children");
		});
	}

	/** Adds {@code consolidations}, keeping the existing ones (an existing link takes the new weight). */
	@Override
	public void addConsolidations(IConsolidation[] consolidations) {
		if (consolidations == null || consolidations.length == 0) {
			return;
		}
		Map<Long, List<IConsolidation>> byParent = byParent(consolidations);
		write(() -> patchChildren(byParent, List.of(), "add_children"));
	}

	/** Makes the elements leaves. */
	@Override
	public void removeConsolidations(IElement[] elements) {
		List<Long> ids = new ArrayList<>(elements.length);
		for (IElement e : elements) {
			ids.add(e.getId());
		}
		write(() -> patchChildren(Map.of(), ids, "children"));
	}

	@Override
	public int removeAllConsolidations() {
		int[] removed = new int[1];
		write(() -> {
			List<Long> ids = new ArrayList<>();
			for (TreeElement e : getElements()) {
				if (e.getChildren().length > 0) {
					ids.add(e.getId());
					removed[0] += e.getChildren().length;
				}
			}
			patchChildren(Map.of(), ids, "children");
		});
		return removed[0];
	}

	private static Map<Long, List<IConsolidation>> byParent(IConsolidation[] consolidations) {
		Map<Long, List<IConsolidation>> byParent = new LinkedHashMap<>();
		for (IConsolidation c : consolidations) {
			byParent.computeIfAbsent(c.getParent().getId(), k -> new ArrayList<>()).add(c);
		}
		return byParent;
	}

	/** One PATCH: {@code field} ({@code children} or {@code add_children}) per parent, and {@code children: []} for {@code emptied}. */
	private void patchChildren(Map<Long, List<IConsolidation>> byParent, List<Long> emptied, String field) {
		if (byParent.isEmpty() && emptied.isEmpty()) {
			return;
		}
		client().patch(path() + "/elements", g -> {
			g.writeStartObject();
			g.writeArrayFieldStart("items");
			for (long e : emptied) {
				g.writeStartObject();
				g.writeNumberField("element", e);
				g.writeArrayFieldStart("children");
				g.writeEndArray();
				g.writeEndObject();
			}
			for (Map.Entry<Long, List<IConsolidation>> entry : byParent.entrySet()) {
				g.writeStartObject();
				g.writeNumberField("element", entry.getKey());
				g.writeArrayFieldStart(field);
				for (IConsolidation c : entry.getValue()) {
					g.writeStartObject();
					g.writeNumberField("element", c.getChild().getId());
					g.writeNumberField("weight", c.getWeight() == null ? 1.0 : c.getWeight());
					g.writeEndObject();
				}
				g.writeEndArray();
				g.writeEndObject();
			}
			g.writeEndArray();
			g.writeEndObject();
		});
	}

	// ---- attributes

	private void requireAttributeBacking() {
		if (attributeDimensionId < 0 || attributeCubeId < 0) {
			throw new JocException("Dimension " + getName() + " has no attribute dimension and cube: attributes are not supported here.");
		}
	}

	private FluxHttpDimension attributeDimension() {
		return database.dimension(attributeDimensionId).load();
	}

	private FluxHttpCube attributeCube() {
		return (FluxHttpCube) database.getCubeById(attributeCubeId);
	}

	/** The dimension's own data are not compacted, the cube with its attributes is. */
	@Override
	public void compact() {
		if (attributeCubeId >= 0) {
			attributeCube().compact();
		}
	}

	@Override
	public TreeAttribute addAttribute(String name, ElementType type) {
		database.checkWritable();
		lock.writeLock().lock();
		try {
			requireAttributeBacking();
			attributeDimension().addBaseElement(name, type);
			IElement created = attributeDimension().getElementByName(name);
			TreeAttribute attribute = super.addAttribute(name, type);
			if (created != null) {
				Content c = content();
				c.attributeElementIds().put(attribute.getKey(), created.getId().intValue());
				c.attributeKeysById().put(created.getId().intValue(), attribute.getKey());
			}
			return attribute;
		} finally {
			database.setDirty(true);
			lock.writeLock().unlock();
		}
	}

	@Override
	public void addAttributes(String[] names, ElementType[] types) {
		for (int i = 0; i < names.length; i++) {
			addAttribute(names[i], types[i]);
		}
	}

	@Override
	public void removeAttributes(IAttribute[] attributes) {
		database.checkWritable();
		lock.writeLock().lock();
		try {
			requireAttributeBacking();
			FluxHttpDimension attributeDimension = attributeDimension();
			Content c = content();
			List<IElement> elements = new ArrayList<>(attributes.length);
			for (IAttribute a : attributes) {
				IElement e = attributeDimension.getElementByName(a.getName());
				if (e != null) {
					elements.add(e);
					c.attributeKeysById().remove(e.getId().intValue());
				}
				c.attributeElementIds().remove(a.getKey());
			}
			super.removeAttributes(attributes);
			if (!elements.isEmpty()) {
				attributeDimension.removeElements(elements.toArray(new IElement[0]));
			}
		} finally {
			database.setDirty(true);
			lock.writeLock().unlock();
		}
	}

	@Override
	public void addAttributeValues(IAttribute attribute, IElement[] elements, Object[] values) {
		if (elements.length != values.length) {
			throw new JocException("Array elements and values have to be of same size.");
		}
		writeAttributeCells(attribute, elements, values);
		super.addAttributeValues(attribute, elements, values);
	}

	@Override
	public void removeAttributeValues(IAttribute attribute, IElement[] elements) {
		Object[] empty = new Object[elements.length];
		java.util.Arrays.fill(empty, "");
		writeAttributeCells(attribute, elements, empty);
		super.removeAttributeValues(attribute, elements);
	}

	/** Attribute values as plain cells of the attribute cube, also for consolidated elements. */
	private void writeAttributeCells(IAttribute attribute, IElement[] elements, Object[] values) {
		database.checkWritable();
		if (elements.length == 0) {
			return;
		}
		lock.writeLock().lock();
		try {
			requireAttributeBacking();
			IElement attributeElement = attributeDimension().getElementByName(attribute.getName());
			if (attributeElement == null) {
				throw new JocException("Attribute " + attribute.getName() + " does not exist in dimension " + getName() + ".");
			}
			IElement[][] paths = new IElement[elements.length][];
			Object[] stored = new Object[values.length];
			for (int i = 0; i < elements.length; i++) {
				paths[i] = new IElement[] { attributeElement, elements[i] };
				// as the embedded driver: a number as a number, anything else as a string ("4711" stays text)
				stored[i] = values[i] instanceof Number ? values[i] : new Wire.Text(values[i] == null ? "" : values[i].toString());
			}
			attributeCube().writeCells(paths, stored, false, false);
		} finally {
			database.setDirty(true);
			lock.writeLock().unlock();
		}
	}

	@Override
	public Object resolve(TreeElement element, IAttribute attribute) {
		if (attributeDimensionId < 0 || attributeCubeId < 0) {
			return null;
		}
		Content c = content();
		if (!c.attributeElementIds().containsKey(attribute.getKey())) {
			return null;
		}
		loadAllAttributeValues(c);
		Map<String, Object> values = element.getStoredAttributes();
		if (values == null || !values.containsKey(attribute.getKey())) {
			TreeElement current = c.tree().getById(element.getId());
			if (current != null && current != element) {
				values = current.getStoredAttributes();
			}
		}
		return values != null ? values.get(attribute.getKey()) : null;
	}

	@Override
	public void beforeAttributesRead(TreeElement element) {
		if (attributeDimensionId < 0 || attributeCubeId < 0 || lock.isWriteLockedByCurrentThread() || Thread.holdsLock(attributeValuesLock)) {
			return;
		}
		loadAllAttributeValues(content());
	}

	@Override
	public void preloadAttributes(Collection<? extends IAttribute> attributes) {
		if (attributes != null && !attributes.isEmpty() && attributeDimensionId >= 0 && attributeCubeId >= 0) {
			loadAllAttributeValues(content());
		}
	}

	/**
	 * Every value of the attribute cube in one streamed export, merged into the stored attributes of {@code c}'s elements.
	 * A second thread waits for the first one's values. Nothing in here takes the dimension's lock: a writer that holds it
	 * may wait here.
	 */
	private void loadAllAttributeValues(Content c) {
		if (attributeValuesOf == c) {
			return;
		}
		synchronized (attributeValuesLock) {
			if (attributeValuesOf == c) {
				return;
			}
			Map<TreeElement, Map<String, Object>> loadedValues = new IdentityHashMap<>();
			FluxHttpCellsExporter.readStream(client(), database.path() + "/cubes/" + attributeCubeId + "/cells/export", g -> {
				g.writeStartObject();
				g.writeEndObject();
			}, null, (path, value) -> {
				String key = c.attributeKeysById().get(path[0]);
				if (key == null || value == null) {
					return;
				}
				TreeElement target = c.tree().getById(path[1]);
				if (target != null) {
					loadedValues.computeIfAbsent(target, t -> new HashMap<>(4)).put(key, value);
				}
			});
			for (Map.Entry<TreeElement, Map<String, Object>> entry : loadedValues.entrySet()) {
				Map<String, Object> existing = entry.getKey().getStoredAttributes();
				Map<String, Object> merged = entry.getValue();
				if (existing != null) {
					merged = new HashMap<>(existing);
					merged.putAll(entry.getValue());
				}
				entry.getKey().setAttributes(merged);
			}
			attributeValuesOf = c;
		}
	}
}
