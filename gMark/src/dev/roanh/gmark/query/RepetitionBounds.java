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

/** Number of traversals of a complete step. A null upper bound means unbounded. */
public record RepetitionBounds(int min, Integer max){
	public RepetitionBounds{
		if(min < 0 || (max != null && max < min)){
			throw new IllegalArgumentException("Repetition requires 0 <= min <= max.");
		}
	}

	public String quantifier(){
		return max == null && min == 0 ? "*" : "{" + min + "," + (max == null ? "" : max) + "}";
	}
}
