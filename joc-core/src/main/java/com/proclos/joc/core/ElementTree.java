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
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.UnaryOperator;

import com.proclos.joc.JocException;
import com.proclos.joc.IAttribute;
import com.proclos.joc.IConsolidation;
import com.proclos.joc.IElement;
import com.proclos.joc.IElement.ElementType;

/**
 * An in-memory element tree: elements by name and id, parents and children with weights, roots and base elements,
 * attributes and their values. The core that dimension implementations build on by composition
 * ({@link TreeDimension} is one); it knows no backend.
 *
 * <p><b>Hooks</b> instead of overrides:
 * <ul>
 * <li>the <b>key function</b> (constructor): turns a name into the key elements and attributes are looked up by. A
 * case-insensitive dimension passes a folding function; the default is the name itself;</li>
 * <li>the <b>attribute source</b> ({@link #setAttributeSource}): asked for values the elements don't hold yet, for
 * drivers that load them lazily.</li>
 * </ul>
 *
 * <p><b>Not thread-safe</b> for changes: the owner locks around writes, as a dimension does around a reload. Reads of
 * an element's links and values while nobody writes are safe from any thread.
 *
 * <p><b>Order</b>: elements keep the order they were added in (a rename moves an element to the end, as a remove and
 * add would), roots likewise, children the order their links were added in.
 */
public class ElementTree {

	private static final System.Logger log = System.getLogger(ElementTree.class.getName());

	private final UnaryOperator<String> keyFunction;
	private String name;
	private final Map<String, TreeElement> byKey = new LinkedHashMap<>();
	private final Map<Long, TreeElement> byId = new HashMap<>();
	/** The elements without parents, in order. A linked map used as an identity set. */
	private final Map<TreeElement, Boolean> roots = new LinkedHashMap<>();
	/** Never changed, only replaced: an attribute may be added while others read the list. */
	private volatile Map<String, TreeAttribute> attributes = Map.of();
	private AttributeSource attributeSource;
	private long lastLocalId;

	/** A tree whose keys are the names themselves. */
	public ElementTree(String name) {
		this(name, UnaryOperator.identity());
	}

	/** A tree whose keys come from {@code keyFunction}, which must map null to null and be stable. */
	public ElementTree(String name, UnaryOperator<String> keyFunction) {
		this.name = name;
		this.keyFunction = Objects.requireNonNull(keyFunction);
	}

	public String getName() {
		return name;
	}

	public void setName(String name) {
		this.name = name;
	}

	/** The key of a name: what elements and attributes are looked up by. */
	public String key(String name) {
		return keyFunction.apply(name);
	}

	public void setAttributeSource(AttributeSource source) {
		this.attributeSource = source;
	}

	public AttributeSource getAttributeSource() {
		return attributeSource;
	}

	Object resolveAttribute(TreeElement element, IAttribute attribute) {
		AttributeSource source = attributeSource;
		return source == null ? null : source.resolve(element, attribute);
	}

	void beforeAttributesRead(TreeElement element) {
		AttributeSource source = attributeSource;
		if (source != null) {
			source.beforeAttributesRead(element);
		}
	}

	// ---- elements

	/** The element with that name (by key), null if there is none. */
	public TreeElement get(String name) {
		return name == null ? null : byKey.get(key(name));
	}

	/** The element with that key, null if there is none. */
	public TreeElement getByKey(String key) {
		return byKey.get(key);
	}

	public TreeElement getById(long id) {
		return byId.get(id);
	}

	/** This tree's element for an element of any origin (matched by key), null if the tree has none. */
	public TreeElement find(IElement element) {
		return element == null ? null : byKey.get(element.getKey());
	}

	/**
	 * This tree's element for an element of any origin (matched by key).
	 *
	 * @throws JocException if the tree has none
	 */
	public TreeElement require(IElement element) throws JocException {
		TreeElement result = find(element);
		if (result == null) {
			throw new JocException("Element with name " + element.getName() + " not found in " + name + ".");
		}
		return result;
	}

	/**
	 * The element of that name; created with the given type and id if there is none (an existing element is returned
	 * unchanged).
	 *
	 * @throws JocException if the name is empty
	 */
	public TreeElement provide(String name, ElementType type, long id) throws JocException {
		if (name == null || name.isEmpty()) {
			throw new JocException("Empty element name is not allowed.");
		}
		String key = key(name);
		TreeElement existing = byKey.get(key);
		if (existing != null) {
			return existing;
		}
		TreeElement element = new TreeElement(this, name, key, id, type);
		add(element);
		return element;
	}

