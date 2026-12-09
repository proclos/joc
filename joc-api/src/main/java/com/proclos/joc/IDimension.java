/*
 * JOC (Java OLAP Connectivity)
 * Copyright (C) 2008-2013 Jedox AG, Freiburg, Germany (palojlib, relicensed to the LGPL, see NOTICE)
 * Copyright (C) 2018-2026 proclos flexco, Wien, Austria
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

package com.proclos.joc;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.proclos.joc.IElement.ElementType;

/**
 * Interface that represents a dimension in database
 * 
 * @author khaddadin
 *
 */
public interface IDimension extends IAttributeManager {

	/**
	 * olap dimension types
	 * 
	 * @author khaddadin
	 *
	 */
	public static enum DimensionType {
		/**
		 * normal dimension
		 */
		DIMENSION_NORMAL,
		/**
		 * system dimension
		 */
		DIMENSION_SYSTEM,
		/**
		 * attribute dimension
		 */
		DIMENSION_ATTRIBUTE,
		/**
		 * userinfo dimension
		 */
		DIMENSION_USERINFO,
		/**
		 * systemid dimension
		 */
		DIMENSION_SYSTEM_ID,
		/**
		 * dimension representing dynamic element
		 */
		DIMENSION_DYNAMIC,
		/**
		 * dimension representing dynamic element with dynamic (overlay) calculation of consolidates
		 */
		DIMENSION_DYNAMIC_CONSOLIDATES
	}

	/**
	 * Get the name of the dimension
	 * 
	 * @return name of the dimension
	 */
	public String getName();

	/**
	 * Get the ID of the Dimension
	 * 
	 * @return Dimension ID
	 */
	public Long getId();

	/**
	 * Get the dimension type {@link DimensionType}
	 * 
	 * @return type
	 */
	public DimensionType getType();

	/**
	 * Get the dimension info object {@link IDimensionInfo}
	 * 
	 * @return dimension info object
	 * @throws OlapException
	 *             exception from OLAP server
	 */
	public IDimensionInfo getDimensionInfo() throws OlapException;

	/**
	 * Get the list of elements in the dimension
	 * 
	 * @return list of elements
	 * @throws OlapException
	 *             exception from OLAP server
	 * @throws JocException
	 *             exception from the library itself
	 */
	public IElement[] getElements() throws OlapException, JocException;

	/**
	 * Get the list of the root elements in the dimension
	 * 
	 * @return list of root elements
	 * @throws OlapException
	 *             exception from OLAP server
	 * @throws JocException
	 *             exception from the library itself
	 */
	public IElement[] getRootElements() throws OlapException, JocException;

	/**
	 * Get the list of the bases elements in the dimension
	 * 
	 * @return list of leaf elements
	 * @throws OlapException
	 *             exception from OLAP server
	 * @throws JocException
	 *             exception from the library itself
	 */
	public IElement[] getBasesElements() throws OlapException, JocException;

	/**
	 * Get an element using its name
	 * 
	 * @param name
	 *            name of the element
	 * @return element object
	 * @throws OlapException
	 *             exception from OLAP server
	 * @throws JocException
	 *             exception from the library itself
	 */
	public IElement getElementByName(String name) throws OlapException, JocException;

	/**
	 * Get an array of elements using their names, an exception will be thrown if at least one of them does not exist
	 * 
	 * @param name
	 *            names array of the elements
	 * @return element array object
	 * @throws OlapException
	 *             exception from OLAP server
	 * @throws JocException
	 *             exception from the library itself
	 */
	public IElement[] getElementsByName(String[] name) throws OlapException, JocException;

	/**
	 * Get an attribute using its name
	 * 
	 * @param name
	 *            name of the attribute
	 * @return attribute object
	 * @throws OlapException
	 *             exception from OLAP server
	 * @throws JocException
	 *             exception from the library itself
	 */
	public IAttribute getAttributeByName(String name) throws OlapException, JocException;

	/**
	 * Create a list of elements
	 * 
	 * @param names
	 *            the names of the new elements
	 * @param types
	 *            the types of the new elements
	 * @throws OlapException
	 *             exception from OLAP server
	 * @throws JocException
	 *             exception from the library itself
	 */
	public void addElements(String[] names, ElementType[] types) throws OlapException, JocException;

