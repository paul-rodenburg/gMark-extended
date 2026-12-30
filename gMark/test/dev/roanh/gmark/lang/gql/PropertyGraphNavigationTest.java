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
package dev.roanh.gmark.lang.gql;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.roanh.gmark.eval.PropertyGraph;
import dev.roanh.gmark.eval.PropertyGraphEvaluator;
import dev.roanh.gmark.eval.PropertyGraphFiles;
import dev.roanh.gmark.gen.shape.QueryShape;
import dev.roanh.gmark.gen.workload.cpq.ConjunctCPQ;
import dev.roanh.gmark.lang.cpq.CPQ;
import dev.roanh.gmark.lang.pgq.ParserPGQ;
import dev.roanh.gmark.output.ConcreteSyntax;
import dev.roanh.gmark.query.Query;
import dev.roanh.gmark.query.Variable;
import dev.roanh.gmark.type.Selectivity;
import dev.roanh.gmark.type.schema.Predicate;
import dev.roanh.gmark.util.graph.generic.IntGraph;

class PropertyGraphNavigationTest{

	@Test
	void boundsAllowZeroAndPositiveCycles(){
		var graph = graph();
		assertEquals(Set.of(List.of(0), List.of(1), List.of(2), List.of(3)), rows(graph,
			"MATCH (a)-[:L0]->*(b) WHERE a.id = 0 RETURN DISTINCT b.id"));
		assertEquals(Set.of(List.of(0), List.of(2)), rows(graph,
			"MATCH (a)-[:L0]->{2}(b) WHERE a.id = 0 RETURN DISTINCT b.id"));
		assertEquals(Set.of(List.of(0)), rows(graph,
			"MATCH (a)-[:L0]->+(a) WHERE a.id = 0 RETURN DISTINCT a.id"));
		assertEquals(Set.of(), rows(graph,
			"MATCH (a)-[:L0]->+(a) WHERE a.id = 4 RETURN DISTINCT a.id"));
	}

	@Test
	void shortestPathUsesHopCountAndLowerBound(){
		var graph = graph();
		var query = ParserGQL.parse("""
			MATCH p = ANY SHORTEST (a)-[:L0]->{2,4}(b), (b)-[:L1]->(c)
			WHERE a.id = 0 AND c.id = 2 RETURN b.id, PATH_LENGTH(p) AS distance
			""");
		assertEquals(query, ParserGQL.parse(query.toFormalSyntax()));
		var result = PropertyGraphEvaluator.evaluate(graph, query);
		assertEquals(List.of("b.id", "distance"), result.getColumns());
		assertEquals(List.of(List.of(3, 3)), result.getRows());
		assertEquals(List.of(List.of(1)), PropertyGraphEvaluator.evaluate(graph, ParserPGQ.parse("""
			SELECT * FROM GRAPH_TABLE (gmark MATCH p = ANY SHORTEST (a)-[:L0]->+(b)
			WHERE a.id = 0 AND b.id = 3 COLUMNS (PATH_LENGTH(p) AS distance))
			""")).getRows());
	}

	@Test
	void shortestPathLengthCountsEdgesOfMultiEdgeSteps(){
		var input = new IntGraph(5, 2);
		for(int i = 0; i < 4; i++){
			input.addEdge(i, i + 1, 0);
			input.addEdge(i, i + 1, 1);
		}
		var graph = PropertyGraph.fromIntGraph(input);
		assertEquals(Set.of(List.of(0, 0), List.of(2, 2), List.of(4, 4)), rows(graph,
			"MATCH p = ANY SHORTEST (a) ((x)-[:L0]->(m)-[:L0]->(y)){0,2} (b) WHERE a.id = 0 RETURN b.id, PATH_LENGTH(p)"));
		// The joined edge constrains each step but is not part of the path.
		assertEquals(Set.of(List.of(1, 1), List.of(2, 2)), rows(graph,
			"MATCH p = ANY SHORTEST (a) ((x)-[:L0]->(y), (x)-[:L1]->(y)){1,2} (b) WHERE a.id = 0 RETURN b.id, PATH_LENGTH(p)"));
	}