	/**
	 * Adds an element as a backend reports it, for loading: unlike {@link #provide}, a second element whose name has the
	 * same key (a backend with case-sensitive names) is added too. It takes over the name, the earlier one stays
	 * reachable by id and through its links. Logs a warning then.
	 *
	 * @throws JocException if the name is empty
	 */
	public TreeElement put(String name, ElementType type, long id) throws JocException {
		if (name == null || name.isEmpty()) {
			throw new JocException("Empty element name is not allowed.");
		}
		TreeElement element = new TreeElement(this, name, key(name), id, type);
		TreeElement previous = byKey.get(element.getKey());
		if (previous != null) {
			log.log(Level.WARNING, "Elements " + previous.getName() + " (id " + previous.getId() + ") and " + name + " (id " + id + ") of " + this.name
					+ " have the same key; looked up by name, " + name + " is found.");
		}
		add(element);
		return element;
	}

	/** As {@link #provide(String, ElementType, long)}, with a new local id (negative, counting down). */
	public TreeElement provide(String name, ElementType type) throws JocException {
		TreeElement existing = get(name);
		return existing != null ? existing : provide(name, type, --lastLocalId);
	}

	/**
	 * This tree's element for an element of any origin; created as a copy of its name, key, type and properties
	 * (position, visibility, operation, script; not its links or values) with the given id if there is none.
	 */
	public TreeElement provideCopy(IElement source, long id) {
		TreeElement existing = byKey.get(source.getKey());
		if (existing != null) {
			return existing;
		}
		TreeElement element = new TreeElement(this, source.getName(), source.getKey(), id, source.getType());
		element.setPosition(source.getPosition());
		element.setVisible(source.isVisible());
		element.setOperation(source.getOperation());
		element.setScript(source.getScript());
		add(element);
		return element;
	}

	private void add(TreeElement element) {
		byKey.put(element.getKey(), element);
		byId.put(element.getId(), element);
		if (element.parents.length == 0) {
			roots.put(element, Boolean.TRUE);
		}
	}

	/**
	 * Renames an element; it is found by the new name from now on, and no longer by the old one.
	 *
	 * @throws JocException if the name is empty or another element has it: that one could no longer be found
	 */
	public void rename(TreeElement element, String newName) throws JocException {
		if (newName == null || newName.isEmpty()) {
			throw new JocException("Empty element name is not allowed.");
		}
		TreeElement other = byKey.get(key(newName));
		if (other != null && other != element) {
			throw new JocException("Element " + element.getName() + " can't be renamed to " + newName + ": there is an element with this name.");
		}
		byKey.remove(element.getKey());
		element.rename(newName, key(newName));
		byKey.put(element.getKey(), element);
	}

	/** Gives an element another id. */
	public void changeId(TreeElement element, long newId) {
		byId.remove(element.getId());
		element.setId(newId);
		byId.put(newId, element);
	}

	/** Removes elements with all their links; their children without other parents become roots. */
	public void remove(Collection<TreeElement> elements) {
		if (elements.isEmpty()) {
			return;
		}
		Set<TreeElement> removed = Collections.newSetFromMap(new IdentityHashMap<>());
		for (TreeElement e : elements) {
			if (e != null && byKey.get(e.getKey()) == e) {
				removed.add(e);
			}
		}
		// elements that keep existing but lose a parent or a child: rewrite each of their arrays once. In order (children
		// before parents, element by element), since children left without a parent join the roots in this order.
		Set<TreeElement> touched = new LinkedHashSet<>(); // TreeElement equality is identity
		for (TreeElement e : elements) {
			if (e == null || !removed.contains(e)) {
				continue;
			}
			for (TreeElement c : e.children) {
				if (!removed.contains(c)) {
					touched.add(c);
				}
			}
			for (TreeElement p : e.parents) {
				if (!removed.contains(p)) {
					touched.add(p);
				}
			}
		}
		for (TreeElement t : touched) {
			retainLinks(t, x -> !removed.contains(x));
		}
		for (TreeElement e : removed) {
			e.parents = TreeElement.NONE;
			e.children = TreeElement.NONE;
			e.weights = null;
			byKey.remove(e.getKey());
			byId.remove(e.getId());
			roots.remove(e);
		}
	}

