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

package com.proclos.joc.palo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantReadWriteLock;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.proclos.joc.core.Cell;
import com.proclos.joc.core.ElementTree;
import com.proclos.joc.core.IcuKeys;
import com.proclos.joc.core.TreeAttribute;
import com.proclos.joc.core.TreeDimension;
import com.proclos.joc.core.TreeElement;
import com.proclos.joc.OlapException;
import com.proclos.joc.JocException;
import com.proclos.joc.palo.http.DimensionHandler;
import com.proclos.joc.palo.http.DimensionHandler.ElementDescription;
import com.proclos.joc.palo.http.ElementHandler;
import com.proclos.joc.palo.http.Helpers;
import com.proclos.joc.IAttribute;
import com.proclos.joc.IConsolidation;
import com.proclos.joc.ICube.CellsExportType;
import com.proclos.joc.IDatabase;
import com.proclos.joc.IDimension;
import com.proclos.joc.IDimensionInfo;
import com.proclos.joc.IElement;
import com.proclos.joc.IElement.ElementType;
import com.proclos.joc.core.DimensionInfo;

/**
 * A dimension of a Palo server, cached in memory by joc-core's {@link TreeDimension} (before the JOC driver split:
 * etlcore's {@code TreeManager}): {@link #load()} reads elements, links and attribute values; writes go to the server
 * first and then into the cache. Names are looked up by {@link IcuKeys#key}.
 */
public class Dimension extends TreeDimension {

	private static final Logger log = LogManager.getLogger(Dimension.class);

	private class IdConsolidation implements IConsolidation {

		private IElement parent;
		private Integer childId;
		private Double weight;

		public IdConsolidation(IElement parent, Integer childId, Double weight) {
			this.parent = parent;
			this.childId = childId;
			this.weight = weight;
		}

		@Override
		public IElement getParent() {
			return parent;
		}

		@Override
		public IElement getChild() {
			return getElementById(childId);
		}

		@Override
		public Double getWeight() {
			return weight;
		}

	}

	/* final variables are not part of the cache */
	private final DimensionHandler dimensionhandler;
	private final IDatabase database;

	/* variables needed for the cache */
	protected IDimensionInfo info;
	private boolean loaded = false;
	private ReentrantReadWriteLock lock = new ReentrantReadWriteLock();
	private Long timestamp;

	public Dimension(DimensionHandler dimensionHandler, long id, String name, IDatabase database, DimensionType type, String attributeDimensionId,
			String attributeCubeId, String maximumLevel, String maximumIndent, String maximumDepth, String token, String numberOfElements)
			throws OlapException, JocException {
		super(new ElementTree(name, IcuKeys::key));
		setId(id);
		setType(type);
		this.dimensionhandler = dimensionHandler;
		this.database = database;
		this.info = new DimensionInfo(attributeDimensionId, attributeCubeId, maximumLevel, maximumIndent, maximumDepth, token, numberOfElements);
	}

	protected int getIntId() {
		return getId().intValue();
	}

	/**
	 * Get the dimension info object {@link IDimensionInfo}
	 * 
	 * @return dimension info object
	 * @throws OlapException
	 *             exception from OLAP server
	 */
	public IDimensionInfo getDimensionInfo() throws OlapException {
		return info;
	}

	private DimensionInfo calculateDimensionInfo() {
		return dimensionhandler.getInfo(this.database.getId(), getIntId());
	}

