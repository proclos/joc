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

import java.lang.System.Logger.Level;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;

import com.proclos.joc.OlapException;
import com.proclos.joc.JocException;
import com.proclos.joc.IAttribute;
import com.proclos.joc.IConsolidation;
import com.proclos.joc.IDimension;
import com.proclos.joc.IDimensionInfo;
import com.proclos.joc.IElement;
import com.proclos.joc.IElement.ElementType;
import com.proclos.joc.core.DimensionInfo;

/**
 * An {@link IDimension} held in memory by an {@link ElementTree}. Used as it is, it is a complete in-memory dimension.
 * A driver extends it for a backend dimension: it lets reads come from the tree and overrides the writes, calling the
 * backend first and then {@code super} (or reloading the tree from the backend).
 *
 * <p>Every write here changes the tree at once; {@link #setAutoCommit} is kept for the interface and changes nothing.
 * Not thread-safe for writes; an extending driver locks around them.
 */
public class TreeDimension implements IDimension {

	private static final System.Logger log = System.getLogger(TreeDimension.class.getName());

	protected final ElementTree tree;
	private Long id;
	private DimensionType type = DimensionType.DIMENSION_NORMAL;
	private boolean autoCommit = true;

	/** A dimension whose keys are the names themselves. */
	public TreeDimension(String name) {
		this(new ElementTree(name));
	}

	/** A dimension whose keys come from {@code keyFunction} (see {@link ElementTree}). */
	public TreeDimension(String name, UnaryOperator<String> keyFunction) {
		this(new ElementTree(name, keyFunction));
	}

	public TreeDimension(ElementTree tree) {
		this.tree = tree;
	}

	/**
	 * The tree every read and write of this class goes through. A dimension that fills its tree lazily overrides this to
	 * load first; the name, id, type and key function don't go through it, so asking for them loads nothing.
	 */
	protected ElementTree tree() {
		return tree;
	}

	/** The tree that holds this dimension's elements, as it is (without {@link #tree()}'s loading). */
	public ElementTree getTree() {
		return tree;
	}

	@Override
	public String getName() {
		return tree.getName();
	}

	/** The id set by {@link #setId}, or else the name's hash. */
	@Override
	public Long getId() {
		return id != null ? id : (long) getName().hashCode();
	}

	public void setId(Long id) {
		this.id = id;
	}

	@Override
	public DimensionType getType() {
		return type;
	}

	public void setType(DimensionType type) {
		this.type = type;
	}

	@Override
	public String getKey(String name) {
		return tree.key(name);
	}

	/** Levels, indent and depth are the tree's level count; no attribute dimension or cube (-1). */
	@Override
	public IDimensionInfo getDimensionInfo() throws OlapException {
		String levels = String.valueOf(tree().levelsCount());
		return new DimensionInfo("-1", "-1", levels, levels, levels, "-1", String.valueOf(tree().size()));
	}

	// ---- elements: reads

	@Override
	public TreeElement[] getElements() {
		return tree().elements().toArray(new TreeElement[0]);
	}

	@Override
	public Collection<TreeElement> getElementsSet() {
		return tree().elements();
	}

	@Override
	public Set<String> getKeySet() {
		return tree().keys();
	}

	@Override
	public TreeElement[] getRootElements() {
		return tree().roots().toArray(new TreeElement[0]);
	}

	@Override
	public TreeElement[] getBasesElements() {
		return tree().bases().toArray(new TreeElement[0]);
	}

	@Override
	public int getBaseElementCount() {
		return tree().baseCount();
	}

	@Override
	public TreeElement getElementByName(String name) {
		return tree().get(name);
	}

	@Override
	public TreeElement[] getElementsByName(String[] names) {
		TreeElement[] result = new TreeElement[names.length];
		for (int i = 0; i < names.length; i++) {
			result[i] = tree().get(names[i]);
		}
		return result;
	}

	@Override
	public TreeElement getElementById(long id) {
		return tree().getById(id);
	}

	/** A synthetic consolidated element over the roots, see {@link ElementTree#syntheticRoot()}. */
	@Override
	public TreeElement getRoot() {
		return tree().syntheticRoot();
	}

	@Override
	public boolean hasConsolidatedElements() {
		return tree().size() != tree().rootCount();
	}

	@Override
	public int getLevelsCount() {
		return tree().levelsCount();
	}

	/** See {@link ElementTree#ancestors}; a null element means the synthetic root, which has no ancestors. */
	@Override
	public List<TreeElement> getAncestors(IElement element, boolean includeElement) throws JocException {
		if (element == null) {
			return includeElement ? List.of(tree().syntheticRoot()) : List.of();
		}
		return tree().ancestors(tree().require(element), includeElement);
	}

	/** See {@link ElementTree#descendants}; a null element means the synthetic root (all elements below the roots). */
	@Override
	public List<TreeElement> getDescendants(IElement element, boolean includeElement) throws JocException {
		TreeElement start = element == null ? tree().syntheticRoot() : tree().require(element);
		return tree().descendants(start, includeElement);
	}

