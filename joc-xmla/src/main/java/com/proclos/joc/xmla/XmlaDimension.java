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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.proclos.joc.IAttribute;
import com.proclos.joc.IConsolidation;
import com.proclos.joc.IDatabase;
import com.proclos.joc.IElement;
import com.proclos.joc.IElement.ElementType;
import com.proclos.joc.core.ElementTree;
import com.proclos.joc.core.IcuKeys;
import com.proclos.joc.core.TreeAttribute;
import com.proclos.joc.core.TreeConsolidation;
import com.proclos.joc.core.TreeDimension;
import com.proclos.joc.core.TreeElement;
import com.proclos.joc.xmla.client.CellSetHandler;
import com.proclos.joc.xmla.client.Member;
import com.proclos.joc.xmla.client.XmlaException;

/**
 * A dimension of an XMLA cube: the members of its default hierarchy, loaded on first use with one MDX query
 * ({@code <hierarchy>.AllMembers DIMENSION PROPERTIES PARENT_UNIQUE_NAME, <every member property>}).
 *
 * <ul>
 * <li>An element's name is the member's unique name ({@code [Store].[USA].[CA]}), unique across the hierarchy; the
 * caption is the attribute {@value #CAPTION}.</li>
 * <li>Parents come from {@code PARENT_UNIQUE_NAME}, weights are 1 (XMLA reports none).</li>
 * <li>The level's member properties ({@code MDSCHEMA_PROPERTIES}) are the attributes, numeric where the server types
 * them as numbers. A member of a level without the property has no value.</li>
 * </ul>
 * Read-only: every write fails.
 */
public final class XmlaDimension extends TreeDimension {

	private static final Logger log = LogManager.getLogger(XmlaDimension.class);

	/** The attribute that holds a member's caption. */
	public static final String CAPTION = "Name";

	/** OLE DB type codes of numbers ({@code DATA_TYPE} of {@code MDSCHEMA_PROPERTIES}). */
	private static final Set<Integer> NUMERIC_TYPES = Set.of(2, 3, 4, 5, 6, 14, 16, 17, 18, 19, 20, 21, 131);

	private final XmlaDatabase database;
	private final String uniqueName;
	private final String hierarchy;
	private final String cube;
	private final List<XmlaDatabase.Property> properties;
	private final boolean measures;
	/** The elements by the members' exact names: the tree folds case and some letters, so two members may share a key there. */
	private volatile Map<String, TreeElement> byUniqueName = Map.of();
	private volatile boolean loaded;
	private volatile long lastUse;

	XmlaDimension(XmlaDatabase database, int id, String name, String uniqueName, String hierarchy, String cube, List<XmlaDatabase.Property> properties,
			boolean measures) {
		super(new ElementTree(name, IcuKeys::key));
		setId((long) id);
		setType(DimensionType.DIMENSION_NORMAL);
		this.database = database;
		this.uniqueName = uniqueName;
		this.hierarchy = hierarchy;
		this.cube = cube;
		this.properties = properties;
		this.measures = measures;
	}

	String uniqueName() {
		return uniqueName;
	}

	String hierarchy() {
		return hierarchy;
	}

	boolean isMeasures() {
		return measures;
	}

	@Override
	protected ElementTree tree() {
		if (!loaded) {
			loadMembers();
		}
		lastUse = System.currentTimeMillis();
		return super.tree();
	}

	/** The element of the member with exactly that unique name, else the one the tree finds by it; null if there is none. */
	TreeElement member(String memberName) {
		ElementTree t = tree();
		TreeElement exact = byUniqueName.get(memberName);
		return exact != null ? exact : t.get(memberName);
	}

	@Override
	public XmlaDimension load() {
		tree();
		return this;
	}

	@Override
	public boolean isLoaded() {
		return loaded;
	}

	@Override
	public synchronized void unload() {
		getTree().clear();
		byUniqueName = Map.of();
		loaded = false;
	}

	@Override
	public void checkUnload(long expiry) {
		if (loaded && System.currentTimeMillis() - expiry * 60_000 > lastUse) {
			unload();
		}
	}

	@Override
	public IDatabase getDatabase() {
		return database;
	}

	static String bracket(String name) {
		return "[" + name.replace("]", "]]") + "]";
	}

	/** The query that loads the hierarchy: one request for all members, their parents and their properties. */
	String loadQuery() {
		StringBuilder mdx = new StringBuilder("SELECT {} ON 0, ").append(hierarchy).append(".AllMembers DIMENSION PROPERTIES PARENT_UNIQUE_NAME");
		for (XmlaDatabase.Property p : properties) {
			mdx.append(", ").append(p.level()).append('.').append(bracket(p.name()));
		}
		return mdx.append(" ON 1 FROM ").append(bracket(cube)).toString();
	}

