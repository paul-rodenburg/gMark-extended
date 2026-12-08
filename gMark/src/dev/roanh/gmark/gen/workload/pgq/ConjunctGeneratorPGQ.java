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

import dev.roanh.gmark.data.SelectivityType;
import dev.roanh.gmark.exception.GenerationException;
import dev.roanh.gmark.gen.workload.ConjunctGenerator;
import dev.roanh.gmark.gen.workload.cpq.ConjunctGeneratorCPQ;
import dev.roanh.gmark.query.Conjunct;
import dev.roanh.gmark.query.Variable;
import dev.roanh.gmark.util.graph.specific.SchemaGraph;
import dev.roanh.gmark.util.graph.specific.SelectivityGraph;

/**
 * Generates graph-pattern conjuncts for a SQL/PGQ workload.
 * @author Paul
 */
public class ConjunctGeneratorPGQ implements ConjunctGenerator{
	private final SchemaGraph schema;
	private final WorkloadPGQ workload;

	public ConjunctGeneratorPGQ(WorkloadPGQ workload){
		this.workload = workload;
		schema = new SchemaGraph(workload.getGraphSchema());
	}

	@Override
	public Conjunct generateConjunct(SelectivityGraph graph, SelectivityType start, SelectivityType end, Variable source, Variable target, boolean star) throws GenerationException{
		return ConjunctGeneratorCPQ.generatePattern(schema, start, end, source, target, star,
			workload.getMaxSelectivityGraphLength(), workload.getMaxRecursion());
	}
}
