/*
 * JOC (Java OLAP Connectivity)
 * Copyright (C) 2026 proclos flexco, Wien, Austria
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

import java.util.HashMap;
import java.util.Map;

import com.proclos.joc.IAttribute;
import com.proclos.joc.IElement;

/**
 * An element of an {@link ElementTree}. Its links (parents, children, weights) and its key are changed through the tree
 * only, which keeps both sides of every link consistent; the plain properties (position, visibility, operation,
 * script) are set directly.
 *
 * <p>Equality is identity: the tree holds one object per element. Attribute values are a map from attribute key to
 * value, replaced as a whole on every change (copy on write), so a reader never sees a half-written map.
 */
public class TreeElement implements IElement {

	static final TreeElement[] NONE = new TreeElement[0];

	private final ElementTree tree;
	private String name;
	private String key;
	private long id;
	private ElementType baseType;
	private int position;
	private boolean visible = true;
	private ElementOperation operation = ElementOperation.SUM;
	private String script;
	private String caption;

	TreeElement[] parents = NONE;
	TreeElement[] children = NONE;
	/** Weight per parent, aligned with {@link #parents}; null when every weight is 1. NaN stands for a null weight. */
	double[] weights;
	private volatile Map<String, Object> attributes;

	/**
	 * @param tree the tree the element belongs to, null for an element outside any tree (the synthetic root)
	 * @param type the element's own type: what {@link #getType()} reports for a base element
	 */
	protected TreeElement(ElementTree tree, String name, String key, long id, ElementType type) {
		this.tree = tree;
		this.name = trim(name);
		this.key = key;
		this.id = id;
		this.baseType = type;
		this.position = (int) id;
	}

	/** The tree this element belongs to, null for the synthetic root. */
	public ElementTree getTree() {
		return tree;
	}

	/** The name, trimmed. */
	@Override
	public String getName() {
		return name;
	}

	/** The caption a driver set ({@link #setCaption}), else the name. */
	@Override
	public String getCaption() {
		return caption != null ? caption : name;
	}

	/** Sets what is shown for the element where its name is an identifier (XMLA's unique names); null: the name. */
	public void setCaption(String caption) {
		this.caption = caption;
	}

	@Override
	public String getKey() {
		return key;
	}

	/** Names are kept trimmed ({@link String#trim()}), as etlcore's elements keep them. */
	private static String trim(String name) {
		return name == null ? null : name.trim();
	}

	void rename(String newName, String newKey) {
		this.name = trim(newName);
		this.key = newKey;
	}

	@Override
	public Long getId() {
		return id;
	}

	void setId(long id) {
		this.id = id;
	}

	/**
	 * The type: an element with children is consolidated, a dynamic type stays as it is, and an element declared
	 * consolidated that has no children (any more) is numeric.
	 */
	@Override
	public ElementType getType() {
		ElementType type = getBaseType();
		if (type.isDynamic()) {
			return type;
		}
		if (children.length > 0) {
			return ElementType.ELEMENT_CONSOLIDATED;
		}
		return type == ElementType.ELEMENT_CONSOLIDATED ? ElementType.ELEMENT_NUMERIC : type;
	}

	/** The type the element was created or last appended with, regardless of its children; numeric if none was given. */
	public ElementType getBaseType() {
		return baseType != null ? baseType : ElementType.ELEMENT_NUMERIC;
	}

	public void setBaseType(ElementType type) {
		this.baseType = type;
	}

	/** The children in their order. The tree's own array, as etlcore's elements hand it out: read it, don't change it. */
	@Override
	public TreeElement[] getChildren() {
		return children;
	}

	/** The parents in their order. The tree's own array: read it, don't change it. */
	@Override
	public TreeElement[] getParents() {
		return parents;
	}

	@Override
	public int getChildCount() {
		return children.length;
	}

	@Override
	public int getParentCount() {
		return parents.length;
	}

	/**
	 * The weight under that parent (matched by id, so an element of another copy of the tree works too); 1 if it is not
	 * a parent of this element.
	 */
	@Override
	public Double getWeight(IElement parent) {
		if (parent == null || weights == null) {
			return 1.0;
		}
		Long parentId = parent.getId();
		for (int i = 0; i < parents.length; i++) {
			if (parents[i] == parent || (parentId != null && parents[i].id == parentId)) {
				double w = weights[i];
				return Double.isNaN(w) ? null : w;
			}
		}
		return 1.0;
	}