	public void addElements(String[] names, ElementType[] types) throws OlapException, JocException {
		try {
			lock.writeLock().lock();
			dimensionhandler.addElements(database.getId(), getIntId(), names, types);
			info = calculateDimensionInfo();
			refreshElements(Arrays.asList(names).stream().map(n -> getKey(n)).collect(Collectors.toSet())); // refresh ids and positions
		} finally {
			database.setDirty(true);
			lock.writeLock().unlock();
		}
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
	public TreeElement addBaseElement(String name, ElementType type) throws JocException, OlapException {
		try {
			lock.writeLock().lock();
			ElementDescription e = dimensionhandler.addBaseElement(database, getIntId(), name, type);
			info = calculateDimensionInfo();
			TreeElement element = tree.get(name);
			if (element != null) {
				tree.changeId(element, e.getId());
				element.setBaseType(e.getElementType());
			} else {
				element = tree.provide(name, e.getElementType(), e.getId());
			}
			element.setPosition(e.getPosition());
			return element;
		} finally {
			database.setDirty(true);
			lock.writeLock().unlock();
		}
	}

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
	public TreeAttribute addAttribute(String name, ElementType type) throws JocException, OlapException {
		databaseLock().lock();
		try {
			lock.writeLock().lock();
			getAttributeDimension().addBaseElement(name, type); // add as element in attribute dimension
			return super.addAttribute(name, type);
		} finally {
			database.setDirty(true);
			lock.writeLock().unlock();
			databaseLock().unlock();
		}
	}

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
	public void addAttributes(String[] names, ElementType[] types) throws JocException, OlapException {
		databaseLock().lock();
		try {
			lock.writeLock().lock();
			getAttributeDimension().addElements(names, types);
			super.addAttributes(names, types);
		} finally {
			database.setDirty(true);
			lock.writeLock().unlock();
			databaseLock().unlock();
		}
	}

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
	public void removeElements(IElement[] elements) throws OlapException, JocException {
		try {
			lock.writeLock().lock();
			if (elements.length > 0) {
				int[] ids = new int[elements.length];
				for (int i = 0; i < elements.length; i++) {
					IElement e = getElementById(elements[i].getId());
					if (e == null)
						throw new JocException("Element " + elements[i].getName() + " can not be deleted. It does not exist in dimension " + getName() + ".");
					ids[i] = e.getId().intValue();
				}
				dimensionhandler.removeElements(database.getId(), getIntId(), ids);
			}
			super.removeElements(elements);
		} finally {
			database.setDirty(true);
			lock.writeLock().unlock();
		}
	}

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
	public void removeAttributes(IAttribute[] attributes) throws OlapException, JocException {
		databaseLock().lock();
		try {
			lock.writeLock().lock();
			List<IElement> elements = Arrays.asList(attributes).stream().map(a -> getAttributeDimension().getElementByName(a.getName())).filter(e -> e != null).collect(Collectors.toList());
			super.removeAttributes(attributes);
			getAttributeDimension().removeElements(elements.toArray(new IElement[elements.size()]));
		} finally {
			database.setDirty(true);
			lock.writeLock().unlock();
			databaseLock().unlock();
		}
	}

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
	public void removeAttributeValues(IAttribute attribute, IElement[] elements) throws JocException, OlapException {
		databaseLock().lock();
		try {
			lock.writeLock().lock();
			if (elements.length > 0) {
				dimensionhandler.removeAttributeValues(database, this.info.getAttributeCubeId(), this.info.getAttributeDimensionId(),
						getAttributeDimension().getElementByName(attribute.getName()).getId().intValue(), elements);
			}
			super.removeAttributeValues(attribute, elements);
		} finally {
			database.setDirty(true);
			lock.writeLock().unlock();
			databaseLock().unlock();
		}
	}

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
	public void addAttributeValues(IAttribute attribute, IElement[] elements, Object[] values) throws JocException, OlapException {
		databaseLock().lock();
		try {
			lock.writeLock().lock();
			if (elements.length > 0) {
				IElement element = getAttributeDimension().getElementByName(attribute.getName());
				if (element != null) {
					dimensionhandler.addAttributeValues(database, this.info.getAttributeCubeId(), this.info.getAttributeDimensionId(),
							element.getId().intValue(), elements, values);
				}
			}
			super.addAttributeValues(attribute, elements, values);
		} finally {
			database.setDirty(true);
			lock.writeLock().unlock();
			databaseLock().unlock();
		}
	}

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
	public void removeConsolidations(IElement[] elements) throws OlapException, JocException {
		try {
			lock.writeLock().lock();
			if (elements.length > 0) {
				dimensionhandler.removeConsolidations(database.getId(), getIntId(), elements);
				info = calculateDimensionInfo();
			}
			super.removeConsolidations(elements);
		} finally {
			database.setDirty(true);
			lock.writeLock().unlock();
		}
	}

	/**
	 * update the consolidation for the elements mentioned as parents in the consolidations set.
	 * 
	 * @param consolidations
	 *            element parent-child relationships
	 * @throws OlapException
	 *             exception from OLAP server
	 * @throws JocException
	 *             exception from the library itself
	 */
	public void updateConsolidations(IConsolidation[] consolidations) throws OlapException, JocException {
		try {
			lock.writeLock().lock();
			if (consolidations.length > 0) {
				dimensionhandler.updateConsolidations(database.getId(), getIntId(), consolidations);
				info = calculateDimensionInfo();
				super.updateConsolidations(consolidations);
			} else {
				removeAllConsolidations();
			}
		} finally {
			database.setDirty(true);
			lock.writeLock().unlock();
		}
	}

	/**
	 * Adds links and keeps the existing ones. The Palo server replaces the children of each parent it is given, so every
	 * affected parent goes with its current children plus the new ones; the other parents are not sent. Then the links
	 * are added to the in-memory tree as well.
	 */
	@Override
	public void addConsolidations(IConsolidation[] consolidations) throws OlapException, JocException {
		if (consolidations == null || consolidations.length == 0) {
			return;
		}
		try {
			lock.writeLock().lock();
			Map<String, List<IConsolidation>> byParent = new LinkedHashMap<>();
			for (IConsolidation c : consolidations) {
				byParent.computeIfAbsent(c.getParent().getName(), k -> new ArrayList<>()).add(c);
			}
			List<IConsolidation> sent = new ArrayList<>();
			for (List<IConsolidation> added : byParent.values()) {
				Set<String> children = new HashSet<>();
				IElement parent = getElementByName(added.get(0).getParent().getName());
				if (parent != null) {
					for (IElement child : parent.getChildren()) {
						Double weight = child.getWeight(parent);
						sent.add(newConsolidation(parent, child, weight != null ? weight : 1.0));
						children.add(child.getName());
					}
				}
				for (IConsolidation c : added) {
					if (children.add(c.getChild().getName())) {
						sent.add(c);
					}
				}
			}
			dimensionhandler.updateConsolidations(database.getId(), getIntId(), sent.toArray(new IConsolidation[0]));
			info = calculateDimensionInfo();
			super.addConsolidations(consolidations);
		} finally {
			database.setDirty(true);
			lock.writeLock().unlock();
		}
	}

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
	public void rename(String newname) throws OlapException, JocException {
		try {
			lock.writeLock().lock();
			dimensionhandler.rename(database, getIntId(), Helpers.urlEncode(newname)); // the new name (sent the current one until 2026-11-14)
			super.rename(newname);
		} finally {
			database.setDirty(true);
			lock.writeLock().unlock();
		}
	}

	/**
	 * clear all consolidations that exists in the dimension
	 * 
	 * @return number of C-Elements that were converted to base element
	 */
	public int removeAllConsolidations() {
		try {
			lock.writeLock().lock();
			List<IElement> consolidatedElements = new ArrayList<>();
			for (IElement e : getElements()) {
				if (e.getChildCount() != 0) {
					consolidatedElements.add(e);
				}
			}
			dimensionhandler.removeConsolidations(database.getId(), getIntId(), consolidatedElements.toArray(new IElement[consolidatedElements.size()]));
			info = calculateDimensionInfo();
			return super.removeAllConsolidations();
		} finally {
			database.setDirty(true);
			lock.writeLock().unlock();
		}
	}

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
	public void appendElements(IElement[] elements) throws OlapException, JocException {
		try {
			lock.writeLock().lock();
			dimensionhandler.addElements(database.getId(), getIntId(), elements);
			info = calculateDimensionInfo();
			refreshElements(Arrays.asList(elements).stream().map(e -> e.getKey()).collect(Collectors.toSet()));
		} finally {
			database.setDirty(true);
			lock.writeLock().unlock();
		}
	}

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
	public void moveElements(IElement[] elements, Integer[] positions) throws OlapException, JocException {
		try {
			lock.writeLock().lock();
			dimensionhandler.moveElements(database.getId(), getIntId(), elements, positions);
			super.moveElements(elements, positions);
		} finally {
			database.setDirty(true);
			lock.writeLock().unlock();
		}
	}

	public TreeElement renameElement(String oldName, String newName) throws JocException {
		try {
			lock.writeLock().lock();
			IElement existing = getElementByName(oldName);
			if (existing != null) {
				// the element's new name (sent the dimension's name until 2026-11-14)
				new ElementHandler(dimensionhandler.getHttpHandler()).rename(database.getId(), getIntId(), existing.getId().intValue(),
						Helpers.urlEncode(newName));
				return super.renameElement(oldName, newName);
			} else {
				return null;
			}
		} finally {
			database.setDirty(true);
			lock.writeLock().unlock();
		}
	}

	/**
	 * Get the list of elements in the dimension
	 * 
	 * @param withAttributes
	 *            true get the element attribute information as well, false this information will be ignored.
	 * @return list of elements
	 * @throws OlapException
	 *             exception from OLAP server
	 * @throws JocException
	 *             exception from the library itself
	 */
	public TreeElement[] getElements() throws OlapException, JocException {
		try {
			lock.readLock().lock();
			return super.getElements();
		} finally {
			lock.readLock().unlock();
		}
	}

	/**
	 * Get the list of the root elements in the dimension
	 * 
	 * @param withAttributes
	 *            true get the element attributes information as well, false this information will be ignored.
	 * @return list of root elements
	 * @throws OlapException
	 *             exception from OLAP server
	 * @throws JocException
	 *             exception from the library itself
	 */
	public TreeElement[] getRootElements() throws OlapException, JocException {
		try {
			lock.readLock().lock();
			return super.getRootElements();
		} finally {
			lock.readLock().unlock();
		}
	}

	/**
	 * Get the list of the bases elements in the dimension
	 * 
	 * @param withAttributes
	 *            true get the element attributes information as well, false this information will be ignored.
	 * @return list of root elements
	 * @throws OlapException
	 *             exception from OLAP server
	 * @throws JocException
	 *             exception from the library itself
	 */
	public TreeElement[] getBasesElements() throws OlapException, JocException {
		try {
			lock.readLock().lock();
			return super.getBasesElements();
		} finally {
			lock.readLock().unlock();
		}
	}

	/**
	 * Get an element using its name
	 * 
	 * @param name
	 *            name of the element
	 * @param withAttributes
	 *            true get the element attributes information as well, false this information will be ignored.
	 * @return element object
	 * @throws OlapException
	 *             exception from OLAP server
	 * @throws JocException
	 *             exception from the library itself
	 */
	public TreeElement getElementByName(String name) throws OlapException, JocException {
		try {
			lock.readLock().lock();
			return super.getElementByName(name);
		} finally {
			lock.readLock().unlock();
		}
	}

	/**
	 * Get an array of elements using their names, an exception will be thrown if at least one of them does not exist
	 * 
	 * @param name
	 *            names array of the elements
	 * @param withAttributes
	 *            true get the element attributes information as well, false this information will be ignored.
	 * @return element array object
	 * @throws OlapException
	 *             exception from OLAP server
	 * @throws JocException
	 *             exception from the library itself
	 */
	public TreeElement[] getElementsByName(String[] name, boolean withAttributes) throws OlapException, JocException {
		try {
			lock.readLock().lock();
			return super.getElementsByName(name);
		} finally {
			lock.readLock().unlock();
		}
	}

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
	public TreeAttribute getAttributeByName(String name) throws OlapException, JocException {
		try {
			lock.readLock().lock();
			return super.getAttributeByName(name);
		} finally {
			lock.readLock().unlock();
		}
	}

	/**
	 * Get a list of attributes for this dimension
	 * 
	 * @return attributes dimension attributes
	 * @throws OlapException
	 *             exception from OLAP server
	 * @throws JocException
	 *             exception from the library itself
	 */
	public TreeAttribute[] getAttributes() throws OlapException, JocException {
		try {
			lock.readLock().lock();
			return super.getAttributes();
		} finally {
			lock.readLock().unlock();
		}
	}

	/**
	 * get a map that maps each element name to its children
	 * 
	 * @return map the map
	 * @throws OlapException
	 *             exception from OLAP server
	 */
	public Map<String, IElement[]> getChildrenMap() throws OlapException {
		try {
			lock.readLock().lock();
			return super.getChildrenMap();
		} finally {
			lock.readLock().unlock();
		}
	}

	/**
	 * get a map that maps each element name to a sub map which maps the element attribute names to their corresponding values for that element
	 * 
	 * @return map the map
	 * @throws OlapException
	 *             exception from OLAP server
	 */
	public Map<String, Map<IAttribute, Object>> getAttributesMap() throws OlapException {
		try {
			lock.readLock().lock();
			return super.getAttributesMap();
		} finally {
			lock.readLock().unlock();
		}
	}

	/**
	 * get a map that maps each element name to a sub map which maps the elements' parents to their weights for that element
	 * 
	 * @return map the map
	 * @throws OlapException
	 *             exception from OLAP server
	 */
	public Map<String, Map<String, Double>> getWeightsMap() throws OlapException {
		try {
			lock.readLock().lock();
			return super.getWeightsMap();
		} finally {
			lock.readLock().unlock();
		}
	}

	public TreeElement getElementById(int id) throws OlapException, JocException {
		try {
			lock.readLock().lock();
			return super.getElementById(id);
		} finally {
			lock.readLock().unlock();
		}
	}

	public List<TreeElement> getAncestors(IElement element, boolean includeElement) throws JocException {
		try {
			lock.readLock().lock();
			return super.getAncestors(element, includeElement);
		} finally {
			lock.readLock().unlock();
		}
	}

	public List<TreeElement> getDescendants(IElement element, boolean includeElement) throws JocException {
		try {
			lock.readLock().lock();
			return super.getDescendants(element, includeElement);
		} finally {
			lock.readLock().unlock();
		}
	}

	private boolean attributesAllowed() {
		// check on type is not correct as some system dimensions can have attributes, some not.
		// these id's are already set on the creation of the dimension (not only when first attribute is created)
		return info.getAttributeDimensionId() != -1 && info.getAttributeCubeId() != -1;
	}

	private IDimension getAttributeDimension() {
		return this.database.getDimensionById(info.getAttributeDimensionId());
	}

	/** The attribute cube's dimensions, not loaded (getDimensionById would load them, this one again among them). */
	private IDimension[] attributeCubeDimensions() {
		Map<Integer, IDimension> byId = Arrays.stream(database.getDimensions()).collect(Collectors.toMap(d -> d.getId().intValue(), Function.identity()));
		return Arrays.stream(database.getCubeById(info.getAttributeCubeId()).getCubeInfo().getDimensionIds()).mapToObj(byId::get).toArray(IDimension[]::new);
	}

	/**
	 * The database's read lock. Whatever needs the database while it holds this dimension's write lock takes it first: the
	 * order is database, then dimension, as in the database's own methods (unload, removeDimension).
	 */
	private Lock databaseLock() {
		return ((Database) database).readLock();
	}

	private void refreshElements(Set<String> names) {
		String[][] response = dimensionhandler.getElementsRaw(getIntId(), database);
		for (int i = 1; i < response.length; i++) {
			String name = response[i][1];
			String key = getKey(name);
			if (names.contains(key)) {
				long elementId = Long.parseLong(response[i][0]);
				int position = Integer.parseInt(response[i][2]);
				ElementType type = dimensionhandler.parseType(Integer.parseInt(response[i][6]));
				TreeElement e = tree.getByKey(key);
				if (e != null) {
					tree.changeId(e, elementId);
					e.setBaseType(type);
				} else {
					e = tree.provide(name, type, elementId);
				}
				e.setPosition(position);
			}
		}
	}

	public IDimension load() {
		databaseLock().lock();
		try {
			lock.writeLock().lock();
			log.debug("Starting to load dimension: " + getName());
			if (!loaded) {
				tree.clear(); // clear all existing data
				boolean checkAttributes = attributesAllowed();
				Map<Long, IAttribute> attributeLookup = new HashMap<>();
				// long timestamp = System.currentTimeMillis();
				if (checkAttributes) {
					for (IElement att : getAttributeDimension().getElements()) {
						attributeLookup.put(att.getId(), tree.defineAttribute(att.getName(), att.getType()));
					}
				}
				int attributesNum = tree.attributes().size();

				// resolved here, not in the side thread: it would wait for the database's lock behind a waiting writer, which waits for us
				IDimension[] cubeDimensions = !DimensionType.DIMENSION_ATTRIBUTE.equals(getType()) && attributesNum > 0 ? attributeCubeDimensions() : null;

				CompletableFuture<String[][]> elementFuture = CompletableFuture.supplyAsync(() -> dimensionhandler.getElementsRaw(getIntId(), database), PaloExecutors.POOL);
				CompletableFuture<HashMap<List<Integer>, Cell>> attributeFuture = CompletableFuture.supplyAsync(() -> cubeDimensions == null ? null
						: dimensionhandler.getCubeHandler().extractCellsMap(database.getId(), info.getAttributeCubeId(), CellsExportType.BOTH, 10000000, true, false,
								true, new IElement[][] { null, null }, cubeDimensions), PaloExecutors.POOL);

				try {
					String[][] response = elementFuture.get();
					List<IConsolidation> consolidations = new ArrayList<>();
					for (int i = 1; i < response.length; i++) {

						Long elementId = Long.parseLong(response[i][0]);
						String name = response[i][1];
						int position = Integer.parseInt(response[i][2]);
						ElementType type = dimensionhandler.parseType(Integer.parseInt(response[i][6]));
						String[] parentsIds = (response[i][8].equals("") ? new String[0] : (response[i][8]).split(","));
						int[] parentsIdsInt = new int[parentsIds.length];
						for (int j = 0; j < parentsIds.length; j++) {
							parentsIdsInt[j] = Integer.parseInt(parentsIds[j]);
						}
						String[] childrenIds = (response[i][10].equals("") ? new String[0] : (response[i][10]).split(","));
						String[] weights = ((response[i][11].equals("")) ? new String[0] : (response[i][11]).split(","));
						if (tree.get(name) == null) { // the first of several elements with the same key wins
							TreeElement element = tree.provide(name, type, elementId);
							element.setPosition(position);

							// The number of children and weight should be the same
							for (int j = 0; j < childrenIds.length; j++) {
								IConsolidation cons = new IdConsolidation(element, Integer.parseInt(childrenIds[j]), Double.parseDouble(weights[j]));
								consolidations.add(cons);
							}
						}

					}
					tree.link(consolidations);

					HashMap<List<Integer>, Cell> cellsMap = attributeFuture.get();
					if (cellsMap != null) {
						for (TreeElement e : tree.elements()) {
							Map<String, Object> attValues = new HashMap<>(attributeLookup.size(), 1);
							for (Entry<Long, IAttribute> entry : attributeLookup.entrySet()) {
								List<Integer> path = new ArrayList<>(2);
								path.add(entry.getKey().intValue());
								path.add(e.getId().intValue());
								Cell cell = cellsMap.get(path);// the form e.g. 1,32
								if (cell != null) {
									attValues.put(entry.getValue().getKey(), cell.getValue());
								}
							}
							if (!attValues.isEmpty()) {
								e.setAttributes(attValues);
							}
						}
					}

					loaded = true;
					log.debug("Finished loading dimension: " + getName());

				} catch (ExecutionException ee) {
					tree.clear(); // a part of the elements must not pass for the dimension
					throw new OlapException("Dimension " + getName() + " not loaded: " + (ee.getCause() != null ? ee.getCause().getMessage() : ee.getMessage()));
				} catch (InterruptedException ie) {
					Thread.currentThread().interrupt();
					tree.clear();
					throw new OlapException("Dimension " + getName() + " not loaded: interrupted.");
				}
			}
			return this;
		} finally {
			timestamp = System.currentTimeMillis();
			lock.writeLock().unlock();
			databaseLock().unlock();
		}
	}

	public synchronized void unload() {
		try {
			lock.writeLock().lock();
			if (loaded) {
				tree.clear();
				loaded = false;
				timestamp = null;
			}
		} finally {
			lock.writeLock().unlock();
		}
	}

	public boolean isLoaded() {
		if (loaded) {
			timestamp = System.currentTimeMillis();
		}
		return loaded;
	}

	public void checkUnload(long expiry) {
		if (loaded && (System.currentTimeMillis() - expiry * 1000 * 60 > timestamp)) {
			unload();
		}
	}

	public IDatabase getDatabase() {
		return database;
	}

}
