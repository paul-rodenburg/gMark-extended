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

import java.util.List;
import java.util.Optional;

import dev.roanh.gmark.lang.generic.GraphPattern;
import dev.roanh.gmark.lang.generic.GraphPattern.Node;

/**
 * A conjunction of graph patterns and filters. Repetition can take a whole
 * conjunctive pattern as its step relation.
 */
public record MatchPlan(List<Term> terms, List<Condition> filters){

	public MatchPlan{
		terms = List.copyOf(terms);
		filters = List.copyOf(filters);
	}

	public sealed interface Term permits Fixed, Repeat{
	}

	public record Fixed(GraphPattern pattern) implements Term{
	}

	public record Repeat(Node start, Node end, GraphPattern edge, MatchPlan motif,
			int min, Integer max, Optional<String> shortestPath) implements Term{
		public Repeat{
			if(min < 0 || (max != null && max < min)){
				throw new IllegalArgumentException("Invalid path bounds.");
			}
			if((edge == null) == (motif == null)){
				throw new IllegalArgumentException("A repeated step requires an edge or a motif.");
			}
		}

		public GraphPattern body(){
			return edge == null ? ((Fixed)motif.terms().getFirst()).pattern() : edge;
		}
	}

	public record Value(String variable, String property, Object literal){
		public static Value property(String variable, String property){
			return new Value(variable, property, null);
		}

		public static Value literal(Object literal){
			return new Value(null, null, literal);
		}
	}

	public record Condition(Value left, String operator, Value right){
	}
}
