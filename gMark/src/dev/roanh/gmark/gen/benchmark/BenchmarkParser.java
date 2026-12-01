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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.Strictness;

import dev.roanh.gmark.exception.ConfigException;
import dev.roanh.gmark.gen.benchmark.Benchmark.Dataset;
import dev.roanh.gmark.gen.benchmark.Benchmark.Format;
import dev.roanh.gmark.gen.benchmark.Benchmark.QueryCase;
import dev.roanh.gmark.gen.benchmark.Benchmark.Runs;
import dev.roanh.gmark.gen.benchmark.Benchmark.Variant;
import dev.roanh.gmark.lang.QueryLanguage;
import dev.roanh.gmark.lang.pgq.PGQ;

/**
 * Loads version 1 benchmark manifests. Relative dataset paths are relative to the manifest.
 */
public final class BenchmarkParser{
	private static final Gson JSON = new GsonBuilder().setStrictness(Strictness.STRICT).create();
	private static final Runs DEFAULT_RUNS = new Runs(1, 5);

	private BenchmarkParser(){
	}

	public static Benchmark parse(Path file) throws ConfigException{
		Path manifest = file.toAbsolutePath().normalize();
		try(var input = Files.newBufferedReader(manifest)){
			var root = JSON.fromJson(input, JsonObject.class);
			if(root == null){
				throw invalid("benchmark", "expected a JSON object");
			}
			int version = integer(root.get("schemaVersion"), "schemaVersion", 1);
			if(version != 1){
				throw invalid("schemaVersion", "unsupported version " + version + " (expected 1)");
			}
			checkFields(root, "benchmark", "schemaVersion", "name", "description", "dataset", "runs", "queries");
			String name = string(root.get("name"), "name");
			String description = root.has("description") ? string(root.get("description"), "description") : "";
			Dataset dataset = dataset(object(root.get("dataset"), "dataset"), manifest.getParent());
			Runs runs = root.has("runs") ? runs(object(root.get("runs"), "runs")) : DEFAULT_RUNS;
			return new Benchmark(name, description, dataset, runs, queries(root.get("queries"), dataset.format()));
		}catch(IOException | JsonParseException | IllegalArgumentException e){
			throw new ConfigException("Cannot read " + manifest.getFileName() + ": " + e.getMessage());
		}
	}

	private static Dataset dataset(JsonObject data, Path directory) throws ConfigException{
		checkFields(data, "dataset", "format", "path");
		String format = string(data.get("format"), "dataset.format").toLowerCase(Locale.ROOT);
		Format type = switch(format){
			case "edge" -> Format.EDGE;
			case "csv" -> Format.CSV;
			default -> throw invalid("dataset.format", "expected edge or csv");
		};
		String filename = string(data.get("path"), "dataset.path");
		Path path = directory.resolve(filename).normalize();
		boolean present = switch(type){
			case EDGE -> Files.isRegularFile(path) && Files.isReadable(path);
			case CSV -> Files.isDirectory(path) && Files.isRegularFile(path.resolve("nodes.csv")) &&
				Files.isReadable(path.resolve("nodes.csv")) && Files.isRegularFile(path.resolve("edges.csv")) &&
				Files.isReadable(path.resolve("edges.csv"));
		};
		if(!present){
			String expected = type == Format.EDGE ? "a readable graph file" : "a directory containing readable nodes.csv and edges.csv";
			throw invalid("dataset.path", "expected " + expected + " at " + path);
		}
		return new Dataset(type, path);
	}

	private static Runs runs(JsonObject data) throws ConfigException{
		checkFields(data, "runs", "warmups", "iterations");
		int warmups = data.has("warmups") ? integer(data.get("warmups"), "runs.warmups", 0) : DEFAULT_RUNS.warmups();
		int iterations = data.has("iterations") ? integer(data.get("iterations"), "runs.iterations", 1) : DEFAULT_RUNS.iterations();
		return new Runs(warmups, iterations);
	}

	private static List<QueryCase> queries(JsonElement data, Format format) throws ConfigException{
		if(data == null || !data.isJsonArray() || data.getAsJsonArray().isEmpty()){
			throw invalid("queries", "expected a non-empty array");
		}
		List<QueryCase> queries = new ArrayList<>();
		var ids = new HashSet<String>();
		for(var entry : data.getAsJsonArray()){
			String field = "queries[" + queries.size() + "]";
			var query = object(entry, field);
			checkFields(query, field, "id", "family", "variants");
			String id = string(query.get("id"), field + ".id");
			if(!ids.add(id)){
				throw invalid(field + ".id", "duplicate query ID " + id);
			}
			String family = string(query.get("family"), field + ".family");
			var variants = object(query.get("variants"), field + ".variants");
			queries.add(new QueryCase(id, family, variants(variants, field + ".variants", format)));
		}
		return queries;
	}

	private static List<Variant> variants(JsonObject data, String field, Format format) throws ConfigException{
		if(data.isEmpty()){
			throw invalid(field, "expected at least one query language");
		}
		List<Variant> variants = new ArrayList<>();
		var languages = EnumSet.noneOf(QueryLanguage.class);
		for(var entry : data.entrySet()){
			String name = entry.getKey();
			String variantField = field + "." + name;
			QueryLanguage language = QueryLanguage.fromName(name).orElseThrow(()->
				invalid(variantField, "expected gql, pgq, cpq, or rpq"));
			if(!language.isReachabilityQueryLanguage() && language != QueryLanguage.GQL && language != QueryLanguage.PGQ){
				throw invalid(variantField, "expected gql, pgq, cpq, or rpq");
			}
			if(!languages.add(language)){
				throw invalid(variantField, "duplicate query language");
			}
			if(format == Format.CSV && language.isReachabilityQueryLanguage()){
				throw invalid(variantField, "CPQ and RPQ require an edge dataset");
			}
			String statement = string(entry.getValue(), variantField);
			try{
				if(language.parse(statement) instanceof PGQ pgq){
					pgq.requireLoadedGraph();
				}
			}catch(IllegalArgumentException e){
				throw invalid(variantField, e.getMessage());
			}
			variants.add(new Variant(language, statement));
		}
		return variants;
	}

	private static void checkFields(JsonObject data, String field, String... allowed) throws ConfigException{
		List<String> fields = List.of(allowed);
		for(String name : data.keySet()){
			if(!fields.contains(name)){
				throw invalid(field + "." + name, "unknown field");
			}
		}
	}

	private static JsonObject object(JsonElement value, String field) throws ConfigException{
		if(value == null || !value.isJsonObject()){
			throw invalid(field, "expected an object");
		}
		return value.getAsJsonObject();
	}

	private static String string(JsonElement value, String field) throws ConfigException{
		if(value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString() || value.getAsString().isBlank()){
			throw invalid(field, "expected non-empty text");
		}
		return value.getAsString();
	}

	private static int integer(JsonElement value, String field, int minimum) throws ConfigException{
		if(value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber()){
			try{
				int number = value.getAsBigDecimal().intValueExact();
				if(number >= minimum){
					return number;
				}
			}catch(ArithmeticException | NumberFormatException e){
				throw invalid(field, "expected an integer at least " + minimum);
			}
		}
		throw invalid(field, "expected an integer at least " + minimum);
	}

	private static ConfigException invalid(String field, String message){
		return new ConfigException(field + ": " + message);
	}
}
