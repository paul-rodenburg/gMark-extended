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

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import dev.roanh.gmark.ast.OperationType;
import dev.roanh.gmark.ast.QueryTree;
import dev.roanh.gmark.lang.generic.GraphPattern;
import dev.roanh.gmark.lang.generic.GraphPattern.Direction;
import dev.roanh.gmark.lang.gql.MatchPlan.Fixed;
import dev.roanh.gmark.lang.gql.MatchPlan.Repeat;
import dev.roanh.gmark.lang.gql.MatchPlan.Term;
import dev.roanh.gmark.lang.gql.MatchPlan.Value;
import dev.roanh.gmark.util.IndentWriter;

/**
 * A property-graph match and its RETURN clause.
 */
public record QueryGQL(MatchPlan plan, List<Projection> projections, boolean distinct) implements GQL{

	public QueryGQL(GraphPattern pattern, List<Projection> projections, boolean distinct){
		this(new MatchPlan(List.of(new Fixed(pattern)), List.of()), projections, distinct);
	}

	public QueryGQL{
		Objects.requireNonNull(plan, "plan");
		projections = List.copyOf(projections);
		if(plan.terms().isEmpty()){
			throw new IllegalArgumentException("MATCH requires at least one pattern.");
		}
		if(projections.isEmpty()){
			throw new IllegalArgumentException("RETURN requires at least one expression.");
		}
		Map<String, Boolean> variables = new HashMap<>();
		Set<String> paths = new HashSet<>();
		for(Term term : plan.terms()){
			switch(term){
				case Fixed fixed -> register(variables, fixed.pattern());
				case Repeat repeat -> {
					register(variables, repeat.start().variable(), true);
					register(variables, repeat.end().variable(), true);
					if(repeat.shortestPath().isPresent() && !paths.add(repeat.shortestPath().orElseThrow())){
						throw new IllegalArgumentException("A shortest-path name must be unique.");
					}
					if(repeat.shortestPath().isEmpty() && !distinct){
						throw new IllegalArgumentException("Repeated reachability requires DISTINCT projection.");
					}
					validateMotif(repeat);
				}
			}
		}
		if(paths.stream().anyMatch(variables::containsKey)){
			throw new IllegalArgumentException("A path name must differ from graph element names.");
		}
		validateFilters(plan, variables);
		for(Projection projection : projections){
			if(!projection.constant() && !(projection.length() ? paths : variables.keySet()).contains(projection.variable())){
				throw new IllegalArgumentException("Unknown RETURN variable: " + projection.variable());
			}
		}
	}

	@Override
	public GraphPattern pattern(){
		return switch(plan.terms().getFirst()){
			case Fixed fixed -> fixed.pattern();
			case Repeat repeat -> repeat.body();
		};
	}

	private static void validateMotif(Repeat repeat){
		if(repeat.motif() == null){
			return;
		}
		Map<String, Boolean> inner = new HashMap<>();
		for(Term term : repeat.motif().terms()){
			if(!(term instanceof Fixed fixed)){
				throw new IllegalArgumentException("Nested repetition inside a motif is not supported.");
			}
			register(inner, fixed.pattern());
		}
		GraphPattern first = repeat.body();
		var end = first.steps().isEmpty() ? first.start() : first.steps().getLast().next();
		if(first.start().variable().isEmpty() || end.variable().isEmpty()){
			throw new IllegalArgumentException("Name the endpoints of the first pattern inside a repeated motif.");
		}
		validateFilters(repeat.motif(), inner);
	}

	private static void validateFilters(MatchPlan plan, Map<String, Boolean> known){
		for(var filter : plan.filters()){
			validateValue(filter.left(), known);
			validateValue(filter.right(), known);
		}
	}

	private static void validateValue(Value value, Map<String, Boolean> known){
		if(value != null && value.variable() != null && !known.containsKey(value.variable())){
			throw new IllegalArgumentException("Unknown WHERE variable: " + value.variable());
		}
	}

	private static void register(Map<String, Boolean> variables, GraphPattern pattern){
		register(variables, pattern.start().variable(), true);
		for(var step : pattern.steps()){
			register(variables, step.edge().variable(), false);
			register(variables, step.next().variable(), true);
		}
	}