	@Test
	void csvPreservesPropertiesAndFiltersEveryMotifStep(@TempDir Path directory) throws IOException{
		Path input = directory.resolve("nodes.csv");
		Files.writeString(input, """
			id,kind,name,active
			a,Account,"COLUMNS (, Inc.",true
			b,Account,B,true
			c,Account,C,false
			d,Account,D,true
			x,Device,X,
			y,Device,Y,
			""");
		Files.writeString(directory.resolve("edges.csv"), """
			id,src,dst,kind,cents
			t1,a,b,transfer,200
			t2,a,b,transfer,201
			t3,b,c,transfer,300
			t4,c,d,transfer,90
			u1,a,x,uses,
			u2,b,x,uses,
			u3,b,y,uses,
			u4,c,y,uses,
			u5,d,y,uses,
			""");
		var graph = PropertyGraphFiles.read(input);
		assertEquals(6, graph.nodeCount());
		assertEquals(9, graph.edgeCount());
		assertEquals(List.of(List.of("t1"), List.of("t2")), PropertyGraphEvaluator.evaluate(graph, ParserPGQ.parse("""
			SELECT * FROM GRAPH_TABLE (gmark MATCH (a:Account)-[e:transfer]->(b:Account)
			WHERE a.name = 'COLUMNS (, Inc.' AND e.cents >= 200 AND b.active = TRUE COLUMNS (e.id))
			""")).getRows());
		assertEquals(Set.of(List.of("b"), List.of("c")), rows(graph, """
			MATCH (a:Account) ((x)-[e:transfer WHERE e.cents >= 100]->(y),
			(x)-[:uses]->(m:Device)<-[:uses]-(y)) {1,4} (b:Account)
			WHERE a.id = 'a' AND b.unknown IS NULL RETURN DISTINCT b.id
			"""));
		Files.writeString(directory.resolve("edges.csv"), "id,src,dst\nbad,a,missing\n");
		assertThrows(IOException.class, ()->PropertyGraphFiles.read(directory));
	}

	@Test
	void exportsSharedBindingsInverseLabelsAndRecursiveCpq(){
		var a = new Variable(0);
		var b = new Variable(1);
		var c = new Variable(2);
		var d = new Variable(3);
		var l0 = new Predicate(0, "zero");
		var l1 = new Predicate(1, "one");
		var motif = CPQ.intersect(CPQ.label(l0), CPQ.labels(l0, l1.getInverse()));
		var query = new Query(List.of(new ConjunctCPQ(motif, a, b, true),
			new ConjunctCPQ(CPQ.label(l0), b, c, false), new ConjunctCPQ(CPQ.id(), c, d, false)),
			List.of(a, b, d), Selectivity.LINEAR, QueryShape.CHAIN);
		var graph = graph();
		var expected = Set.of(List.of(0, 0, 1), List.of(0, 0, 3), List.of(1, 1, 0),
			List.of(1, 1, 2), List.of(3, 3, 2), List.of(0, 3, 2));
		assertEquals(expected, rows(graph, ConcreteSyntax.GQL.convert(query)));
		assertEquals(expected, new HashSet<>(PropertyGraphEvaluator.evaluate(graph,
			ParserPGQ.parse(ConcreteSyntax.PGQ.convert(query))).getRows()));
	}

	private static Set<List<Object>> rows(PropertyGraph graph, String query){
		return new HashSet<>(PropertyGraphEvaluator.evaluate(graph, ParserGQL.parse(query)).getRows());
	}

	private static PropertyGraph graph(){
		var graph = new IntGraph(5, 2);
		graph.addEdge(0, 1, 0);
		graph.addEdge(0, 3, 0);
		graph.addEdge(1, 0, 0);
		graph.addEdge(1, 2, 0);
		graph.addEdge(3, 2, 0);
		graph.addEdge(3, 1, 1);
		graph.addEdge(3, 2, 1);
		return PropertyGraph.fromIntGraph(graph);
	}
}
