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
package dev.roanh.gmark.eval;

import java.math.BigDecimal;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Stream;

import dev.roanh.gmark.lang.QueryLanguageSyntax;
import dev.roanh.gmark.lang.generic.GraphPattern;
import dev.roanh.gmark.lang.gql.GQL;
import dev.roanh.gmark.lang.gql.GQL.Projection;
import dev.roanh.gmark.lang.gql.MatchPlan;
import dev.roanh.gmark.lang.gql.MatchPlan.Condition;
import dev.roanh.gmark.lang.gql.MatchPlan.Fixed;
import dev.roanh.gmark.lang.gql.MatchPlan.Repeat;
import dev.roanh.gmark.lang.gql.MatchPlan.Value;
import dev.roanh.gmark.lang.pgq.PGQ;

/**
 * Evaluation entry points for SQL/PGQ and GQL.
 */
public final class PropertyGraphEvaluator{

	private PropertyGraphEvaluator(){
	}

	public static PropertyGraphQueryResult evaluate(PropertyGraph graph, PGQ query){
		query.requireLoadedGraph();
		return evaluate(graph, query.match());
	}

	public static PropertyGraphQueryResult evaluate(PropertyGraph graph, GQL query){
		return new Match(graph, query).evaluate();
	}

	public static PropertyGraphQueryResult evaluate(PropertyGraph graph, QueryLanguageSyntax query){
		return switch(query){
			case GQL gql -> evaluate(graph, gql);
			case PGQ pgq -> evaluate(graph, pgq);
			default -> throw new IllegalArgumentException("Expected a GQL or SQL/PGQ query.");
		};
	}

	private static final class Match{
		private final PropertyGraph graph;
		private final GQL query;
		private final Map<String, PropertyGraph.Element> bindings = new HashMap<>();
		private final Map<String, Integer> lengths = new HashMap<>();
		private final Map<Repeat, Map<Integer, Set<Integer>>> motifNeighbors = new HashMap<>();

		private Match(PropertyGraph graph, GQL query){
			this.graph = graph;
			this.query = query;
		}

		private PropertyGraphQueryResult evaluate(){
			Collection<List<Object>> rows = query.distinct() ? new LinkedHashSet<>() : new ArrayList<>();
			matchPlan(query.plan(), 0, ()->rows.add(query.projections().stream().map(this::project).toList()));
			List<String> columns = query.projections().stream().map(Projection::columnName).toList();
			List<List<Object>> result = List.copyOf(rows);
			return new PropertyGraphQueryResult(){
				@Override
				public List<String> getColumns(){
					return columns;
				}

				@Override
				public List<List<Object>> getRows(){
					return result;
				}
			};
		}

		private void matchPlan(MatchPlan plan, int index, Runnable match){
			if(!filtersPass(plan)){
				return;
			}
			if(index == plan.terms().size()){
				match.run();
				return;
			}

			Runnable next = ()->matchPlan(plan, index + 1, match);
			switch(plan.terms().get(index)){
				case Fixed fixed -> {
					var pattern = fixed.pattern();
					matchStarts(pattern.start(), node->matchSteps(pattern, node.id(), 0, next));
				}
				case Repeat repeat -> matchStarts(repeat.start(), node->{
					if(filtersPass(plan)){
						matchRepeat(repeat, node.id(), next);
					}
				});
			}
		}

		private void matchStarts(GraphPattern.Node pattern, Consumer<PropertyGraph.Node> match){
			var bound = pattern.variable().map(bindings::get).orElse(null);
			if(bound != null){
				if(bound instanceof PropertyGraph.Node node && hasLabel(pattern.label(), node)){
					match.accept(node);
				}
				return;
			}
			try(var nodes = graph.nodes()){
				nodes.sequential().filter(node->hasLabel(pattern.label(), node)).forEach(node->
					withBinding(pattern.variable(), node, ()->match.accept(node)));
			}
		}

		private void matchSteps(GraphPattern pattern, int current, int index, Runnable match){
			if(index == pattern.steps().size()){
				match.run();
				return;
			}

			var step = pattern.steps().get(index);
			try(var edges = edges(step.edge(), current)){
				edges.sequential().forEach(edge->{
					var next = graph.node(otherEndpoint(edge, current));
					if(hasLabel(step.next().label(), next)){
						withBinding(step.edge().variable(), edge, ()->
							withBinding(step.next().variable(), next, ()->matchSteps(pattern, next.id(), index + 1, match)));
					}
				});
			}
		}

		private void matchRepeat(Repeat repeat, int source, Runnable match){
			var queue = new ArrayDeque<State>();
			var visited = new HashSet<State>();
			var endpoints = new LinkedHashMap<Integer, Integer>();
			var initial = new State(source, 0);
			queue.add(initial);
			visited.add(initial);

			while(!queue.isEmpty()){
				var state = queue.remove();
				if(state.depth() >= repeat.min()){
					endpoints.putIfAbsent(state.node(), state.depth());
				}
				if(repeat.max() != null && state.depth() >= repeat.max()){
					continue;
				}

				int depth = state.depth() + 1;
				// For unbounded walks, revisiting a vertex after the lower bound adds no new endpoints.
				int depthKey = repeat.max() == null ? Math.min(depth, repeat.min()) : depth;
				for(int neighbor : neighbors(repeat, state.node())){
					if(visited.add(new State(neighbor, depthKey))){
						queue.add(new State(neighbor, depth));
					}
				}
			}

			// Path length counts edges. Every repetition follows the same number of edges, so the
			// fewest repetitions also give the shortest path. Joined constraints are not on the path.
			int stepLength = repeat.body().steps().size();
			endpoints.forEach((id, depth)->{
				var node = graph.node(id);
				if(hasLabel(repeat.end().label(), node)){
					withBinding(repeat.end().variable(), node, ()->{
						repeat.shortestPath().ifPresent(name->lengths.put(name, depth * stepLength));
						try{
							match.run();
						}finally{
							repeat.shortestPath().ifPresent(lengths::remove);
						}
					});
				}
			});
		}