	@Override
	public Map<String, IElement[]> getChildrenMap() {
		Map<String, IElement[]> result = new HashMap<>();
		for (TreeElement e : tree().elements()) {
			result.put(e.getKey(), e.getChildren());
		}
		return result;
	}

	@Override
	public Map<String, Map<String, Double>> getWeightsMap() {
		Map<String, Map<String, Double>> result = new HashMap<>();
		for (TreeElement e : tree().elements()) {
			if (e.getParentCount() > 0) {
				Map<String, Double> weights = new HashMap<>();
				for (TreeElement p : e.getParents()) {
					weights.put(p.getKey(), e.getWeight(p));
				}
				result.put(e.getKey(), weights);
			}
		}
		return result;
	}

	@Override
	public IConsolidation[] getConsolidations() {
		return tree().consolidations().toArray(new IConsolidation[0]);
	}

	@Override
	public IConsolidation newConsolidation(IElement parent, IElement child, double weight) {
		return new TreeConsolidation(parent, child, weight);
	}

	/**
	 * The links below a node (all links for null). Not unique: every parent–child link of the subtree, walking down.
	 * Unique: for every element of the subtree, its links to those parents that are in the subtree too, last parent
	 * first, as {@link TreeConsolidation#isUnique() unique} consolidations (one per child in a set).
	 */
	@Override
	public Set<IConsolidation> getConsolidationSet(IElement node, boolean unique) {
		Set<IConsolidation> result = new LinkedHashSet<>();
		if (node == null) {
			for (TreeElement r : tree().roots()) {
				collectConsolidations(r, null, unique, result);
			}
		} else {
			TreeElement start = tree().require(node);
			Set<TreeElement> subtree = new LinkedHashSet<>(tree().descendants(start, true));
			collectConsolidations(start, subtree, unique, result);
		}
		return result;
	}

	private static void collectConsolidations(TreeElement node, Set<TreeElement> subtree, boolean unique, Set<IConsolidation> result) {
		if (unique) {
			TreeElement[] parents = node.getParents();
			for (int i = parents.length - 1; i >= 0; i--) {
				if (subtree == null || subtree.contains(parents[i])) {
					result.add(new TreeConsolidation(parents[i], node, node.getWeight(parents[i]), true));
				}
			}
			for (TreeElement c : node.getChildren()) {
				collectConsolidations(c, subtree, true, result);
			}
		} else {
			for (TreeElement c : node.getChildren()) {
				result.add(new TreeConsolidation(node, c, c.getWeight(node)));
				collectConsolidations(c, subtree, false, result);
			}
		}
	}

	// ---- elements: writes

	@Override
	public TreeElement addBaseElement(String name, ElementType type) throws JocException, OlapException {
		return tree().provide(name, type);
	}

	@Override
	public void addElements(String[] names, ElementType[] types) throws OlapException, JocException {
		if (names.length != types.length) {
			throw new JocException("Array names and types have to be of same size.");
		}
		for (int i = 0; i < names.length; i++) {
			tree().provide(names[i], types[i]);
		}
	}

	/** Adds the elements that aren't there yet; an element that is takes the given type. */
	@Override
	public void appendElements(IElement[] elements) throws OlapException, JocException {
		for (IElement e : elements) {
			TreeElement element = tree().provide(e.getName(), e.getType());
			element.setBaseType(e.getType());
		}
	}

	@Override
	public void removeElements(IElement[] elements) throws OlapException, JocException {
		List<TreeElement> toRemove = new ArrayList<>(elements.length);
		for (IElement e : elements) {
			TreeElement element = tree().get(e.getName());
			if (element != null) {
				toRemove.add(element);
			}
		}
		tree().remove(toRemove);
	}

	/**
	 * @throws JocException if there is no element of that name
	 */
	@Override
	public TreeElement renameElement(String oldName, String newName) throws JocException {
		TreeElement element = tree().get(oldName);
		if (element == null) {
			throw new JocException("Element with name " + oldName + " not found in " + getName() + ".");
		}
		tree().rename(element, newName);
		return element;
	}

	/** Gives the elements their new positions, then sorts the dimension by position (see {@link ElementTree#sortByPosition()}). */
	@Override
	public void moveElements(IElement[] elements, Integer[] positions) throws OlapException, JocException {
		if (elements.length != positions.length) {
			throw new JocException("Arrays elements and positions have to be of same size.");
		}
		for (int i = 0; i < elements.length; i++) {
			TreeElement element = tree().get(elements[i].getName());
			if (element == null) {
				throw new JocException("Element with name " + elements[i].getName() + " not found in " + getName() + ".");
			}
			element.setPosition(positions[i]);
		}
		tree().sortByPosition();
	}

	@Override
	public void rename(String newname) throws OlapException, JocException {
		tree.setName(newname);
	}

	// ---- links: writes

	/** Removes the links of these elements to their children. */
	@Override
	public void removeConsolidations(IElement[] elements) throws OlapException, JocException {
		for (IElement e : elements) {
			tree().unlinkChildren(tree().require(e));
		}
	}