	/** Keeps only the parents and children of {@code element} that pass, and makes it a root if no parent is left. */
	private void retainLinks(TreeElement element, java.util.function.Predicate<TreeElement> keep) {
		int n = 0;
		for (TreeElement c : element.children) {
			if (keep.test(c)) {
				n++;
			}
		}
		if (n != element.children.length) {
			TreeElement[] kept = new TreeElement[n];
			int i = 0;
			for (TreeElement c : element.children) {
				if (keep.test(c)) {
					kept[i++] = c;
				}
			}
			element.children = n == 0 ? TreeElement.NONE : kept;
		}
		TreeElement[] parents = element.parents;
		n = 0;
		for (TreeElement p : parents) {
			if (keep.test(p)) {
				n++;
			}
		}
		if (n != parents.length) {
			TreeElement[] kept = new TreeElement[n];
			double[] keptWeights = element.weights == null ? null : new double[n];
			int i = 0;
			for (int j = 0; j < parents.length; j++) {
				if (keep.test(parents[j])) {
					if (keptWeights != null) {
						keptWeights[i] = element.weights[j];
					}
					kept[i++] = parents[j];
				}
			}
			element.parents = n == 0 ? TreeElement.NONE : kept;
			element.weights = compactWeights(keptWeights);
			if (n == 0) {
				roots.put(element, Boolean.TRUE);
			}
		}
	}

	/** Removes everything: elements, links, attributes and values. */
	public void clear() {
		for (TreeElement e : byKey.values()) {
			e.parents = TreeElement.NONE;
			e.children = TreeElement.NONE;
			e.weights = null;
			e.setAttributes(null);
		}
		byKey.clear();
		byId.clear();
		roots.clear();
		attributes = Map.of();
	}

	public int size() {
		return byKey.size();
	}

	/** All elements in order; a read-only view. */
	public Collection<TreeElement> elements() {
		return Collections.unmodifiableCollection(byKey.values());
	}

	/** All keys in order; a read-only view. */
	public Set<String> keys() {
		return Collections.unmodifiableSet(byKey.keySet());
	}

	/** The elements without parents, in order. */
	public List<TreeElement> roots() {
		return new ArrayList<>(roots.keySet());
	}

	public int rootCount() {
		return roots.size();
	}

	/** The elements without children, in order. */
	public List<TreeElement> bases() {
		List<TreeElement> result = new ArrayList<>();
		for (TreeElement e : byKey.values()) {
			if (e.children.length == 0) {
				result.add(e);
			}
		}
		return result;
	}

	public int baseCount() {
		int count = 0;
		for (TreeElement e : byKey.values()) {
			if (e.children.length == 0) {
				count++;
			}
		}
		return count;
	}

	/**
	 * A consolidated element outside the tree, named {@code _<tree name>_} with id 0, whose children are the roots: a
	 * single starting point for walks over a tree with several roots. A new object each call.
	 */
	public TreeElement syntheticRoot() {
		TreeElement root = new TreeElement(null, "_" + name + "_", "_" + name + "_", 0L, ElementType.ELEMENT_CONSOLIDATED);
		root.children = roots.isEmpty() ? TreeElement.NONE : roots.keySet().toArray(new TreeElement[0]);
		return root;
	}

	/**
	 * Sorts all elements by position (stable), renumbers the positions from 0 and puts the element order, the roots and
	 * every element's children in that order.
	 */
	public void sortByPosition() {
		List<TreeElement> sorted = new ArrayList<>(byKey.values());
		Comparator<TreeElement> byPosition = Comparator.comparingInt(TreeElement::getPosition);
		sorted.sort(byPosition);
		byKey.clear();
		roots.clear();
		for (int i = 0; i < sorted.size(); i++) {
			TreeElement e = sorted.get(i);
			e.setPosition(i);
			byKey.put(e.getKey(), e);
			if (e.parents.length == 0) {
				roots.put(e, Boolean.TRUE);
			}
		}
		for (TreeElement e : sorted) {
			if (e.children.length > 1) {
				Arrays.sort(e.children, byPosition);
			}
		}
	}

	// ---- links

