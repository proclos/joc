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

package com.proclos.joc.core;

import com.proclos.joc.ICube;
import com.proclos.joc.ICubeInfo;

import java.math.BigDecimal;
import java.math.BigInteger;


import com.proclos.joc.ICube.CubeType;


public class CubeInfo implements ICubeInfo {

	private final CubeType type;
	private final long CB_token;
	private long CC_token;
	private final BigInteger numberOfFilledCells;
	private final BigInteger numberOfCells;
	private int[] dimensionIds;

	private static final System.Logger log = System.getLogger(CubeInfo.class.getName());

	public CubeInfo(int[] dimensionIds, String numberOfCells, String numberOfFilledCells, String type, String cb_token, String cc_token) {

		this.dimensionIds = dimensionIds;
		this.numberOfCells = parseNumber(numberOfCells);
		this.numberOfFilledCells = parseNumber(numberOfFilledCells);

		if (type.equals("0"))
			this.type = CubeType.CUBE_NORMAL;
		else if (type.equals("1"))
			this.type = CubeType.CUBE_SYSTEM;
		else if (type.equals("2"))
			this.type = CubeType.CUBE_ATTRIBUTE;
		else if (type.equals("3"))
			this.type = CubeType.CUBE_USERINFO;
		else
			this.type = CubeType.CUBE_GPU;

		this.CB_token = parseLong(cb_token);
		this.CC_token = parseLong(cc_token);
	}

	// number can be in Exponential representation which cannot be directly converted into BigInteger
	private BigInteger parseNumber(String number) {
		try {
			Double d = Double.parseDouble(number);
			BigDecimal in = new BigDecimal(d);
			return in.toBigInteger();
		} catch (Exception e) {
			log.log(System.Logger.Level.WARNING, "jlib parsing error for BigDecimal: " + number);
			Double d = Double.parseDouble(number.replace(",", "."));
			BigDecimal in = new BigDecimal(d);
			return in.toBigInteger();
		}

	}

	private Long parseLong(String input) {
		try {
			return Double.valueOf(input).longValue();
		} catch (Exception e) {
			log.log(System.Logger.Level.WARNING, "jlib parsing error for Long: " + input);
			return Double.valueOf(input.replace(",", ".")).longValue();
		}
	}

	public CubeType getType() {
		return type;
	}

	public long getCB_Token() {
		return CB_token;
	}

	public long getCC_Token() {
		return CC_token;
	}

	public BigInteger getNumberOfFilledCells() {
		return numberOfFilledCells;
	}

	public BigInteger getNumberOfCells() {
		return numberOfCells;
	}

	public int[] getDimensionIds() {
		return dimensionIds;
	}

}