	private static void register(Map<String, Boolean> variables, Optional<String> name, boolean node){
		name.ifPresent(variable->{
			Boolean previous = variables.putIfAbsent(variable, node);
			if(previous != null && previous != node){
				throw new IllegalArgumentException("Variable is used as both a node and an edge: " + variable);
			}
		});
	}

	@Override
	public String toFormalSyntax(){
		return "MATCH " + formatPlan(plan) + (distinct ? " RETURN DISTINCT " : " RETURN ") +
			projections.stream().map(QueryGQL::formatProjection).collect(Collectors.joining(", "));
	}

	private static String formatPlan(MatchPlan plan){
		String patterns = plan.terms().stream().map(QueryGQL::formatTerm).collect(Collectors.joining(", "));
		if(plan.filters().isEmpty()){
			return patterns;
		}
		return patterns + " WHERE " + plan.filters().stream().map(filter->formatValue(filter.left()) + " " +
			filter.operator() + (filter.right() == null ? "" : " " + formatValue(filter.right())))
			.collect(Collectors.joining(" AND "));
	}

	private static String formatTerm(Term term){
		if(term instanceof Fixed fixed){
			StringBuilder text = new StringBuilder(formatNode(fixed.pattern().start()));
			for(var step : fixed.pattern().steps()){
				text.append(formatEdge(step.edge())).append(formatNode(step.next()));
			}
			return text.toString();
		}
		Repeat repeat = (Repeat)term;
		String shortest = repeat.shortestPath().map(name->ParserGQL.formatIdentifier(name) + " = ANY SHORTEST ").orElse("");
		String body = repeat.motif() == null ? formatEdge(repeat.edge().steps().getFirst().edge()) : "(" + formatPlan(repeat.motif()) + ")";
		return shortest + formatNode(repeat.start()) + body +
			"{" + repeat.min() + "," + (repeat.max() == null ? "" : repeat.max()) + "}" + formatNode(repeat.end());
	}

	private static String formatEdge(GraphPattern.Edge edge){
		return (edge.direction() == Direction.INCOMING ? "<-[" : "-[") + formatElement(edge.variable(), edge.label()) +
			(edge.direction() == Direction.OUTGOING ? "]->" : "]-");
	}

	private static String formatProjection(Projection projection){
		String variable = ParserGQL.formatIdentifier(projection.variable());
		String expression = projection.constant() ? "TRUE" : projection.length() ? "PATH_LENGTH(" + variable + ")" :
			variable + projection.property().map(name->"." + ParserGQL.formatIdentifier(name)).orElse("");
		return expression + projection.alias().map(name->" AS " + ParserGQL.formatIdentifier(name)).orElse("");
	}

	private static String formatValue(Value value){
		if(value.variable() != null){
			return ParserGQL.formatIdentifier(value.variable()) + "." + ParserGQL.formatIdentifier(value.property());
		}
		return switch(value.literal()){
			case null -> "NULL";
			case BigDecimal number -> number.toPlainString();
			case String text -> "'" + text.replace("'", "''") + "'";
			default -> value.literal().toString();
		};
	}

	private static String formatNode(GraphPattern.Node node){
		return "(" + formatElement(node.variable(), node.label()) + ")";
	}

	private static String formatElement(Optional<String> variable, Optional<String> label){
		return variable.map(ParserGQL::formatIdentifier).orElse("") +
			label.map(name->":" + ParserGQL.formatIdentifier(name)).orElse("");
	}

	@Override
	public String toString(){
		return toFormalSyntax();
	}

	@Override
	public OperationType getOperationType(){
		throw new UnsupportedOperationException("GQL is evaluated directly as a property graph pattern.");
	}

	@Override
	public QueryTree toAbstractSyntaxTree(){
		throw new UnsupportedOperationException("GQL is evaluated directly as a property graph pattern.");
	}

	@Override
	public void writeSQL(IndentWriter writer){
		throw new UnsupportedOperationException("GQL to SQL conversion is not implemented.");
	}

	@Override
	public void writeXML(IndentWriter writer){
		throw new UnsupportedOperationException("GQL XML export is not implemented.");
	}
}
