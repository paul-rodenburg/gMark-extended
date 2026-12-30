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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

import dev.roanh.gmark.eval.PropertyGraph;
import dev.roanh.gmark.eval.PropertyGraphEvaluator;
import dev.roanh.gmark.exception.ConfigException;
import dev.roanh.gmark.gen.workload.ConfigParser;
import dev.roanh.gmark.gen.workload.Configuration;
import dev.roanh.gmark.gen.workload.QueryGenerator;
import dev.roanh.gmark.gen.workload.cpq.ConjunctCPQ;
import dev.roanh.gmark.lang.gql.MatchPlan.Repeat;
import dev.roanh.gmark.lang.gql.ParserGQL;
import dev.roanh.gmark.lang.pgq.PGQ;
import dev.roanh.gmark.output.ConcreteSyntax;
import dev.roanh.gmark.query.PathSelection;
import dev.roanh.gmark.util.graph.generic.IntGraph;

class NavigationWorkloadTest{
	private static final Path FILE = Path.of("client/resources/example.xml");

	private Configuration parse(String xml) throws ConfigException{
		return ConfigParser.parse(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
	}

	private PropertyGraph loops(){
		var input = new IntGraph(4, 4);
		for(int i = 0; i < 4; i++){
			for(int label = 0; label < 4; label++) input.addEdge(i, i, label);
		}
		return PropertyGraph.fromIntGraph(input);
	}

	/** Number of edges in the first pattern of the step in a generated shortest-path query. */
	private int pathEdges(String gql){
		String step = gql.substring(gql.indexOf("ANY SHORTEST"), gql.indexOf("{1,4}")).split(", | WHERE ")[0];
		return (int)Pattern.compile(":L\\d+").matcher(step).results().count();
	}

	@Test
	void matchesBothLanguagesAndChecksAnswers() throws Exception{
		var config = ConfigParser.parse(FILE);
		var gql = QueryGenerator.generateSeededQueries(config.getWorkloadByID(4), 42, null);
		var pgq = QueryGenerator.generateSeededQueries(config.getWorkloadByID(5), 42, null);
		assertFalse(ConcreteSyntax.SQL.supports(gql));
		assertThrows(UnsupportedOperationException.class, ()->ConcreteSyntax.SQL.convert(gql.get(0)));
		var graph = loops();
		int shortest = 0, filters = 0;
		for(int i = 0; i < gql.size(); i++){
			var query = gql.get(i);
			assertEquals(query.toFormalSyntax(), pgq.get(i).toFormalSyntax());
			var nav = query.getNavigation();
			boolean distance = nav.selection() == PathSelection.ANY_SHORTEST;
			boolean filtered = nav.filter().isPresent();
			if(distance) shortest++;
			if(filtered) filters++;
			String statement = ConcreteSyntax.GQL.convert(query);
			assertTrue(statement.contains("{1,4}"));
			var result = PropertyGraphEvaluator.evaluate(graph, ParserGQL.parse(statement));
			var alternate = PropertyGraphEvaluator.evaluate(graph, PGQ.parse(ConcreteSyntax.PGQ.convert(pgq.get(i))));
			assertEquals(result.getColumns(), alternate.getColumns());
			assertEquals(result.getRows(), alternate.getRows());
			assertEquals(filtered ? 1 : 4, result.getRows().size());
			assertTrue(result.getRows().contains(distance ? List.of(3, 3, pathEdges(statement)) : List.of(3, 3)));
		}
		assertTrue(shortest > 0 && shortest < gql.size());
		assertTrue(filters > 0 && filters < gql.size());
	}

	@Test
	void forcesMultiEdgeShortestWithEdgeFilter() throws Exception{
		String xml = Files.readString(FILE).replace("probability=\"0.5\"", "probability=\"1\"")
			.replace("probability=\"0.75\" target=\"target\" property=\"id\"", "probability=\"1\" target=\"edge\" property=\"source\"");
		for(int id : List.of(4, 5)){
			var query = parse(xml).getWorkloadByID(id).generateSingleQuery();
			var selected = (ConjunctCPQ)query.getBody()
				.getConjuncts().get(query.getNavigation().conjunct());
			assertTrue(selected.getCPQ().toQueryGraph().getEdges().size() > 1);
			String gql = ConcreteSyntax.GQL.convert(query);
			assertTrue(gql.contains("WHERE e.source >= 3"));
			assertEquals(List.of(List.of(3, 3, pathEdges(gql))), PropertyGraphEvaluator.evaluate(loops(), ParserGQL.parse(gql)).getRows());
			assertEquals(List.of(List.of(3, 3, pathEdges(gql))), PropertyGraphEvaluator.evaluate(loops(), PGQ.parse(ConcreteSyntax.PGQ.convert(query))).getRows());
		}
	}

	@Test
	void generatesJoinedStepsWithZeroLowerBound() throws Exception{
		var config = parse(Files.readString(FILE)
			.replace("repeatedPattern probability=\"0.5\"", "repeatedPattern kind=\"joined\" probability=\"1\"")
			.replace("repetition min=\"1\" max=\"4\"", "repetition min=\"0\" max=\"*\"")
			.replace("shortest probability=\"0.5\"", "shortest probability=\"1\""));
		var queries = QueryGenerator.generateSeededQueries(config.getWorkloadByID(4), 123, null);
		for(var q : queries.getQueries()){
			String statement = ConcreteSyntax.GQL.convert(q);
			var parsed = ParserGQL.parse(statement);
			assertTrue(parsed.plan().terms().stream().anyMatch(t->t instanceof Repeat step &&
				step.min() == 0 && step.max() == null && step.motif().terms().size() > 1), statement);
			assertEquals(4, PropertyGraphEvaluator.evaluate(loops(), parsed).getRows().size());
			assertTrue(PropertyGraphEvaluator.evaluate(loops(), PGQ.parse(ConcreteSyntax.PGQ.convert(q)))
				.getRows().contains(List.of(0, 0, 0)));
		}
	}

	@Test
	void selectsAPathForEveryUnboundedRepetition() throws Exception{
		var config = parse(Files.readString(FILE).replace("repetition min=\"1\" max=\"4\"", "repetition min=\"2\" max=\"*\"")
			.replace("shortest probability=\"0.5\"", "shortest probability=\"0\""));
		var random = new Random(7);
		var input = new IntGraph(8, 4);
		for(int i = 0; i < 40; i++) input.addEdge(random.nextInt(8), random.nextInt(8), random.nextInt(4));
		var graph = PropertyGraph.fromIntGraph(input);
		for(int id : List.of(2, 3, 4)){
			int repeated = 0;
			for(var query : QueryGenerator.generateSeededQueries(config.getWorkloadByID(id), 42, null).getQueries()){
				String gql = ConcreteSyntax.GQL.convert(query);
				long unbounded = Pattern.compile("\\*|\\{\\d+,\\}").matcher(gql).results().count();
				assertEquals(unbounded, Pattern.compile("p\\d+ = ANY SHORTEST ").matcher(gql).results().count(), gql);
				if(unbounded > 0) repeated++;
				// Plain reachability, as accepted by the local evaluator, gives the expected rows.
				var expected = Set.copyOf(PropertyGraphEvaluator.evaluate(graph,
					ParserGQL.parse(gql.replaceAll("p\\d+ = ANY SHORTEST ", ""))).getRows());
				assertEquals(expected, Set.copyOf(PropertyGraphEvaluator.evaluate(graph, ParserGQL.parse(gql)).getRows()), gql);
				assertEquals(expected, Set.copyOf(PropertyGraphEvaluator.evaluate(graph,
					PGQ.parse(ConcreteSyntax.PGQ.convert(query))).getRows()), gql);
			}
			assertTrue(repeated > 0);
		}
	}

	@Test
	void validatesOptionsAtLoadTime() throws Exception{
		String xml = Files.readString(FILE);
		for(String invalid : List.of("NaN", "-1", "1.1")){
			assertThrows(ConfigException.class, ()->parse(xml.replace("probability=\"0.75\"", "probability=\"" + invalid + "\"")));
		}
		assertThrows(ConfigException.class, ()->parse(xml.replace("property=\"id\"", "property=\"missing\"")));
		assertThrows(ConfigException.class, ()->parse(xml.replace("repetition min=\"1\"", "repetition min=\"5\"")));
		assertThrows(ConfigException.class, ()->parse(xml.replace("value=\"3\"", "value=\"x\"")));
	}
}
