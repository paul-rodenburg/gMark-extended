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
package dev.roanh.gmark.output;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import dev.roanh.gmark.gen.workload.cpq.ConjunctCPQ;
import dev.roanh.gmark.lang.cpq.QueryGraphCPQ;
import dev.roanh.gmark.lang.cpq.QueryGraphCPQ.Edge;
import dev.roanh.gmark.lang.cpq.QueryGraphCPQ.Vertex;
import dev.roanh.gmark.query.PathSelection;
import dev.roanh.gmark.query.PropertyFilter;
import dev.roanh.gmark.query.Query;
import dev.roanh.gmark.query.Variable;

/**
 * Lowers a generated CPQ workload query to shared MATCH and projection text.
 */
public final class GraphPatternLowering{

	private GraphPatternLowering(){
	}

	public static Lowered lower(Query query){
		var conjuncts = query.getBody().getConjuncts().stream().map(conjunct->{
			if(!(conjunct instanceof ConjunctCPQ cpq)){
				throw new IllegalArgumentException("Only generated CPQ workloads can be exported to GQL and SQL/PGQ.");
			}
			return new Part(cpq, cpq.getCPQ().toQueryGraph());
		}).toList();

		Map<Variable, Variable> aliases = new HashMap<>();
		for(var part : conjuncts){
			if(part.graph().getSourceVertex().equals(part.graph().getTargetVertex())){
				Variable start = representative(aliases, part.conjunct().getSource());
				Variable end = representative(aliases, part.conjunct().getTarget());
				if(!start.equals(end)){
					aliases.put(end, start);
				}
			}
		}

		var navigation = query.getNavigation();
		List<String> patterns = new ArrayList<>();
		for(int index = 0; index < conjuncts.size(); index++){
			var part = conjuncts.get(index);
			var graph = part.graph();
			String start = variable(representative(aliases, part.conjunct().getSource()));
			String end = variable(representative(aliases, part.conjunct().getTarget()));
			Vertex source = graph.getSourceVertex();
			Vertex target = graph.getTargetVertex();
			var vertices = new HashMap<Vertex, String>();
			for(var vertex : graph.getVertices()){
				vertices.put(vertex, "i" + index + "_" + vertex.getID());
			}

			if(navigation != null && navigation.conjunct() == index){
				boolean shortest = navigation.selection() == PathSelection.ANY_SHORTEST;
				String prefix = shortest ? "p = ANY SHORTEST " : navigation.bounds().max() == null ? anyPath(index) : "";
				String step;
				if(graph.getEdges().size() == 1 && navigation.filter().isEmpty()){
					step = connection(graph.getEdges().iterator().next(), source);
				}else{
					step = " (" + motif(graph, vertices, navigation.filter().orElse(null)) + ") ";
				}
				patterns.add(prefix + node(start) + step + navigation.bounds().quantifier() + node(end));
			}else if(part.conjunct().hasStar()){
				if(source.equals(target)){
					// The zero-fold repetition already supplies the entire identity relation.
					patterns.add(node(start));
				}else if(graph.getEdges().size() == 1){
					var edge = graph.getEdges().iterator().next();
					patterns.add(anyPath(index) + node(start) + connection(edge, source) + "*" + node(end));
				}else{
					patterns.add(anyPath(index) + node(start) + " (" + motif(graph, vertices, null) + ") * " + node(end));
				}
			}else{
				vertices.put(source, start);
				vertices.put(target, end);
				patterns.addAll(fixedPatterns(graph, vertices, List.of()));
			}
		}

		String columns = query.getVariables().stream().map(var->
			variable(representative(aliases, var)) + ".id AS " + variable(var)).collect(Collectors.joining(", "));
		if(navigation != null && navigation.selection() == PathSelection.ANY_SHORTEST){
			columns = (columns.isEmpty() ? "" : columns + ", ") + "PATH_LENGTH(p) AS distance";
		}
		return new Lowered(String.join(", ", patterns), columns.isEmpty() ? "TRUE AS matched" : columns);
	}

	/**
	 * Path selection for an unbounded repetition. GQL and SQL/PGQ require one so that cycles
	 * give finitely many matches. The projected endpoints are distinct, so it keeps the result.
	 */
	private static String anyPath(int index){
		return "p" + index + " = ANY SHORTEST ";
	}

