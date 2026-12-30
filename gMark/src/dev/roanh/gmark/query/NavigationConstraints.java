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

import java.util.Objects;
import java.util.Optional;

/** A sampled traversal attached to one zero-based conjunct in a generated query. */
public record NavigationConstraints(int conjunct, RepetitionBounds bounds, PathSelection selection,
		Optional<PropertyFilter> filter){
	public NavigationConstraints{
		if(conjunct < 0) throw new IllegalArgumentException("Invalid navigation conjunct.");
		Objects.requireNonNull(bounds);
		Objects.requireNonNull(selection);
		Objects.requireNonNull(filter);
	}

	@Override
	public String toString(){
		return "step " + (conjunct + 1) + " " + bounds.quantifier() +
			(selection == PathSelection.ANY_SHORTEST ? " ANY SHORTEST + distance" : "") +
			filter.map(f->" WHERE " + f).orElse("");
	}
}