	/**
	 * Adds links. Each one's parent and child must be in the tree: an element of this tree is taken as it is, any other
	 * is looked up by key. A link of an element to itself, one
	 * that would close a cycle, and a second link between the same two elements are left out (the first two with a
	 * warning). Children are appended to their parents' children in the order given. A null weight is kept as null; 1 is
	 * not stored.
	 *
	 * @throws JocException if a parent or child is not in the tree
	 */
	public void link(Collection<? extends IConsolidation> consolidations) throws JocException {
		if (consolidations == null || consolidations.isEmpty()) {
			return;
		}
		// collected first, so every element's arrays are written once however many links it gets
		Map<TreeElement, List<TreeElement>> newParents = new IdentityHashMap<>();
		Map<TreeElement, List<Double>> newWeights = new IdentityHashMap<>();
		Map<TreeElement, List<TreeElement>> newChildren = new IdentityHashMap<>();
		Map<TreeElement, Set<TreeElement>> parentSets = new IdentityHashMap<>();
		for (IConsolidation c : consolidations) {
			if (c.getParent() == null || c.getChild() == null) {
				continue;
			}
			TreeElement parent = own(c.getParent());
			TreeElement child = own(c.getChild());
			if (parent == child) {
				log.log(Level.WARNING, "Element " + child.getName() + " cannot be consolidated under itself in " + name + ". The consolidation is ignored.");
				continue;
			}
			Set<TreeElement> parentsOfChild = parentSets.computeIfAbsent(child, k -> {
				Set<TreeElement> s = Collections.newSetFromMap(new IdentityHashMap<>());
				s.addAll(Arrays.asList(k.parents));
				return s;
			});
			if (parentsOfChild.contains(parent)) {
				continue; // duplicate
			}
			if (isAncestorOrSelf(child, parent, newParents)) {
				log.log(Level.WARNING, "Failed to consolidate " + child.getName() + " under " + parent.getName() + " due to a circular reference in " + name
						+ ".");
				continue;
			}
			parentsOfChild.add(parent);
			newParents.computeIfAbsent(child, k -> new ArrayList<>(2)).add(parent);
			newWeights.computeIfAbsent(child, k -> new ArrayList<>(2)).add(c.getWeight());
			newChildren.computeIfAbsent(parent, k -> new ArrayList<>()).add(child);
		}
		for (Map.Entry<TreeElement, List<TreeElement>> entry : newParents.entrySet()) {
			TreeElement child = entry.getKey();
			List<TreeElement> added = entry.getValue();
			List<Double> addedWeights = newWeights.get(child);
			int old = child.parents.length;
			TreeElement[] parents = Arrays.copyOf(child.parents, old + added.size());
			double[] weights = new double[parents.length];
			for (int i = 0; i < old; i++) {
				weights[i] = child.weights == null ? 1.0 : child.weights[i];
			}
			for (int i = 0; i < added.size(); i++) {
				parents[old + i] = added.get(i);
				Double w = addedWeights.get(i);
				weights[old + i] = w == null ? Double.NaN : w;
			}
			child.parents = parents;
			child.weights = compactWeights(weights);
			roots.remove(child);
		}
		for (Map.Entry<TreeElement, List<TreeElement>> entry : newChildren.entrySet()) {
			TreeElement parent = entry.getKey();
			List<TreeElement> added = entry.getValue();
			int old = parent.children.length;
			TreeElement[] children = Arrays.copyOf(parent.children, old + added.size());
			for (int i = 0; i < added.size(); i++) {
				children[old + i] = added.get(i);
			}
			parent.children = children;
		}
	}

	/** The tree's own element as it is, any other element by key. */
	private TreeElement own(IElement element) throws JocException {
		return element instanceof TreeElement e && e.getTree() == this ? e : require(element);
	}

	/** Whether {@code candidate} is {@code element} or one of its ancestors, counting the links collected but not yet written. */
	private static boolean isAncestorOrSelf(TreeElement candidate, TreeElement element, Map<TreeElement, List<TreeElement>> pendingParents) {
		if (candidate == element) {
			return true;
		}
		if (element.parents.length == 0 && !pendingParents.containsKey(element)) {
			return false;
		}
		Set<TreeElement> seen = Collections.newSetFromMap(new IdentityHashMap<>());
		List<TreeElement> stack = new ArrayList<>();
		stack.add(element);
		while (!stack.isEmpty()) {
			TreeElement e = stack.removeLast();
			if (!seen.add(e)) {
				continue;
			}
			for (TreeElement p : e.parents) {
				if (p == candidate) {
					return true;
				}
				stack.add(p);
			}
			List<TreeElement> pending = pendingParents.get(e);
			if (pending != null) {
				for (TreeElement p : pending) {
					if (p == candidate) {
						return true;
					}
					stack.add(p);
				}
			}
		}
		return false;
	}