		private Set<Integer> neighbors(Repeat repeat, int node){
			if(repeat.motif() == null){
				try(var edges = edges(repeat.edge().steps().getFirst().edge(), node)){
					var neighbors = new HashSet<Integer>();
					edges.forEach(edge->neighbors.add(otherEndpoint(edge, node)));
					return neighbors;
				}
			}
			return motifNeighbors.computeIfAbsent(repeat, key->new HashMap<>())
				.computeIfAbsent(node, key->matchMotif(repeat, key));
		}

		private Set<Integer> matchMotif(Repeat repeat, int source){
			var nested = new Match(graph, query);
			var body = repeat.body();
			String start = body.start().variable().orElseThrow();
			var last = body.steps().isEmpty() ? body.start() : body.steps().getLast().next();
			String end = last.variable().orElseThrow();
			var neighbors = new HashSet<Integer>();
			nested.withBinding(Optional.of(start), graph.node(source), ()->nested.matchPlan(repeat.motif(), 0, ()->
				neighbors.add(((PropertyGraph.Node)nested.bindings.get(end)).id())));
			return neighbors;
		}

		private Stream<PropertyGraph.Edge> edges(GraphPattern.Edge pattern, int current){
			return (switch(pattern.direction()){
				case OUTGOING -> graph.outgoing(current);
				case INCOMING -> graph.incoming(current);
				case UNDIRECTED -> Stream.concat(graph.outgoing(current), graph.incoming(current)).distinct();
			}).filter(edge->hasLabel(pattern.label(), edge));
		}

		private static int otherEndpoint(PropertyGraph.Edge edge, int node){
			return edge.source() == node ? edge.target() : edge.source();
		}

		private static boolean hasLabel(Optional<String> label, PropertyGraph.Element element){
			return label.map(element.labels()::contains).orElse(true);
		}

		private boolean filtersPass(MatchPlan plan){
			return plan.filters().stream().allMatch(filter->
				!available(filter.left()) || !available(filter.right()) || test(filter));
		}

		private boolean available(Value value){
			return value == null || value.variable() == null || bindings.containsKey(value.variable());
		}

		private Object value(Value value){
			return value.variable() == null ? value.literal() : bindings.get(value.variable()).properties().get(value.property());
		}

		private boolean test(Condition condition){
			Object left = value(condition.left());
			if(condition.operator().equals("IS NULL")){
				return left == null;
			}
			if(condition.operator().equals("IS NOT NULL")){
				return left != null;
			}
			Object right = value(condition.right());
			if(left == null || right == null){
				return false;
			}

			int comparison;
			if(left instanceof Number a && right instanceof Number b){
				comparison = new BigDecimal(a.toString()).compareTo(new BigDecimal(b.toString()));
			}else if(left instanceof String a && right instanceof String b){
				comparison = a.compareTo(b);
			}else if(left instanceof Boolean a && right instanceof Boolean b){
				comparison = a.compareTo(b);
			}else{
				return false;
			}

			return switch(condition.operator()){
				case "=" -> comparison == 0;
				case "<>", "!=" -> comparison != 0;
				case "<" -> comparison < 0;
				case "<=" -> comparison <= 0;
				case ">" -> comparison > 0;
				case ">=" -> comparison >= 0;
				default -> throw new IllegalArgumentException("Unknown comparison " + condition.operator());
			};
		}

		private record State(int node, int depth){
		}

		private Object project(Projection projection){
			if(projection.constant()){
				return Boolean.TRUE;
			}
			if(projection.length()){
				return lengths.get(projection.variable());
			}
			PropertyGraph.Element element = bindings.get(projection.variable());
			if(element == null){
				throw new IllegalArgumentException("Unknown RETURN variable: " + projection.variable());
			}
			if(projection.property().isEmpty()){
				return element;
			}
			return element.properties().get(projection.property().orElseThrow());
		}

		private void withBinding(Optional<String> variable, PropertyGraph.Element element, Runnable match){
			if(variable.isEmpty()){
				match.run();
				return;
			}
			String name = variable.orElseThrow();
			PropertyGraph.Element previous = bindings.putIfAbsent(name, element);
			if(previous == null){
				try{
					match.run();
				}finally{
					bindings.remove(name);
				}
			}else if(sameElement(previous, element)){
				match.run();
			}
		}

		private boolean sameElement(PropertyGraph.Element first, PropertyGraph.Element second){
			return switch(first){
				case PropertyGraph.Node node -> second instanceof PropertyGraph.Node other && node.id() == other.id();
				case PropertyGraph.Edge edge -> second instanceof PropertyGraph.Edge other && edge.id().equals(other.id());
			};
		}
	}
}