	/**
	 * Create a list of elements with caller-chosen element ids. Only meaningful for backends that can assign ids (fluxolap); it exists so
	 * that a migration from another backend can keep the source's element ids, which are persisted outside the OLAP server (id-mode
	 * drillthrough tables, see {@code CubeProcessorBuilder}). Fails if an id is already taken in this dimension. Ids of elements
	 * created later without an explicit id continue after the highest id used. Not supported by default.
	 *
	 * @param names
	 *            the names of the new elements
	 * @param types
	 *            the types of the new elements
	 * @param ids
	 *            the ids of the new elements
	 * @throws OlapException
	 *             exception from OLAP server
	 * @throws JocException
	 *             exception from the library itself, or if the backend does not support explicit element ids
	 */
	public default void addElements(String[] names, ElementType[] types, int[] ids) throws OlapException, JocException {
		throw new JocException("Explicit element ids are not supported by this connection type.");
	}

	/**
	 * Create one element, this method does not invalidate the cache.
	 * 
	 * @param name
	 *            the name of the new element
	 * @param type
	 *            the type of the new element
	 * @return the newly created Element
	 * @throws OlapException
	 *             exception from OLAP server
	 * @throws JocException
	 *             exception from the library itself
	 */
	public IElement addBaseElement(String name, ElementType type) throws JocException, OlapException;

	/**
	 * Create one attribute, this method does not invalidate the cache.
	 * 
	 * @param name
	 *            the name of the new attribute
	 * @param type
	 *            the type of the new attribute
	 * @return the newly created attribute
	 * @throws OlapException
	 *             exception from OLAP server
	 * @throws JocException
	 *             exception from the library itself
	 */
	public IAttribute addAttribute(String name, ElementType type) throws JocException, OlapException;

	/**
	 * Create new attributes in this dimension
	 * 
	 * @param names
	 *            names of the new attributes
	 * @param types
	 *            types of the new attributes
	 * @throws OlapException
	 *             exception from OLAP server
	 * @throws JocException
	 *             exception from the library itself
	 */
	public void addAttributes(String[] names, ElementType[] types) throws JocException, OlapException;

	/**
	 * removes the elements
	 * 
	 * @param elements
	 *            names of the elements to be removed
	 * @throws OlapException
	 *             exception from OLAP server
	 * @throws JocException
	 *             exception from the library itself
	 */
	public void removeElements(IElement[] elements) throws OlapException, JocException;

	/**
	 * Removes the attributes
	 * 
	 * @param attributes
	 *            names of the attributes to be removed
	 * @throws OlapException
	 *             exception from OLAP server
	 * @throws JocException
	 *             exception from the library itself
	 */
	public void removeAttributes(IAttribute[] attributes) throws OlapException, JocException;

	/**
	 * Removes the attribute values for these element in this dimension
	 * 
	 * @param attribute
	 *            attribute
	 * @param elements
	 *            list of elements
	 * @throws OlapException
	 *             exception from OLAP server
	 * @throws JocException
	 *             exception from the library itself
	 */
	public void removeAttributeValues(IAttribute attribute, IElement[] elements) throws JocException, OlapException;

	/**
	 * Writes the attribute values for these elements
	 * 
	 * @param attribute
	 *            dimension attribute
	 * @param elements
	 *            dimension elements
	 * @param values
	 *            attribute new values
	 * @throws OlapException
	 *             exception from OLAP server
	 * @throws JocException
	 *             exception from the library itself
	 */
	public void addAttributeValues(IAttribute attribute, IElement[] elements, Object[] values) throws JocException, OlapException;

	/**
	 * remove the consolidations for these elements i.e. their children
	 * 
	 * @param elements
	 *            dimension elements
	 * @throws OlapException
	 *             exception from OLAP server
	 * @throws JocException
	 *             exception from the library itself
	 */
	public void removeConsolidations(IElement[] elements) throws OlapException, JocException;

