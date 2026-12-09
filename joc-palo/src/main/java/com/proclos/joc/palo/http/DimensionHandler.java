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

package com.proclos.joc.palo.http;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import com.proclos.joc.palo.http.PaloEmptyResponseException;
import com.proclos.joc.OlapException;
import com.proclos.joc.JocException;
import com.proclos.joc.IConsolidation;
import com.proclos.joc.ICube;
import com.proclos.joc.ICube.SplashMode;
import com.proclos.joc.IDatabase;
import com.proclos.joc.IDimension;
import com.proclos.joc.IElement;
import com.proclos.joc.IElement.ElementType;
import com.proclos.joc.core.CellLoadContext;
import com.proclos.joc.palo.Dimension;
import com.proclos.joc.core.DimensionInfo;

/**
 * handler used by {@link Dimension} to make request on olap server
 * 
 * @author khaddadin
 *
 */
public final class DimensionHandler {

	public class ElementDescription {
		private Long id;
		private String name;
		private Integer position;
		private ElementType elementType;

		public ElementDescription(Long id, String name, ElementType elementType, Integer position) {
			this.setId(id);
			this.setName(name);
			this.setPosition(position);
			this.setElementType(elementType);
		}

		public Long getId() {
			return id;
		}

		public void setId(Long id) {
			this.id = id;
		}

		public String getName() {
			return name;
		}

		public void setName(String name) {
			this.name = name;
		}

		public Integer getPosition() {
			return position;
		}

		public void setPosition(Integer position) {
			this.position = position;
		}

		public ElementType getElementType() {
			return elementType;
		}

		public void setElementType(ElementType elementType) {
			this.elementType = elementType;
		}
	}

	private static String DIMENSION_INFO_REQUEST = "/dimension/info?";
	private static String DIMENSION_RENAME_REQUEST = "/dimension/rename?";
	private static String DIMENSION_ELEMENTS_REQUEST = "/dimension/elements?";
	private static String DIMENSION_ELEMENT_REPLACE_BULK_REQUEST = "/element/replace_bulk?";
	// private static String DIMENSION_ELEMENT_CREATE_BULK_REQUEST = "/element/create_bulk?";
	// private static String DIMENSION_ELEMENT_CREATE_REQUEST = "/element/create?";
	private static String DIMENSION_ELEMENT_REPLACE_REQUEST = "/element/replace?";
	private static String DIMENSION_ELEMENT_DESTROY_BULK_REQUEST = "/element/destroy_bulk?";
	private static String DIMENSION_ELEMENT_MOVE_BULK_REQUEST = "/element/move_bulk?";
	private final HttpHandler handler;
	private final CubeHandler cubehandler;
	protected boolean withPermission = false;

	public DimensionHandler(HttpHandler handler) throws OlapException, JocException {
		this.handler = handler;
		cubehandler = new CubeHandler(handler);
	}

	public CubeHandler getCubeHandler() {
		return cubehandler;
	}

	public HttpHandler getHttpHandler() {
		return handler;
	}

	public DimensionInfo getInfo(int databaseId, int dimensionId) throws OlapException, JocException {

		StringBuilder DIMENSION_INFO_REQUEST_BUFFER = new StringBuilder(DIMENSION_INFO_REQUEST);
		StringBuilder currentRequest = DIMENSION_INFO_REQUEST_BUFFER.append("database=").append(databaseId).append("&dimension=").append(dimensionId);
		String[][] response = handler.send(currentRequest, true, false);
		return new DimensionInfo(response[0][7], response[0][8], response[0][3], response[0][4], response[0][5], response[0][10], response[0][2]);
	}

