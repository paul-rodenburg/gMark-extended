/*
 * gMark: A domain- and query language-independent query workload generator and query language utility library.
 * Copyright (C) 2021  Roan Hofland (roan@roanh.dev).  All rights reserved.
 * Copyright (C) 2026 Paul Rodenburg.
 * GitHub Repository: https://github.com/paul-rodenburg/gMark-extended
 * Upstream Repository: https://github.com/RoanH/gMark
 *
 * gMark is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * gMark is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package dev.roanh.gmark.lang.gql;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.Optional;
import java.util.regex.Pattern;

import dev.roanh.gmark.lang.generic.GraphPattern;
import dev.roanh.gmark.lang.generic.GraphPattern.Direction;
import dev.roanh.gmark.lang.generic.GraphPattern.Edge;
import dev.roanh.gmark.lang.generic.GraphPattern.Node;
import dev.roanh.gmark.lang.generic.GraphPattern.Step;
import dev.roanh.gmark.lang.gql.GQL.Projection;
import dev.roanh.gmark.lang.gql.MatchPlan.Condition;
import dev.roanh.gmark.lang.gql.MatchPlan.Fixed;
import dev.roanh.gmark.lang.gql.MatchPlan.Repeat;
import dev.roanh.gmark.lang.gql.MatchPlan.Term;
import dev.roanh.gmark.lang.gql.MatchPlan.Value;
import dev.roanh.gmark.type.schema.Predicate;

/**
 * Parser for the local read-only MATCH and RETURN subset.
 */
public final class ParserGQL{

	private static final Pattern REGULAR_IDENTIFIER = Pattern.compile("[\\p{L}_][\\p{L}\\p{N}_]*");
	private static final Pattern QUOTED_IDENTIFIER = Pattern.compile("\"(?:[^\"]|\"\")+\"");
	private static final Pattern NUMERIC_LABEL = Pattern.compile("[0-9]+");

	private static final Set<String> QUOTED_KEYWORDS = Set.of("DISTINCT", "IS", "TRUE", "FALSE", "NULL");
	private static final Pattern STRING = Pattern.compile("'(?:[^']|'')*'");
	private static final Pattern NUMBER = Pattern.compile("[+-]?[0-9]+(?:\\.[0-9]+)?");

	private final String query;
	private int position;

	private ParserGQL(String query){
		this.query = query;
	}

	public static QueryGQL parse(String query){
		if(query == null){
			throw new IllegalArgumentException("No GQL query provided.");
		}
		return new ParserGQL(query).parseQuery();
	}

	/**
	 * Keeps label names in the pattern for resolution by the property graph.
	 */
	public static QueryGQL parse(String query, List<Predicate> labels){
		return parse(query);
	}

	private QueryGQL parseQuery(){
		requireKeyword("MATCH");
		MatchPlan plan = parseMatch();
		requireKeyword("RETURN");
		boolean distinct = takeKeyword("DISTINCT");
		List<Projection> projections = new ArrayList<>();
		do{
			boolean constant = takeKeyword("TRUE");
			String variable = constant ? "" : identifier();
			boolean length = !constant && variable.equalsIgnoreCase("PATH_LENGTH") && take("(");
			if(length){
				variable = identifier();
				require(")");
			}

			Optional<String> property = !constant && !length && take(".") ? Optional.of(identifier()) : Optional.empty();
			Optional<String> alias = takeKeyword("AS") ? Optional.of(identifier()) : Optional.empty();
			projections.add(new Projection(variable, property, alias, length, constant));
		}while(take(","));

		take(";");
		skipWhitespace();
		if(position != query.length()){
			throw expected("end of query");
		}
		return new QueryGQL(plan, projections, distinct);
	}

	private MatchPlan parseMatch(){
		List<Term> terms = new ArrayList<>();
		List<Condition> filters = new ArrayList<>();
		do{
			terms.add(parseTerm(filters));
		}while(take(","));
		if(takeKeyword("WHERE")){
			parseConditions(filters);
		}
		return new MatchPlan(terms, filters);
	}

	private Term parseTerm(List<Condition> filters){
		Optional<String> shortest = Optional.empty();
		if(!peek("(")){
			shortest = Optional.of(identifier());
			require("=");
			requireKeyword("ANY");
			requireKeyword("SHORTEST");
		}

		Node start = parseNode(filters);
		if(take("(")){
			MatchPlan motif = parseMatch();
			require(")");
			Bounds bounds = bounds();
			if(bounds == null){
				throw expected("a motif repetition bound");
			}
			Node end = parseNode(filters);
			return new Repeat(start, end, null, motif, bounds.min(), bounds.max(), shortest);
		}

		List<Step> steps = new ArrayList<>();
		while(peek("-") || peek("<-")){
			List<Condition> edgeFilters = new ArrayList<>();
			Edge edge = parseEdge(edgeFilters);
			Bounds bounds = bounds();
			Node next = parseNode(filters);
			if(bounds != null){
				if(!steps.isEmpty() || edge.variable().isPresent() || !edgeFilters.isEmpty()){
					throw expected("a single quantified edge without an edge variable or inline edge filter");
				}
				return new Repeat(start, next, new GraphPattern(start, List.of(new Step(edge, next))), null,
					bounds.min(), bounds.max(), shortest);
			}
			filters.addAll(edgeFilters);
			steps.add(new Step(edge, next));
		}
		if(shortest.isPresent()){
			throw expected("a quantified path after ANY SHORTEST");
		}
		return new Fixed(new GraphPattern(start, steps));
	}