	/** Every element below this one, by key, with its children; this element included. */
	@Override
	public Map<String, IElement[]> getSubTree() {
		Map<String, IElement[]> result = new HashMap<>();
		collectSubTree(this, result);
		return result;
	}

	private static void collectSubTree(TreeElement element, Map<String, IElement[]> result) {
		result.put(element.key, element.children);
		for (TreeElement child : element.children) {
			collectSubTree(child, result);
		}
	}

	/** The attribute values of this element and every element below it, by key; an element without values maps to an empty map. */
	@Override
	public Map<String, Map<String, Object>> getSubTreeAttributes() {
		Map<String, Map<String, Object>> result = new HashMap<>();
		collectSubTreeAttributes(this, result);
		return result;
	}

	private static void collectSubTreeAttributes(TreeElement element, Map<String, Map<String, Object>> result) {
		Map<String, Object> values = element.getAttributes();
		result.put(element.key, values != null ? values : Map.of());
		for (TreeElement child : element.children) {
			collectSubTreeAttributes(child, result);
		}
	}

	/**
	 * The value, from this element's own values or, when they don't have it, from the tree's {@link AttributeSource}.
	 * Null if there is none.
	 */
	@Override
	public Object getAttributeValue(IAttribute attribute) {
		Map<String, Object> values = attributes;
		Object value = values != null ? values.get(attribute.getKey()) : null;
		if (value == null && tree != null) {
			value = tree.resolveAttribute(this, attribute);
		}
		return value;
	}

	/**
	 * The value of the attribute with that name (looked up by key in the tree), null if the dimension has no such attribute or
	 * the element no value. For ETL Groovy scripts, which have always called {@code element.getAttributeValue("Name")}: their
	 * elements came from etlcore's tree, and since the drivers hand out joc-core elements this overload keeps those scripts
	 * working. Java code passes the {@link IAttribute}.
	 */
	@Deprecated
	public Object getAttributeValue(String name) {
		TreeAttribute attribute = tree != null ? tree.attribute(name) : null;
		return attribute != null ? getAttributeValue(attribute) : null;
	}

	/** All values, by attribute key, after the tree's {@link AttributeSource} has had the chance to complete them. Null if none. */
	@Override
	public Map<String, Object> getAttributes() {
		if (tree != null) {
			tree.beforeAttributesRead(this);
		}
		return attributes;
	}

	/** The values held now, without asking the {@link AttributeSource}: for sources and loaders. Null if none. */
	public Map<String, Object> getStoredAttributes() {
		return attributes;
	}

	/** Replaces all values (the map is copied; null values are left out). */
	public void setAttributes(Map<String, Object> values) {
		this.attributes = ElementTree.compact(values);
	}

	/** Sets one value (null removes it). Copies the map: for single changes, not for loading many values. */
	@Override
	public void setAttributeValue(IAttribute attribute, Object value) {
		Map<String, Object> current = attributes;
		Map<String, Object> next = current != null ? new HashMap<>(current) : new HashMap<>(4);
		if (value == null) {
			next.remove(attribute.getKey());
		} else {
			next.put(attribute.getKey(), value);
		}
		this.attributes = ElementTree.compact(next);
	}

	@Override
	public int getPosition() {
		return position;
	}

	public void setPosition(int position) {
		this.position = position;
	}

	@Override
	public boolean isVisible() {
		return visible;
	}

	public void setVisible(boolean visible) {
		this.visible = visible;
	}

	@Override
	public ElementOperation getOperation() {
		return operation;
	}

	public void setOperation(ElementOperation operation) {
		this.operation = operation;
	}

	/** The operation for aggregation: {@code LEAVES} aggregates as {@code SUM}, no operation as {@code SUM}. */
	@Override
	public ElementOperation getAggOperation() {
		if (operation == null || operation == ElementOperation.LEAVES) {
			return ElementOperation.SUM;
		}
		return operation;
	}

	@Override
	public String getScript() {
		return script;
	}

	public void setScript(String script) {
		this.script = script;
	}

	@Override
	public String toString() {
		return name;
	}
}