	public void removeConsolidations(int databaseId, int dimensionId, IElement[] elements) throws OlapException, JocException {
		StringBuilder DIMENSION_ELEMENT_REPLACE_BULK_REQUEST_NUMERIC_BUFFER = new StringBuilder(DIMENSION_ELEMENT_REPLACE_BULK_REQUEST);
		StringBuilder DIMENSION_ELEMENT_REPLACE_BULK_REQUEST_STRING_BUFFER = new StringBuilder(DIMENSION_ELEMENT_REPLACE_BULK_REQUEST);
		StringBuilder stringElementsId = new StringBuilder();
		StringBuilder numericElementsId = new StringBuilder();
		for (IElement ie : elements) {
			if (ie.getType().equals(ElementType.ELEMENT_NUMERIC) || ie.getType().equals(ElementType.ELEMENT_CONSOLIDATED))
				numericElementsId = numericElementsId.append(ie.getId()).append(",");
			else
				stringElementsId = stringElementsId.append(ie.getId()).append(",");
		}

		if (numericElementsId.length() != 0) {
			numericElementsId.deleteCharAt(numericElementsId.length() - 1);
			StringBuilder currentRequest = DIMENSION_ELEMENT_REPLACE_BULK_REQUEST_NUMERIC_BUFFER.append("database=").append(databaseId).append("&dimension=")
					.append(dimensionId).append("&elements=").append(numericElementsId.toString()).append("&type=1");
			handler.send(currentRequest, true, false);
		}

		if (stringElementsId.length() != 0) {
			stringElementsId.deleteCharAt(stringElementsId.length() - 1);
			StringBuilder currentRequest = DIMENSION_ELEMENT_REPLACE_BULK_REQUEST_STRING_BUFFER.append("database=").append(databaseId).append("&dimension=")
					.append(dimensionId).append("&elements=").append(stringElementsId.toString()).append("&type=2");
			handler.send(currentRequest, true, false);
		}

	}

	public void removeAttributes(int databaseId, int attributeDimensionId, int[] ids) throws OlapException, JocException {

		StringBuilder DIMENSION_ELEMENT_DESTROY_BULK_REQUEST_BUFFER = new StringBuilder(DIMENSION_ELEMENT_DESTROY_BULK_REQUEST);

		StringBuilder elementsId = new StringBuilder();
		for (int id : ids)
			elementsId = elementsId.append(id).append(",");

		if (elementsId.length() != 0) {
			elementsId.deleteCharAt(elementsId.length() - 1);
			StringBuilder currentRequest = DIMENSION_ELEMENT_DESTROY_BULK_REQUEST_BUFFER.append("database=").append(databaseId).append("&dimension=")
					.append(attributeDimensionId).append("&elements=").append(elementsId.toString());
			handler.send(currentRequest, true, false);
		}

	}

	public void removeElements(int databaseId, int dimensionId, int[] ids) throws OlapException, JocException {

		StringBuilder DIMENSION_ELEMENT_DESTROY_BULK_REQUEST_BUFFER = new StringBuilder(DIMENSION_ELEMENT_DESTROY_BULK_REQUEST);

		StringBuilder elementsId = new StringBuilder();
		for (int id : ids)
			elementsId = elementsId.append(id).append(",");

		if (elementsId.length() != 0) {
			elementsId.deleteCharAt(elementsId.length() - 1);
			StringBuilder currentRequest = DIMENSION_ELEMENT_DESTROY_BULK_REQUEST_BUFFER.append("database=").append(databaseId).append("&dimension=")
					.append(dimensionId).append("&elements=").append(elementsId.toString());
			handler.send(currentRequest, true, false);
		}

	}

	public String[][] getElementsRaw(int id, IDatabase database) throws OlapException, JocException {

		StringBuilder DIMENSION_ELEMENTS_REQUEST_BUFFER = new StringBuilder(DIMENSION_ELEMENTS_REQUEST);
		boolean withMode = true;
		StringBuilder currentRequest = DIMENSION_ELEMENTS_REQUEST_BUFFER.append("database=").append(database.getId()).append("&dimension=").append(id)
				.append((withPermission ? "&show_permission=1" : "")).append((withMode ? "&mode=1" : ""));
		try {
			String[][] response = handler.send(currentRequest, true, false);
			return response;
		} catch (PaloEmptyResponseException e) {
			return new String[0][];
		}

	}

	public ElementType parseType(int typeInt) {
		ElementType type = ElementType.ELEMENT_NUMERIC;
		switch (typeInt) {
			case 2:
				type = ElementType.ELEMENT_STRING;
				break;
			case 4:
				type = ElementType.ELEMENT_CONSOLIDATED;
				break;
		}

		return type;
	}

