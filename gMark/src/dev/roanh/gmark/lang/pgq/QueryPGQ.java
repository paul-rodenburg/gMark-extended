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

import java.util.Objects;

import dev.roanh.gmark.ast.OperationType;
import dev.roanh.gmark.ast.QueryTree;
import dev.roanh.gmark.lang.generic.GraphPattern;
import dev.roanh.gmark.lang.gql.QueryGQL;
import dev.roanh.gmark.util.IndentWriter;

/**
 * The graph name, local MATCH and COLUMNS plan, and original SQL/PGQ statement.
 */
public record QueryPGQ(String graphName, QueryGQL match, String statement) implements PGQ{

	public QueryPGQ{
		Objects.requireNonNull(graphName, "graphName");
		Objects.requireNonNull(match, "match");
		Objects.requireNonNull(statement, "statement");
	}

	public GraphPattern pattern(){
		return match.pattern();
	}

	@Override
	public OperationType getOperationType(){
		throw new UnsupportedOperationException("SQL/PGQ is evaluated directly as a property graph pattern.");
	}

	@Override
	public QueryTree toAbstractSyntaxTree(){
		throw new UnsupportedOperationException("SQL/PGQ is evaluated directly as a property graph pattern.");
	}

	@Override
	public String toFormalSyntax(){
		return statement;
	}

	@Override
	public void writeSQL(IndentWriter writer){
		writer.print(statement);
	}

	@Override
	public void writeXML(IndentWriter writer){
		throw new UnsupportedOperationException("SQL/PGQ XML export is not implemented.");
	}
}
