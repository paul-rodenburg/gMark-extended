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
package dev.roanh.gmark.lang.pgq;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;

import org.junit.jupiter.api.Test;

import dev.roanh.gmark.eval.PropertyGraph;
import dev.roanh.gmark.eval.PropertyGraphEvaluator;
import dev.roanh.gmark.util.graph.generic.IntGraph;

class PGQTest{

	@Test
	void projectsAliasesAndAppliesDistinctAfterMatching(){
		var input = new IntGraph(4, 2);
		input.addEdge(0, 1, 0);
		input.addEdge(0, 2, 0);
		input.addEdge(1, 3, 1);
		input.addEdge(2, 3, 1);
		var graph = PropertyGraph.fromIntGraph(input);
		String text = """
			select %s * from graph_table (
			    "gmark" MATCH ("COLUMNS (")-[:L0]->()-[:L1]->(b)
			    COLUMNS ("COLUMNS (".id AS "source)", b.id AS destination)
			);
			""";
		var query = ParserPGQ.parse(text.formatted("DISTINCT"));
		var result = PropertyGraphEvaluator.evaluate(graph, query);
		assertEquals(List.of("source)", "destination"), result.getColumns());
		assertEquals(List.of(List.of(0, 3)), result.getRows());
		assertEquals(query.toFormalSyntax(), query.toSQL());
		assertEquals(List.of(List.of(0, 3), List.of(0, 3)),
			PropertyGraphEvaluator.evaluate(graph, ParserPGQ.parse(text.formatted(""))).getRows());
	}

	@Test
	void rejectsMalformedQueriesAndUnknownGraphs(){
		assertThrows(IllegalArgumentException.class,
			()->ParserPGQ.parse("SELECT * FROM GRAPH_TABLE (gmark MATCH (a) COLUMNS (DISTINCT a.id))"));
		assertThrows(IllegalArgumentException.class,
			()->ParserPGQ.parse("SELECT * FROM GRAPH_TABLE (gmark MATCH (a) COLUMNS (a.id;))"));
		assertThrows(IllegalArgumentException.class,
			()->ParserPGQ.parse("SELECT * FROM GRAPH_TABLE (gmark MATCH (a) COLUMNS (a.id)); SELECT 1"));
		assertThrows(IllegalArgumentException.class,
			()->PropertyGraphEvaluator.evaluate(PropertyGraph.fromIntGraph(new IntGraph(1, 0)),
				ParserPGQ.parse("SELECT * FROM GRAPH_TABLE (other MATCH (a) COLUMNS (a.id))")));
	}
}