	public void updateConsolidations(int databaseId, int id, IConsolidation[] consolidations) throws OlapException, JocException {
		StringBuilder DIMENSION_ELEMENT_REPLACE_BULK_REQUEST_BUFFER = new StringBuilder(DIMENSION_ELEMENT_REPLACE_BULK_REQUEST);
		StringBuilder elementsId = new StringBuilder();
		StringBuilder childrenId = new StringBuilder();
		StringBuilder weightsLists = new StringBuilder();

		HashMap<IElement, List<IElement>> childMap = new HashMap<IElement, List<IElement>>();
		HashMap<IElement, List<Double>> weightMap = new HashMap<IElement, List<Double>>();
		for (IConsolidation c : consolidations) {
			if (!childMap.containsKey(c.getParent())) {
				childMap.put(c.getParent(), new ArrayList<>());
				weightMap.put(c.getParent(), new ArrayList<Double>());
			}
			if (c.getChild() != null) {
				childMap.get(c.getParent()).add(c.getChild());
				weightMap.get(c.getParent()).add(c.getWeight());
			}
		}

		ArrayList<IElement> elementsWithNoChildren = new ArrayList<>();

		for (IElement element : childMap.keySet()) {

			List<IElement> childrenList = childMap.get(element);
			if (childrenList.size() != 0) {
				elementsId.append(element.getId()).append(",");
				List<Double> weightList = weightMap.get(element);
				for (int j = 0; j < childrenList.size() - 1; j++) {
					childrenId.append(childrenList.get(j).getId()).append(",");
					weightsLists.append(weightList.get(j)).append(",");
				}
				childrenId.append(childrenList.get(childrenList.size() - 1).getId()).append(":");
				weightsLists.append(weightList.get(childrenList.size() - 1)).append(":");

			} else {
				elementsWithNoChildren.add(element);
			}
		}

		childMap.clear();
		weightMap.clear();

		if (elementsId.length() > 0)
			elementsId.deleteCharAt(elementsId.length() - 1);

		if (childrenId.length() > 0) {
			childrenId.deleteCharAt(childrenId.length() - 1);
			weightsLists.deleteCharAt(weightsLists.length() - 1);
		}

		StringBuilder currentRequest = DIMENSION_ELEMENT_REPLACE_BULK_REQUEST_BUFFER.append("database=").append(databaseId).append("&dimension=").append(id)
				.append("&elements=").append(elementsId).append("&children=").append(childrenId).append("&weights=").append(weightsLists).append("&type=4");
		handler.send(currentRequest, true, false);

		if (elementsWithNoChildren.size() != 0) {
			removeConsolidations(databaseId, id, elementsWithNoChildren.toArray(new IElement[0]));
		}

	}

	public void moveElements(int databaseId, int id, IElement[] elements, Integer[] positions) {

		if (positions.length != elements.length)
			throw new JocException("Positions and elements arrays should have the same length");

		if (positions.length < 1)
			throw new JocException("Positions array length should be at least one.");

		StringBuilder DIMENSION_ELEMENT_MOVE_BULK_REQUEST_BUILDER = new StringBuilder(DIMENSION_ELEMENT_MOVE_BULK_REQUEST);
		StringBuffer elementsBuffer = new StringBuffer();
		StringBuffer positionsBuffer = new StringBuffer();
		for (int i = 0; i < elements.length; i++) {
			elementsBuffer.append(elements[i].getId()).append(",");
			positionsBuffer.append(positions[i]).append(",");
		}

		if (elementsBuffer.length() > 0) {
			elementsBuffer.deleteCharAt(elementsBuffer.length() - 1);
			positionsBuffer.deleteCharAt(positionsBuffer.length() - 1);
			StringBuilder currentRequest = DIMENSION_ELEMENT_MOVE_BULK_REQUEST_BUILDER.append("database=").append(databaseId).append("&dimension=").append(id)
					.append("&elements=").append(elementsBuffer.toString()).append("&positions=").append(positionsBuffer.toString());
			handler.send(currentRequest, true, false);
		}
	}

