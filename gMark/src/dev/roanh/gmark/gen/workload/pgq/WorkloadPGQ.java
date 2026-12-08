/*
 * gMark: A domain- and query language-independent query workload generator and query language utility library.
 * Copyright (C) 2026 Paul Rodenburg.
 * GitHub Repository: https://github.com/paul-rodenburg/gMark-extended
 *
 * gMark is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * gMark is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program. If not, see <http://www.gnu.org/licenses/>.
 */
package dev.roanh.gmark.gen.workload.pgq;

import org.w3c.dom.Element;

import dev.roanh.gmark.gen.workload.ConfigParser;
import dev.roanh.gmark.gen.workload.ConjunctGenerator;
import dev.roanh.gmark.gen.workload.Workload;
import dev.roanh.gmark.gen.workload.WorkloadType;
import dev.roanh.gmark.type.schema.Schema;

/**
 * Configuration for generating SQL/PGQ workloads from a graph schema.
 * @author Paul
 */
public class WorkloadPGQ extends Workload{
	private final int maxDiameter;
	private final int maxRecursion;

	public WorkloadPGQ(Element elem, Schema schema){
		super(elem, schema);
		Element size = ConfigParser.getElement(elem, "size");
		maxDiameter = readBound(size, "diameter", 4);
		maxRecursion = readBound(size, "recursion", 2);
	}

	private static int readBound(Element size, String name, int defaultValue){
		Element bound = ConfigParser.getElement(size, name);
		if(bound == null){
			return defaultValue;
		}
		try{
			return Integer.parseInt(bound.getAttribute("max"));
		}catch(NumberFormatException e){
			throw new IllegalArgumentException("SQL/PGQ " + name + " requires an integer max.", e);
		}
	}

	public int getMaxRecursion(){
		return maxRecursion;
	}

	@Override
	public WorkloadType getType(){
		return WorkloadType.PGQ;
	}

	@Override
	public void validate(){
		super.validate();
		if(maxDiameter < 1){
			throw new IllegalStateException("Maximum diameter cannot be less than 1.");
		}else if(maxRecursion < 0){
			throw new IllegalStateException("Maximum recursion cannot be negative.");
		}
	}

	@Override
	public int getMaxSelectivityGraphLength(){
		return maxDiameter;
	}

	@Override
	public ConjunctGenerator getConjunctGenerator(){
		return new ConjunctGeneratorPGQ(this);
	}

}
