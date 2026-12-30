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
package dev.roanh.gmark.workload;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.roanh.gmark.eval.PropertyGraph;
import dev.roanh.gmark.eval.PropertyGraphEvaluator;
import dev.roanh.gmark.gen.shape.QueryShape;
import dev.roanh.gmark.gen.workload.ConfigParser;
import dev.roanh.gmark.gen.workload.pgq.WorkloadPGQ;
import dev.roanh.gmark.lang.pgq.PGQ;
import dev.roanh.gmark.output.ConcreteSyntax;
import dev.roanh.gmark.util.graph.generic.IntGraph;

class PGQWorkloadTest{

	@Test
	void generatesAndEvaluatesTheExampleWorkload() throws Exception{
		var config = ConfigParser.parse(Path.of("client/resources/example.xml"));
		var workload = assertInstanceOf(WorkloadPGQ.class, config.getWorkloadByID(3));
		assertTrue(workload.getType().supportsGeneration());

		var queries = workload.generateQueries();
		assertEquals(workload.getSize(), queries.size());
		var input = new IntGraph(1, 4);
		for(int label = 0; label < 4; label++){
			input.addEdge(0, 0, label);
		}
		var graph = PropertyGraph.fromIntGraph(input);
		for(var query : queries.getQueries()){
			assertTrue(query.getConjunctCount() >= 1 && query.getConjunctCount() <= 3);
			assertTrue(query.getArity() >= 1 && query.getArity() <= 2);
			String statement = ConcreteSyntax.PGQ.convert(query);
			var result = PropertyGraphEvaluator.evaluate(graph, PGQ.parse(statement));
			assertEquals(List.of(query.getVariables().stream().map(variable->0).toList()), result.getRows());
			assertEquals(query.getArity(), result.getColumns().stream().distinct().count());
		}
	}

	@Test
	void defaultsToTheSharedPatternBoundsAndProjectsBothChainEndpoints() throws Exception{
		String xml = Files.readString(Path.of("client/resources/example.xml"));
		int start = xml.indexOf("<workload id=\"3\"");
		int end = xml.indexOf("</workload>", start);
		String definition = xml.substring(start, end).replaceAll("<(diameter|recursion) [^>]*>", "");
		assertFalse(definition.contains("<diameter") || definition.contains("<recursion"));
		xml = xml.substring(0, start) + definition + xml.substring(end);
		var config = ConfigParser.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
		var workload = assertInstanceOf(WorkloadPGQ.class, config.getWorkloadByID(3));
		assertEquals(4, workload.getMaxSelectivityGraphLength());
		assertEquals(2, workload.getMaxRecursion());
		workload.setMinArity(2);
		workload.setMaxArity(2);
		// Only chains are guaranteed to project the first and last variable.
		workload.removeShapes(QueryShape.STAR, QueryShape.STARCHAIN);
		var query = workload.generateSingleQuery();
		var conjuncts = query.getBody().getConjuncts();
		assertEquals(List.of(conjuncts.getFirst().getSource(), conjuncts.getLast().getTarget()), query.getVariables());
	}
}