	private Bounds bounds(){
		if(take("*")) return new Bounds(0, null);
		if(take("+")) return new Bounds(1, null);
		if(take("?")) return new Bounds(0, 1);
		if(!take("{")) return null;
		int min = Integer.parseInt(token(NUMERIC_LABEL).orElseThrow(()->expected("a nonnegative lower bound")));
		Integer max = min;
		if(take(",")){
			max = token(NUMERIC_LABEL).map(Integer::valueOf).orElse(null);
		}
		require("}");
		return new Bounds(min, max);
	}

	private record Bounds(int min, Integer max){
	}

	private void parseConditions(List<Condition> filters){
		do{
			Value left = value();
			if(takeKeyword("IS")){
				boolean negate = takeKeyword("NOT");
				requireKeyword("NULL");
				filters.add(new Condition(left, negate ? "IS NOT NULL" : "IS NULL", null));
			}else{
				String operator = List.of("<=", ">=", "<>", "!=", "=", "<", ">").stream()
					.filter(this::take).findFirst().orElseThrow(()->expected("a comparison operator"));
				filters.add(new Condition(left, operator, value()));
			}
		}while(takeKeyword("AND"));
	}

	private Value value(){
		Optional<String> string = token(STRING);
		if(string.isPresent()){
			String text = string.orElseThrow();
			return Value.literal(text.substring(1, text.length() - 1).replace("''", "'"));
		}
		Optional<String> number = token(NUMBER);
		if(number.isPresent()) return Value.literal(new BigDecimal(number.orElseThrow()));
		if(takeKeyword("TRUE")) return Value.literal(true);
		if(takeKeyword("FALSE")) return Value.literal(false);
		if(takeKeyword("NULL")) return Value.literal(null);
		String variable = identifier();
		require(".");
		return Value.property(variable, identifier());
	}

	private Node parseNode(List<Condition> filters){
		require("(");
		Element element = parseElement();
		if(takeKeyword("WHERE")){
			parseConditions(filters);
		}
		require(")");
		return new Node(element.variable(), element.label());
	}

	private Edge parseEdge(List<Condition> filters){
		if(take("->")){
			return new Edge(Optional.empty(), Optional.empty(), Direction.OUTGOING);
		}
		boolean incoming = take("<-");
		if(!incoming){
			require("-");
		}
		Direction direction = incoming ? Direction.INCOMING : Direction.UNDIRECTED;
		if(!take("[")){
			return new Edge(Optional.empty(), Optional.empty(), direction);
		}

		Element element = parseElement();
		if(takeKeyword("WHERE")){
			parseConditions(filters);
		}
		require("]");
		if(!incoming && take("->")){
			return new Edge(element.variable(), element.label(), Direction.OUTGOING);
		}
		require("-");
		return new Edge(element.variable(), element.label(), direction);
	}

	private Element parseElement(){
		boolean unnamedWithLabel = takeKeyword("IS");
		Optional<String> variable = unnamedWithLabel ? Optional.empty() : readIdentifier();
		Optional<String> label = Optional.empty();
		if(unnamedWithLabel || take(":") || takeKeyword("IS")){
			label = Optional.of(token(NUMERIC_LABEL).or(()->readIdentifier()).orElseThrow(()->expected("a label")));
		}
		return new Element(variable, label);
	}

	private record Element(Optional<String> variable, Optional<String> label){
	}

	private String identifier(){
		return readIdentifier().orElseThrow(()->expected("an identifier"));
	}

	private Optional<String> readIdentifier(){
		return token(QUOTED_IDENTIFIER)
			.map(name->name.substring(1, name.length() - 1).replace("\"\"", "\""))
			.or(()->token(REGULAR_IDENTIFIER));
	}

	private Optional<String> token(Pattern pattern){
		skipWhitespace();
		var matcher = pattern.matcher(query).region(position, query.length());
		if(!matcher.lookingAt()){
			return Optional.empty();
		}
		position = matcher.end();
		return Optional.of(matcher.group());
	}

	static String formatIdentifier(String name){
		if(REGULAR_IDENTIFIER.matcher(name).matches() && !QUOTED_KEYWORDS.contains(name.toUpperCase(Locale.ROOT))){
			return name;
		}
		return "\"" + name.replace("\"", "\"\"") + "\"";
	}

	private boolean takeKeyword(String keyword){
		skipWhitespace();
		int end = position + keyword.length();
		if(query.regionMatches(true, position, keyword, 0, keyword.length()) &&
			(end == query.length() || !Character.isUnicodeIdentifierPart(query.codePointAt(end)))){
			position = end;
			return true;
		}
		return false;
	}

	private void requireKeyword(String keyword){
		if(!takeKeyword(keyword)){
			throw expected(keyword);
		}
	}

	private void require(String symbol){
		if(!take(symbol)){
			throw expected("'" + symbol + "'");
		}
	}

	private boolean take(String symbol){
		if(!peek(symbol)){
			return false;
		}
		position += symbol.length();
		return true;
	}

	private boolean peek(String symbol){
		skipWhitespace();
		return query.startsWith(symbol, position);
	}

	private void skipWhitespace(){
		while(position < query.length() && Character.isWhitespace(query.charAt(position))){
			position++;
		}
	}

	private IllegalArgumentException expected(String token){
		return new IllegalArgumentException("Expected " + token + " at character " + (position + 1) + ".");
	}
}