	/**
	 * Replaces the dimension's consolidation structure with the given one. The in-memory dimensions ({@code TreeDimension},
	 * etlcore's {@code TreeManager}) and the fluxolap driver replace the <b>whole</b> structure: whatever is not in
	 * {@code consolidations} is unlinked. Only the Palo server replaces just the children of the parents given. Pass the
	 * complete structure, or use {@link #addConsolidations} to add links.
	 *
	 * @param consolidations
	 *            element parent-child relationships
	 * @throws OlapException
	 *             exception from OLAP server
	 * @throws JocException
	 *             exception from the library itself
	 */
	public void updateConsolidations(IConsolidation[] consolidations) throws OlapException, JocException;

	/**
	 * Adds parent-child links and keeps every existing one. A link that exists already is not added again (the drivers
	 * may take its new weight). The default rewrites the whole structure with {@link #updateConsolidations}: the current
	 * links plus the new ones; implementations that can add directly override it.
	 *
	 * @param consolidations
	 *            the links to add
	 * @throws OlapException
	 *             exception from OLAP server
	 * @throws JocException
	 *             exception from the library itself
	 */
	public default void addConsolidations(IConsolidation[] consolidations) throws OlapException, JocException {
		if (consolidations == null || consolidations.length == 0) {
			return;
		}
		List<IConsolidation> all = new ArrayList<>(Arrays.asList(getConsolidations()));
		Set<String> present = new HashSet<>();
		for (IConsolidation c : all) {
			present.add(c.getParent().getName() + '\u0000' + c.getChild().getName());
		}
		for (IConsolidation c : consolidations) {
			if (present.add(c.getParent().getName() + '\u0000' + c.getChild().getName())) {
				all.add(c);
			}
		}
		updateConsolidations(all.toArray(new IConsolidation[0]));
	}

	/**
	 * create a consolidation object, no change is yet done to the dimension
	 * 
	 * @param parent
	 *            parent element
	 * @param child
	 *            child element
	 * @param weight
	 *            child weight
	 * @return the consolidation object
	 */
	public IConsolidation newConsolidation(IElement parent, IElement child, double weight);

	/**
	 * Get a list of attributes for this dimension
	 * 
	 * @return attributes dimension attributes
	 * @throws OlapException
	 *             exception from OLAP server
	 * @throws JocException
	 *             exception from the library itself
	 */
	public IAttribute[] getAttributes() throws OlapException, JocException;

	/**
	 * rename a dimension
	 * 
	 * @param newname
	 *            new dimension name
	 * @throws OlapException
	 *             exception from OLAP server
	 * @throws JocException
	 *             exception from the library itself
	 */
	public void rename(String newname) throws OlapException, JocException;

	/**
	 * get a map that maps each element name to its children
	 * 
	 * @return map the map
	 * @throws OlapException
	 *             exception from OLAP server
	 */
	public Map<String, IElement[]> getChildrenMap() throws OlapException;

	/**
	 * get a map that maps each element name to a sub map which maps the element attribute names to their corresponding values for that element
	 * 
	 * @return map the map
	 * @throws OlapException
	 *             exception from OLAP server
	 */
	public Map<String, Map<IAttribute, Object>> getAttributesMap() throws OlapException;

	/**
	 * get a map that maps each element name to a sub map which maps the elements' parents to their weights for that element
	 * 
	 * @return map the map
	 * @throws OlapException
	 *             exception from OLAP server
	 */
	public Map<String, Map<String, Double>> getWeightsMap() throws OlapException;

	/**
	 * check if at least one C-Element exists
	 * 
	 * @return true, if at least one C-element exists
	 */
	public boolean hasConsolidatedElements();

	/**
	 * clear all consolidations that exists in the dimension
	 * 
	 * @return number of C-Elements that were converted to base element
	 */
	public int removeAllConsolidations();

	/**
	 * Add new elements with the given type or simply change type of existing elements
	 * 
	 * @param elements
	 *            element to append
	 * @throws OlapException
	 *             exception from OLAP server
	 * @throws JocException
	 *             exception from the library itself
	 */
	public void appendElements(IElement[] elements) throws OlapException, JocException;

