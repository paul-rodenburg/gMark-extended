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
package dev.roanh.gmark.lang.pgq;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import dev.roanh.gmark.lang.gql.ParserGQL;
import dev.roanh.gmark.type.schema.Predicate;

/**
 * Parses the local SQL/PGQ SELECT ... GRAPH_TABLE subset.
 */
public final class ParserPGQ{

	private static final Pattern HEADER = Pattern.compile(
		"\\A\\s*SELECT\\s+(DISTINCT\\s+)?\\*\\s+FROM\\s+GRAPH_TABLE\\s*\\(\\s*" +
		"([\\p{L}_][\\p{L}\\p{N}_]*|\"(?:[^\"]|\"\")+\")\\s+MATCH\\b",
		Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
	private static final Pattern COLUMNS = Pattern.compile("COLUMNS\\s*\\(", Pattern.CASE_INSENSITIVE);
	private static final Pattern TRAILER = Pattern.compile("\\)\\s*\\)\\s*;?\\s*\\z");

	private ParserPGQ(){
	}

	public static QueryPGQ parse(String query){
		if(query == null){
			throw new IllegalArgumentException("No SQL/PGQ query provided.");
		}
		Matcher header = HEADER.matcher(query);
		if(!header.find()){
			throw new IllegalArgumentException("Expected SELECT [DISTINCT] * FROM GRAPH_TABLE (graph MATCH ... COLUMNS (...)).");
		}

		Matcher columns = COLUMNS.matcher(query);
		int columnsStart = findColumns(query, header.end(), columns);
		if(columnsStart < 0){
			throw new IllegalArgumentException("Expected COLUMNS after the MATCH pattern.");
		}

		int projectionStart = columns.end();
		int projectionEnd = findProjectionEnd(query, projectionStart);
		if(projectionEnd < 0 || !TRAILER.matcher(query).region(projectionEnd, query.length()).matches()){
			throw new IllegalArgumentException("Expected closing parentheses for COLUMNS and GRAPH_TABLE.");
		}

		String graph = header.group(2);
		if(graph.startsWith("\"")){
			graph = graph.substring(1, graph.length() - 1).replace("\"\"", "\"");
		}
		boolean distinct = header.group(1) != null;
		String match = query.substring(header.end(), columnsStart);
		String projection = query.substring(projectionStart, projectionEnd);
		var parsed = ParserGQL.parse("MATCH " + match + (distinct ? " RETURN DISTINCT " : " RETURN ") + projection);
		if(parsed.distinct() != distinct){
			throw new IllegalArgumentException("Place DISTINCT after SELECT.");
		}
		return new QueryPGQ(graph, parsed, query.strip());
	}

	/**
	 * Keeps label names in the pattern for resolution by the property graph.
	 */
	public static QueryPGQ parse(String query, List<Predicate> labels){
		return parse(query);
	}

	private static int findColumns(String text, int start, Matcher columns){
		int depth = 0;
		char quote = 0;
		for(int i = start; i < text.length(); i++){
			char ch = text.charAt(i);
			if(quote != 0){
				if(ch == quote) quote = 0;
			}else if(ch == '"' || ch == '\''){
				quote = ch;
			}else{
				switch(ch){
					case '(', '[' -> depth++;
					case ')', ']' -> depth--;
					case 'C', 'c' -> {
						if(depth == 0 && (i == start || !Character.isUnicodeIdentifierPart(text.codePointBefore(i))) &&
							columns.region(i, text.length()).lookingAt()){
							return i;
						}
					}
					default -> {
					}
				}
			}
		}
		return -1;
	}

	private static int findProjectionEnd(String text, int start){
		int depth = 0;
		boolean quoted = false;
		for(int i = start; i < text.length(); i++){
			char ch = text.charAt(i);
			if(ch == '"'){
				quoted = !quoted;
			}else if(!quoted){
				if(ch == '('){
					depth++;
				}else if(ch == ')' && depth-- == 0){
					return i;
				}else if(ch == ';'){
					return -1;
				}
			}
		}
		return -1;
	}
}
