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
package dev.roanh.gmark.gen.benchmark;

import java.nio.file.Path;
import java.util.List;

import dev.roanh.gmark.lang.QueryLanguage;

/**
 * A dataset, query cases, and run settings loaded from a benchmark manifest.
 */
public record Benchmark(String name, String description, Dataset dataset, Runs runs, List<QueryCase> queries){

	public Benchmark{
		queries = List.copyOf(queries);
	}

	public record Dataset(Format format, Path path){
	}

	public enum Format{
		EDGE, CSV
	}

	public record Runs(int warmups, int iterations){
	}

	public record QueryCase(String id, String family, List<Variant> variants){
		public QueryCase{
			variants = List.copyOf(variants);
		}
	}

	public record Variant(QueryLanguage language, String statement){
	}
}