	/** Replaces all links with these. */
	@Override
	public void updateConsolidations(IConsolidation[] consolidations) throws OlapException, JocException {
		tree().unlinkAll();
		tree().link(Arrays.asList(consolidations));
	}

	/** Adds these links; the existing ones stay ({@link ElementTree#link} leaves out a link that exists already). */
	@Override
	public void addConsolidations(IConsolidation[] consolidations) throws OlapException, JocException {
		if (consolidations != null && consolidations.length > 0) {
			tree().link(Arrays.asList(consolidations));
		}
	}

	/** Removes all links; returns how many elements had children. */
	@Override
	public int removeAllConsolidations() {
		int consolidated = tree().size() - tree().baseCount();
		tree().unlinkAll();
		return consolidated;
	}

	// ---- attributes

	@Override
	public TreeAttribute getAttributeByName(String name) {
		return tree().attribute(name);
	}

	@Override
	public TreeAttribute[] getAttributes() {
		return tree().attributes().toArray(new TreeAttribute[0]);
	}

	@Override
	public TreeAttribute addAttribute(String name, ElementType type) throws JocException, OlapException {
		return tree().defineAttribute(name, type);
	}

	@Override
	public void addAttributes(String[] names, ElementType[] types) throws JocException, OlapException {
		if (names.length != types.length) {
			throw new JocException("Array names and types have to be of same size.");
		}
		for (int i = 0; i < names.length; i++) {
			tree().defineAttribute(names[i], types[i]);
		}
	}

	@Override
	public void removeAttributes(IAttribute[] attributes) throws OlapException, JocException {
		for (IAttribute a : attributes) {
			tree().removeAttribute(a);
		}
	}

	@Override
	public void addAttributeValues(IAttribute attribute, IElement[] elements, Object[] values) throws JocException, OlapException {
		tree().setAttributeValues(attribute, elements, values);
	}

	@Override
	public void removeAttributeValues(IAttribute attribute, IElement[] elements) throws JocException, OlapException {
		tree().removeAttributeValues(attribute, elements);
	}

	/**
	 * The element's value. With {@code verify}, a numeric attribute's value is returned as a number (none counts as 0); a
	 * value that isn't one is ignored with a warning (null).
	 *
	 * @throws JocException if the element is not in this dimension
	 */
	@Override
	public Object getAttributeValue(IAttribute attribute, IElement element, boolean verify) throws JocException {
		TreeElement e = tree().require(element);
		Object value = e.getAttributeValue(attribute);
		if (!verify || attribute.getType() != ElementType.ELEMENT_NUMERIC) {
			return value;
		}
		if (value instanceof Number n) {
			return n.doubleValue();
		}
		String text = value == null ? "" : value.toString().trim();
		if (text.isEmpty()) {
			return 0.0;
		}
		try {
			return Double.valueOf(text);
		} catch (NumberFormatException nfe) {
			log.log(Level.WARNING, "Attribute " + attribute.getName() + " of element " + e.getName() + " is numeric, but the value is not a number: " + text
					+ "; the value is ignored.");
			return null;
		}
	}

	/** Values of all attributes, by element key; elements without any value are left out. */
	@Override
	public Map<String, Map<IAttribute, Object>> getAttributesMap() {
		Map<String, Map<IAttribute, Object>> result = new HashMap<>();
		TreeAttribute[] attributes = getAttributes();
		for (TreeElement e : tree().elements()) {
			Map<IAttribute, Object> values = new HashMap<>();
			for (TreeAttribute a : attributes) {
				Object value = e.getAttributeValue(a);
				if (value != null) {
					values.put(a, value);
				}
			}
			if (!values.isEmpty()) {
				result.put(e.getKey(), values);
			}
		}
		return result;
	}

	/** The elements grouped by their value's text; elements without a value (or a blank one) under "". */
	@Override
	public Map<String, List<IElement>> getAttributeSearch(IAttribute attribute) {
		Map<String, List<IElement>> result = new HashMap<>();
		for (TreeElement e : tree().elements()) {
			Object value = e.getAttributeValue(attribute);
			String key = value == null || value.toString().trim().isEmpty() ? "" : value.toString();
			result.computeIfAbsent(key, k -> new ArrayList<>()).add(e);
		}
		return result;
	}

	/** The elements whose value equals {@code value}. */
	@Override
	public List<TreeElement> getElementsByAttribute(IAttribute attribute, String value) {
		List<TreeElement> result = new ArrayList<>();
		for (TreeElement e : tree().elements()) {
			Object v = e.getAttributeValue(attribute);
			if (v != null && v.equals(value)) {
				result.add(e);
			}
		}
		return result;
	}

	@Override
	public void setAutoCommit(boolean autoCommit) {
		this.autoCommit = autoCommit;
	}

	@Override
	public boolean isAutoCommit() {
		return autoCommit;
	}

	@Override
	public String toString() {
		return getName();
	}
}