	public void addElements(int databaseId, int id, String[] names, ElementType[] types) throws OlapException, JocException {
		StringBuilder DIMENSION_ELEMENT_REPLACE_BULK_REQUEST_BUFFER = new StringBuilder(DIMENSION_ELEMENT_REPLACE_BULK_REQUEST);

		StringBuilder elementsBuffer = new StringBuilder();
		StringBuilder typesBuffer = new StringBuilder();
		for (int i = 0; i < names.length; i++) {
			String name = Helpers.urlEncode(Helpers.addDoubleQuotes(names[i]));
			elementsBuffer.append(name).append(",");
			if (types[i].equals(ElementType.ELEMENT_NUMERIC) || types[i].equals(ElementType.ELEMENT_CONSOLIDATED))
				typesBuffer.append("1").append(",");
			else
				typesBuffer.append("2").append(",");

		}

		if (elementsBuffer.length() > 0) {
			elementsBuffer.deleteCharAt(elementsBuffer.length() - 1);
			typesBuffer.deleteCharAt(typesBuffer.length() - 1);
			StringBuilder currentRequest = DIMENSION_ELEMENT_REPLACE_BULK_REQUEST_BUFFER.append("database=").append(databaseId).append("&dimension=").append(id)
					.append("&name_elements=").append(elementsBuffer.toString()).append("&types=").append(typesBuffer.toString());
			handler.send(currentRequest, true, false);
		}
	}

	public void addElements(int databaseId, int id, IElement[] elements) throws OlapException, JocException {
		String[] names = new String[elements.length];
		ElementType[] types = new ElementType[elements.length];
		for (int i = 0; i < elements.length; i++) {
			names[i] = elements[i].getName();
			types[i] = elements[i].getType();
		}
		addElements(databaseId, id, names, types);
	}

	public ElementDescription addBaseElement(IDatabase database, int id, String name, ElementType elementType) throws JocException, OlapException {

		StringBuilder DIMENSION_ELEMENT_REPLACE_REQUEST_BUFFER = new StringBuilder(DIMENSION_ELEMENT_REPLACE_REQUEST);
		name = Helpers.urlEncode(name);
		if (!elementType.equals(ElementType.ELEMENT_NUMERIC) && !elementType.equals(ElementType.ELEMENT_STRING))
			throw new JocException("only numeric and string type are allowed in this method.");

		StringBuilder currentRequest = DIMENSION_ELEMENT_REPLACE_REQUEST_BUFFER.append("database=").append(database.getId()).append("&dimension=").append(id)
				.append("&name_element=").append(name).append("&type=" + (elementType.equals(ElementType.ELEMENT_NUMERIC) ? 1 : 2));
		String[][] response = handler.send(currentRequest, true, false);

		Long elementId = Long.parseLong(response[0][0]);
		String elementname = response[0][1];
		int position = Integer.parseInt(response[0][2]);
		return new ElementDescription(elementId, elementname, elementType, position);
	}

	public void addAttributeValues(IDatabase database, int attributeCubeId, int attributeDimId, int id, IElement[] elements, Object[] values)
			throws OlapException, JocException {

		ICube attributeCube = database.getCubeById(attributeCubeId);
		IDimension dim = attributeCube.getDimensionById(attributeDimId);
		IElement attribute = dim.getElementById(id);
		IElement[][] paths = new IElement[elements.length][2];
		for (int i = 0; i < elements.length; i++) {
			paths[i] = new IElement[] { attribute, elements[i] };
		}
		attributeCube.loadCells(paths, values, new CellLoadContext(SplashMode.SPLASH_DEFAULT, Integer.MAX_VALUE, false, true), null);

	}

	public void removeAttributeValues(IDatabase database, int attributeCubeId, int attributeDimId, int id, IElement[] elements)
			throws OlapException, JocException {

		ICube attributeCube = database.getCubeById(attributeCubeId);
		IDimension dim = attributeCube.getDimensionById(attributeDimId);
		IElement attribute = dim.getElementById(id);
		IElement[][] area = new IElement[2][];
		area[0] = new IElement[] { attribute };
		area[1] = elements;
		attributeCube.clearCells(area);

	}

	public void rename(IDatabase database, int id, String name) throws OlapException, JocException {
		StringBuilder RENAME_DIMENSION_REQUEST_BUFFER = new StringBuilder(DIMENSION_RENAME_REQUEST);
		StringBuilder currentRequest = RENAME_DIMENSION_REQUEST_BUFFER.append("dimension=").append(id).append("&database=").append(database.getId())
				.append("&new_name=").append(name);
		handler.send(currentRequest, true, false);

	}

	public void setWithElementPermission(boolean withPermission) {
		this.withPermission = withPermission;

	}

	public boolean isWithPermission() {
		return withPermission;
	}

}