	/** Removes the element's links to its children; children left without a parent become roots. */
	public void unlinkChildren(TreeElement element) {
		TreeElement[] children = element.children;
		if (children.length == 0) {
			return;
		}
		element.children = TreeElement.NONE;
		for (TreeElement c : children) {
			retainLinks(c, p -> p != element);
		}
	}

	/** Removes the element's links to its parents; it becomes a root. */
	public void unlinkParents(TreeElement element) {
		TreeElement[] parents = element.parents;
		element.parents = TreeElement.NONE;
		element.weights = null;
		for (TreeElement p : parents) {
			retainLinks(p, c -> c != element);
		}
		roots.put(element, Boolean.TRUE);
	}

	/** Removes every link; every element becomes a root: the roots keep their order, the others follow in element order. */
	public void unlinkAll() {
		for (TreeElement e : byKey.values()) {
			e.parents = TreeElement.NONE;
			e.children = TreeElement.NONE;
			e.weights = null;
			roots.put(e, Boolean.TRUE);
		}
	}

	private static double[] compactWeights(double[] weights) {
		if (weights == null) {
			return null;
		}
		for (double w : weights) {
			if (w != 1.0) { // NaN (a null weight) is != 1.0 too
				return weights;
			}
		}
		return null;
	}

	/** Every link, element by element in order and children in their order. */
	public List<TreeConsolidation> consolidations() {
		List<TreeConsolidation> result = new ArrayList<>();
		for (TreeElement e : byKey.values()) {
			for (TreeElement c : e.children) {
				result.add(new TreeConsolidation(e, c, c.getWeight(e)));
			}
		}
		return result;
	}

	/**
	 * The ancestors: for each parent in order, the parent's own ancestors and then the parent. An element reachable over
	 * several paths appears once per path. With {@code includeElement}, the element comes first.
	 */
	public List<TreeElement> ancestors(TreeElement element, boolean includeElement) {
		List<TreeElement> result = new ArrayList<>();
		if (includeElement) {
			result.add(element);
		}
		collectAncestors(element, result);
		return result;
	}

	private static void collectAncestors(TreeElement element, List<TreeElement> result) {
		for (TreeElement p : element.parents) {
			collectAncestors(p, result);
			result.add(p);
		}
	}

	/** The descendants, depth first in child order, each once. With {@code includeElement}, the element comes first. */
	public List<TreeElement> descendants(TreeElement element, boolean includeElement) {
		Set<TreeElement> result = new LinkedHashSet<>();
		if (includeElement) {
			result.add(element);
		}
		collectDescendants(element, result);
		return new ArrayList<>(result);
	}

	private static void collectDescendants(TreeElement element, Set<TreeElement> result) {
		for (TreeElement c : element.children) {
			if (result.add(c)) { // else its descendants are in it already
				collectDescendants(c, result);
			}
		}
	}

	/** The length of the longest path from a root down to a base element: 0 for an empty tree, 1 for one without links. */
	public int levelsCount() {
		if (roots.isEmpty()) {
			return 0;
		}
		Map<TreeElement, Integer> heights = new IdentityHashMap<>();
		int max = 0;
		for (TreeElement r : roots.keySet()) {
			max = Math.max(max, height(r, heights));
		}
		return 1 + max;
	}

	private static int height(TreeElement element, Map<TreeElement, Integer> heights) {
		if (element.children.length == 0) {
			return 0;
		}
		Integer known = heights.get(element);
		if (known != null) {
			return known;
		}
		int max = 0;
		for (TreeElement c : element.children) {
			max = Math.max(max, height(c, heights));
		}
		heights.put(element, 1 + max);
		return 1 + max;
	}

	// ---- attributes