	/**
	 * move a list of elements to new positions
	 * 
	 * @param elements
	 *            elements to move
	 * @param positions
	 *            new positions
	 * @throws OlapException
	 *             exception from OLAP server
	 * @throws JocException
	 *             exception from the library itself
	 */
	public void moveElements(IElement[] elements, Integer[] positions) throws OlapException, JocException;

	public IElement getElementById(long id) throws OlapException, JocException;

	public IElement renameElement(String oldName, String newName) throws JocException;

	public List<? extends IElement> getAncestors(IElement element, boolean includeElement) throws JocException;

	public List<? extends IElement> getDescendants(IElement element, boolean includeElement) throws JocException;

	public default IDatabase getDatabase() {
		return null;
	}

	public default IDimension load() {
		return null;
	};

	public default void unload() {
	};

	public default boolean isLoaded() {
		return true;
	};

	public default void checkUnload(long expiry) {
	}

	/**
	 * The key under which an element name is looked up in this dimension: two names with the same key are the same element. colibri's
	 * dimensions fold case and Unicode forms (ICU, see etlcore's {@code IcuCollationUtil}); a driver decides for its own.
	 */
	public String getKey(String name);

	public default int getBaseElementCount() {
		return getBasesElements().length;
	}

	/**
	 * Hint that a caller has finished a meaningful write (or batch of writes) to this
	 * dimension (elements, hierarchy, or attribute values) and now is a good moment to
	 * compact/optimize its storage, if the backend benefits from doing so -- e.g. a
	 * backend that stores attribute values as cells in a per-dimension backing cube
	 * (see {@link ICube#compact()}) would compact that cube here. Default is a no-op --
	 * legacy Palo has no equivalent concept, and every backend must remain correct if
	 * this is never called at all; it is purely a memory/performance optimization,
	 * never a correctness requirement. Deliberately never called automatically after an
	 * ordinary write, for the same reason as {@link ICube#compact()}.
	 */
	public default void compact() {
	}

	/**
	 * Hint that a caller is about to read {@code attributes}' values for (most
	 * of) this dimension's elements -- e.g. an attribute export about to loop
	 * over every element for a fixed set of attribute columns -- so a backend
	 * that resolves attribute values lazily (on first access, see
	 * {@link #getAttributes()}) can bulk-load them up front in one or a few
	 * calls instead of paying for each one on first access mid-loop. Default
	 * is a no-op -- legacy Palo (and any backend without lazy attribute
	 * values) has nothing to preload. Purely a memory/performance
	 * optimization, never a correctness requirement: every backend must
	 * remain correct if this is never called at all, and every value is
	 * still resolved lazily on demand regardless.
	 *
	 * @param attributes
	 *            the attributes whose values are about to be read broadly; a null or empty collection is a no-op
	 */
	public default void preloadAttributes(Collection<? extends IAttribute> attributes) {
	}

	public default boolean hasElementsWithMultipleParents() {
		for (IElement e : getElements()) {
			if (e.getParentCount() > 1)
				return true;
		}
		return false;
	}

	/**
	 * When the dimension last changed (created, renamed, elements created, deleted, renamed,
	 * moved or retyped, consolidations changed): the state of its structure. Attribute values
	 * are cells of the attribute cube and have that cube's {@link ICube#getLastModified()}.
	 * Default is {@code null}, "unknown" -- legacy Palo has no such value. The fluxolap
	 * backend also answers {@code null} for a dimension last changed before the engine
	 * recorded the time.
	 *
	 * @return the time of the last change, or {@code null} if unknown
	 * @throws OlapException exception from OLAP server
	 */
	public default Instant getLastModified() throws OlapException {
		return null;
	}

	public Collection<? extends IElement> getElementsSet();

	public Set<String> getKeySet();

	public Map<String, List<IElement>> getAttributeSearch(IAttribute attribute);

	public List<? extends IElement> getElementsByAttribute(IAttribute attribute, String value);

	public IElement getRoot();

	public Object getAttributeValue(IAttribute attribute, IElement element, boolean verify) throws JocException;

	public void setAutoCommit(boolean autoCommit);

	public boolean isAutoCommit();

	public IConsolidation[] getConsolidations();

	public Set<IConsolidation> getConsolidationSet(IElement node, boolean unique);

	public int getLevelsCount();

}
