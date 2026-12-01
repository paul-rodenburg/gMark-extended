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
package dev.roanh.gmark.benchmark;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.roanh.gmark.exception.ConfigException;
import dev.roanh.gmark.gen.benchmark.Benchmark.Format;
import dev.roanh.gmark.gen.benchmark.Benchmark.Runs;
import dev.roanh.gmark.gen.benchmark.BenchmarkParser;
import dev.roanh.gmark.lang.QueryLanguage;

class BenchmarkParserTest{

	@TempDir
	Path directory;

	@Test
	void loadsShippedExample() throws ConfigException{
		var config = BenchmarkParser.parse(Path.of("client/resources/example-benchmark.json"));
		assertEquals(Format.EDGE, config.dataset().format());
		assertTrue(config.dataset().path().endsWith("client/resources/example.edge"));
		assertEquals(new Runs(1, 5), config.runs());
		assertEquals(List.of("bounded-reachability", "shortest-path"), config.queries().stream().map(query->query.family()).toList());
		assertEquals(List.of(QueryLanguage.GQL, QueryLanguage.PGQ),
			config.queries().getFirst().variants().stream().map(variant->variant.language()).toList());
	}

	@Test
	void resolvesRelativeCsvDirectoryAndDefaultsRuns() throws IOException, ConfigException{
		Path csv = Files.createDirectory(directory.resolve("data"));
		Files.writeString(csv.resolve("nodes.csv"), "id\n");
		Files.writeString(csv.resolve("edges.csv"), "id,src,dst\n");
		Path file = write("""
			{
			  "schemaVersion": 1,
			  "name": "CSV benchmark",
			  "dataset": {"format": "csv", "path": "./data"},
			  "queries": [{"id": "nodes", "family": "lookup", "variants": {"gql": "MATCH (a) RETURN a.id"}}]
			}
			""");
		var config = BenchmarkParser.parse(file);
		assertEquals(csv, config.dataset().path());
		assertEquals(new Runs(1, 5), config.runs());
		Files.delete(csv.resolve("edges.csv"));
		assertError(file, "dataset.path");
	}

	@Test
	void rejectsInvalidQueryDuplicateIdsAndRunCounts() throws IOException{
		Files.writeString(directory.resolve("graph.edge"), "1 0 0\n");
		String query = """
			{"id":"q1","family":"lookup","variants":{"gql":"MATCH (a) RETURN a.id"}}
			""";
		String config = """
			{
			  "schemaVersion": 1,
			  "name": "Test benchmark",
			  "dataset": {"format": "edge", "path": "graph.edge"},
			  "runs": {"warmups": 0, "iterations": 2},
			  "queries": [%s]
			}
			""";
		assertError(write(config.formatted(query.replace("a.id", "missing.id"))), "queries[0].variants.gql");
		assertError(write(config.formatted(query + "," + query)), "duplicate query ID");
		assertError(write(config.formatted(query).replace("iterations\": 2", "iterations\": 1.5")), "runs.iterations");
		assertError(write(config.formatted(query).replace("schemaVersion\": 1", "schemaVersion\": 2")), "unsupported version");
		assertError(write(config.formatted(query) + "{}"), "Cannot read");
	}

	private Path write(String json) throws IOException{
		return Files.writeString(directory.resolve("benchmark.json"), json);
	}

	private void assertError(Path file, String expected){
		var error = assertThrows(ConfigException.class, ()->BenchmarkParser.parse(file));
		assertTrue(error.getMessage().contains(expected), error.getMessage());
	}
}