	/**
	 * Defines an attribute, replacing one with the same key (with a warning if its type differs).
	 *
	 * @throws JocException if the name is empty
	 */
	public TreeAttribute defineAttribute(String name, ElementType type) throws JocException {
		if (name == null || name.isEmpty()) {
			throw new JocException("Attribute name may not be empty.");
		}
		TreeAttribute attribute = new TreeAttribute(name, type, key(name));
		TreeAttribute existing = attributes.get(attribute.getKey());
		if (existing != null && existing.getType() != attribute.getType()) {
			log.log(Level.WARNING, "Attribute " + name + " already exists in " + this.name + " with type " + existing.getType() + "; it now has type "
					+ attribute.getType() + ".");
		}
		Map<String, TreeAttribute> next = new LinkedHashMap<>(attributes);
		next.put(attribute.getKey(), attribute);
		attributes = next;
		return attribute;
	}

	/** The attribute with that name (by key), null if there is none. */
	public TreeAttribute attribute(String name) {
		return name == null ? null : attributes.get(key(name));
	}

	/** All attributes in the order they were defined. */
	public List<TreeAttribute> attributes() {
		return new ArrayList<>(attributes.values());
	}

	/** Removes an attribute's definition and its values of every element. */
	public void removeAttribute(IAttribute attribute) {
		Map<String, TreeAttribute> remaining = new LinkedHashMap<>(attributes);
		remaining.remove(attribute.getKey());
		attributes = remaining;
		String key = attribute.getKey();
		for (TreeElement e : byKey.values()) {
			Map<String, Object> values = e.getStoredAttributes();
			if (values != null && values.containsKey(key)) {
				Map<String, Object> next = new HashMap<>(values);
				next.remove(key);
				e.setAttributes(next);
			}
		}
	}

	/**
	 * Sets an attribute's values, element by element; a null value leaves the element's value as it is. A string is
	 * stored trimmed (a string of blanks as one blank).
	 *
	 * @throws JocException if the arrays differ in length or an element is not in the tree
	 */
	public void setAttributeValues(IAttribute attribute, IElement[] elements, Object[] values) throws JocException {
		if (elements.length != values.length) {
			throw new JocException("Array elements and values have to be of same size.");
		}
		// values of one element collected first, so its map is copied once
		Map<TreeElement, Object> byElement = new LinkedHashMap<>();
		for (int i = 0; i < elements.length; i++) {
			TreeElement e = require(elements[i]);
			if (values[i] != null) {
				byElement.put(e, normalize(values[i]));
			}
		}
		String key = attribute.getKey();
		for (Map.Entry<TreeElement, Object> entry : byElement.entrySet()) {
			storeAttributeValue(entry.getKey(), key, entry.getValue());
		}
	}

	/** Removes an attribute's values of the given elements. */
	public void removeAttributeValues(IAttribute attribute, IElement[] elements) throws JocException {
		String key = attribute.getKey();
		for (IElement element : elements) {
			TreeElement e = require(element);
			Map<String, Object> values = e.getStoredAttributes();
			if (values != null && values.containsKey(key)) {
				Map<String, Object> next = new HashMap<>(values);
				next.remove(key);
				e.setAttributes(next);
			}
		}
	}

	/**
	 * Stores one value as it is (no trimming), by attribute key: for loaders and {@link AttributeSource}s. Copies the
	 * element's map.
	 */
	public void storeAttributeValue(TreeElement element, String attributeKey, Object value) {
		Map<String, Object> current = element.getStoredAttributes();
		Map<String, Object> next = current != null ? new HashMap<>(current) : new HashMap<>(4);
		if (value == null) {
			next.remove(attributeKey);
		} else {
			next.put(attributeKey, value);
		}
		element.setAttributes(next);
	}

	private static Object normalize(Object value) {
		if (!(value instanceof String s) || s.isEmpty()) {
			return value;
		}
		int start = 0;
		int end = s.length();
		while (start < end && Character.isWhitespace(s.charAt(start))) {
			start++;
		}
		while (end > start && Character.isWhitespace(s.charAt(end - 1))) {
			end--;
		}
		if (start == end) {
			return " ";
		}
		return start > 0 || end < s.length() ? s.substring(start, end) : s;
	}

	/** An unmodifiable copy without null values; null for none. */
	static Map<String, Object> compact(Map<String, Object> values) {
		if (values == null || values.isEmpty()) {
			return null;
		}
		boolean hasNull = false;
		for (Object v : values.values()) {
			if (v == null) {
				hasNull = true;
				break;
			}
		}
		if (!hasNull) {
			return Map.copyOf(values);
		}
		Map<String, Object> copy = new HashMap<>(values);
		copy.values().removeIf(Objects::isNull);
		return copy.isEmpty() ? null : Map.copyOf(copy);
	}
}