	private static String motif(QueryGraphCPQ graph, Map<Vertex, String> vertices, PropertyFilter filter){
		// In a repeated motif the first pattern declares its endpoints. A path
		// through the conjunct establishes them and the remaining edges constrain it.
		Vertex source = graph.getSourceVertex();
		Vertex target = graph.getTargetVertex();
		var queue = new ArrayDeque<Vertex>();
		var previous = new HashMap<Vertex, Edge>();
		queue.add(source);
		previous.put(source, null);
		var edges = sortedEdges(graph);
		while(!queue.isEmpty() && !previous.containsKey(target)){
			var current = queue.remove();
			for(var edge : edges){
				Vertex next = edge.getSource().equals(current) ? edge.getTarget() :
					edge.getTarget().equals(current) ? edge.getSource() : null;
				if(next != null && !previous.containsKey(next)){
					previous.put(next, edge);
					queue.add(next);
				}
			}
		}
		if(!previous.containsKey(target)){
			throw new IllegalArgumentException("A repeated CPQ conjunct must connect its endpoints.");
		}
		List<Edge> path = new ArrayList<>();
		for(Vertex current = target; !current.equals(source);){
			var edge = previous.get(current);
			path.add(edge);
			current = otherEndpoint(edge, current);
		}
		StringBuilder first = new StringBuilder(node(vertices.get(source)));
		Vertex current = source;
		boolean bindEdge = filter != null && filter.target() == PropertyFilter.Target.EDGE;
		for(var edge : path.reversed()){
			Vertex next = otherEndpoint(edge, current);
			first.append(connection(edge, current, bindEdge && current.equals(source) ? "e" : "")).append(node(vertices.get(next)));
			current = next;
		}
		var patterns = fixedPatterns(graph, vertices, path);
		patterns.addFirst(first.toString());
		String body = String.join(", ", patterns);
		if(filter == null) return body;
		String variable = switch(filter.target()){
			case SOURCE -> vertices.get(source);
			case TARGET -> vertices.get(target);
			case EDGE -> "e";
		};
		return body + " WHERE " + variable + "." + filter.property() + " " + filter.operator() + " " + filter.literal();
	}

	private static List<String> fixedPatterns(QueryGraphCPQ graph, Map<Vertex, String> vertices, List<Edge> skip){
		List<String> patterns = new ArrayList<>();
		var unbound = new HashSet<>(graph.getVertices());
		for(var edge : sortedEdges(graph)){
			var source = edge.getSource();
			var target = edge.getTarget();
			unbound.remove(source);
			unbound.remove(target);
			if(!skip.contains(edge)){
				patterns.add(node(vertices.get(source)) + connection(edge, source) + node(vertices.get(target)));
			}
		}
		unbound.stream().sorted().map(vertices::get).map(GraphPatternLowering::node).forEach(patterns::add);
		return patterns;
	}

	private static List<Edge> sortedEdges(QueryGraphCPQ graph){
		return graph.getEdges().stream().sorted(Comparator.comparing(Edge::getSource)
			.thenComparing(Edge::getTarget).thenComparingInt(edge->edge.getLabel().getID())).toList();
	}

	private static Vertex otherEndpoint(Edge edge, Vertex vertex){
		return edge.getSource().equals(vertex) ? edge.getTarget() : edge.getSource();
	}

	private static String connection(Edge edge, Vertex vertex){
		return connection(edge, vertex, "");
	}

	private static String connection(Edge edge, Vertex vertex, String binding){
		String label = "[" + binding + ":L" + edge.getLabel().getID() + "]";
		return edge.getSource().equals(vertex) ? "-" + label + "->" : "<-" + label + "-";
	}

	private static Variable representative(Map<Variable, Variable> aliases, Variable variable){
		while(aliases.containsKey(variable)){
			variable = aliases.get(variable);
		}
		return variable;
	}

	private static String variable(Variable variable){
		return "v" + variable.getID();
	}

	private static String node(String variable){
		return "(" + variable + ")";
	}

	private record Part(ConjunctCPQ conjunct, QueryGraphCPQ graph){
	}

	public record Lowered(String patterns, String columns){
	}
}