	private synchronized void loadMembers() {
		if (loaded) {
			return;
		}
		long start = System.currentTimeMillis();
		List<Member> members = new ArrayList<>();
		try {
			database.connection().client().execute(database.getName(), loadQuery(), new CellSetHandler() {
				@Override
				public void tuple(int axis, int position, List<Member> tuple) {
					if (axis == 1 && !tuple.isEmpty()) {
						members.add(tuple.get(0));
					}
				}
			});
		} catch (XmlaException e) {
			throw XmlaConnection.failed("Cannot load dimension " + getName() + " of cube " + cube, e);
		}
		ElementTree t = getTree();
		t.clear();
		Map<String, TreeAttribute> attributes = new LinkedHashMap<>();
		for (XmlaDatabase.Property p : properties) {
			attributes.computeIfAbsent(p.name(),
					n -> t.defineAttribute(n, NUMERIC_TYPES.contains(p.dataType()) ? ElementType.ELEMENT_NUMERIC : ElementType.ELEMENT_STRING));
		}
		TreeAttribute caption = attributes.containsKey(CAPTION) ? null : t.defineAttribute(CAPTION, ElementType.ELEMENT_STRING);
		Map<String, TreeElement> elements = new HashMap<>(members.size() * 2);
		List<IConsolidation> links = new ArrayList<>();
		Map<TreeElement, String> parents = new LinkedHashMap<>();
		long id = 0;
		for (Member m : members) {
			if (m.uniqueName() == null || elements.containsKey(m.uniqueName())) {
				continue;
			}
			TreeElement element = t.put(m.uniqueName(), ElementType.ELEMENT_NUMERIC, id++);
			element.setCaption(m.caption()); // shown in place of the unique name (IElement.getCaption)
			elements.put(m.uniqueName(), element);
			Map<String, Object> values = new HashMap<>();
			if (caption != null && m.caption() != null) {
				values.put(caption.getKey(), m.caption());
			}
			for (Map.Entry<String, String> e : m.properties().entrySet()) {
				TreeAttribute a = attributes.get(e.getKey());
				if (a != null && e.getValue() != null && !e.getValue().isEmpty()) {
					values.put(a.getKey(), typed(a, e.getValue()));
				}
			}
			element.setAttributes(values);
			String parent = m.property("PARENT_UNIQUE_NAME");
			if (parent != null && !parent.isEmpty()) {
				parents.put(element, parent);
			}
		}
		for (Map.Entry<TreeElement, String> e : parents.entrySet()) {
			TreeElement parent = elements.get(e.getValue());
			if (parent != null) {
				links.add(new TreeConsolidation(parent, e.getKey(), 1.0));
			}
		}
		t.link(links);
		byUniqueName = elements;
		loaded = true;
		log.info("XMLA dimension {} of {}: {} members, {} attributes in {} ms", getName(), database.getName(), elements.size(), attributes.size(),
				System.currentTimeMillis() - start);
	}

	private static Object typed(IAttribute attribute, String value) {
		if (attribute.getType() == ElementType.ELEMENT_NUMERIC) {
			try {
				return Double.valueOf(value.trim());
			} catch (NumberFormatException e) {
				return value;
			}
		}
		return value;
	}

	// ---- read-only

	@Override
	public TreeElement addBaseElement(String name, ElementType type) {
		throw ReadOnly.refused("add element " + name);
	}

	@Override
	public void addElements(String[] names, ElementType[] types) {
		throw ReadOnly.refused("add elements to " + getName());
	}

	@Override
	public void addElements(String[] names, ElementType[] types, int[] ids) {
		throw ReadOnly.refused("add elements to " + getName());
	}

	@Override
	public void appendElements(IElement[] elements) {
		throw ReadOnly.refused("append elements to " + getName());
	}

	@Override
	public void removeElements(IElement[] elements) {
		throw ReadOnly.refused("remove elements of " + getName());
	}

	@Override
	public TreeElement renameElement(String oldName, String newName) {
		throw ReadOnly.refused("rename element " + oldName);
	}

	@Override
	public void moveElements(IElement[] elements, Integer[] positions) {
		throw ReadOnly.refused("move elements of " + getName());
	}

	@Override
	public void rename(String newname) {
		throw ReadOnly.refused("rename dimension " + getName());
	}

	@Override
	public void removeConsolidations(IElement[] elements) {
		throw ReadOnly.refused("remove consolidations of " + getName());
	}

	@Override
	public void updateConsolidations(IConsolidation[] consolidations) {
		throw ReadOnly.refused("update consolidations of " + getName());
	}

	@Override
	public int removeAllConsolidations() {
		throw ReadOnly.refused("remove consolidations of " + getName());
	}

	@Override
	public TreeAttribute addAttribute(String name, ElementType type) {
		throw ReadOnly.refused("add attribute " + name);
	}

	@Override
	public void addAttributes(String[] names, ElementType[] types) {
		throw ReadOnly.refused("add attributes to " + getName());
	}

	@Override
	public void removeAttributes(IAttribute[] attributes) {
		throw ReadOnly.refused("remove attributes of " + getName());
	}

	@Override
	public void addAttributeValues(IAttribute attribute, IElement[] elements, Object[] values) {
		throw ReadOnly.refused("write attribute values of " + getName());
	}

	@Override
	public void removeAttributeValues(IAttribute attribute, IElement[] elements) {
		throw ReadOnly.refused("remove attribute values of " + getName());
	}
}
