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
package dev.roanh.gmark.query;

import java.math.BigDecimal;
import java.util.Set;

/** A typed comparison evaluated inside each traversal step. */
public record PropertyFilter(Target target, String property, String operator, Object value){
	public enum Target{ SOURCE, TARGET, EDGE }

	public PropertyFilter{
		if(target == null || !property.matches("[A-Za-z_][A-Za-z0-9_]*")){
			throw new IllegalArgumentException("Invalid filter target or property name.");
		}
		if(!Set.of("=", "!=", "<>", "<", ">", "<=", ">=").contains(operator)){
			throw new IllegalArgumentException("Invalid comparison operator: " + operator);
		}
		if(!(value instanceof String || value instanceof Boolean || value instanceof BigDecimal)){
			throw new IllegalArgumentException("Expected a string, boolean or number for " + property);
		}
	}

	public String literal(){
		return switch(value){
			case String s -> "'" + s.replace("'", "''") + "'";
			case BigDecimal n -> n.toPlainString();
			default -> value.toString();
		};
	}

	@Override
	public String toString(){
		return target + "." + property + " " + operator + " " + literal();
	}
}
