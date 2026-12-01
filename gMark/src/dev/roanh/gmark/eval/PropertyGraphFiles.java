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
package dev.roanh.gmark.eval;

import java.io.IOException;
import java.io.PushbackReader;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Reads a property graph from a directory containing nodes.csv and edges.csv.
 */
public final class PropertyGraphFiles implements PropertyGraph{
	private final List<Node> nodes = new ArrayList<>();
	private final List<List<Edge>> outgoing = new ArrayList<>();
	private final List<List<Edge>> incoming = new ArrayList<>();
	private int edgeCount;

	private PropertyGraphFiles(){
	}

	public static boolean isCsvGraph(Path path){
		return Files.isDirectory(path) || path.getFileName().toString().equalsIgnoreCase("nodes.csv");
	}

	public static PropertyGraphFiles read(Path path) throws IOException{
		Path directory = Files.isDirectory(path) ? path : path.toAbsolutePath().getParent();
		PropertyGraphFiles graph = new PropertyGraphFiles();
		Map<String, Integer> ids = new HashMap<>();
		readTable(directory.resolve("nodes.csv"), row->{
			String id = required(row, "id");
			int index = graph.nodes.size();
			if(ids.putIfAbsent(id, index) != null){
				throw new IllegalArgumentException("Duplicate node id " + id);
			}
			graph.nodes.add(new Node(index, labels(row), properties(row)));
			graph.outgoing.add(new ArrayList<>());
			graph.incoming.add(new ArrayList<>());
		});
		Set<String> edgeIds = new HashSet<>();
		readTable(directory.resolve("edges.csv"), row->{
			String id = required(row, "id");
			String source = required(row, "source", "src");
			String target = required(row, "target", "dst");
			if(!edgeIds.add(id)){
				throw new IllegalArgumentException("Duplicate edge id " + id);
			}
			Integer from = ids.get(source);
			Integer to = ids.get(target);
			if(from == null || to == null){
				throw new IllegalArgumentException("Unknown node in edge " + id + " (" + source + " -> " + target + ")");
			}
			var properties = properties(row);
			properties.put("source", source);
			properties.put("target", target);
			Edge edge = new Edge(id, from, to, labels(row), properties);
			graph.outgoing.get(from).add(edge);
			graph.incoming.get(to).add(edge);
			graph.edgeCount++;
		});
		return graph;
	}

	private static String required(Map<String, String> row, String name, String... aliases){
		String value = row.get(name);
		for(String alias : aliases){
			if(value == null){
				value = row.get(alias);
			}
		}
		if(value == null || value.isEmpty()){
			throw new IllegalArgumentException("Missing " + name);
		}
		return value;
	}

	private static Set<String> labels(Map<String, String> row){
		String label = row.getOrDefault("label", row.get("kind"));
		return label == null || label.isEmpty() ? Set.of() : Set.of(label);
	}

	private static Map<String, Object> properties(Map<String, String> row){
		Map<String, Object> properties = new HashMap<>();
		row.forEach((name, value)->{
			if(!value.isEmpty()){
				String property = name.endsWith(":string") ? name.substring(0, name.length() - 7) : name;
				Object parsed = switch(name){
					case "id", "source", "target", "src", "dst", "kind", "label" -> value;
					default -> name.equals(property) ? scalar(value) : value;
				};
				properties.put(property, parsed);
			}
		});
		return properties;
	}

	private static Object scalar(String value){
		if(value.equalsIgnoreCase("true") || value.equalsIgnoreCase("false")){
			return Boolean.valueOf(value);
		}
		try{
			return new BigDecimal(value);
		}catch(NumberFormatException e){
			return value;
		}
	}

	private static void readTable(Path file, java.util.function.Consumer<Map<String, String>> accept) throws IOException{
		try(var reader = new PushbackReader(Files.newBufferedReader(file))){
			var header = readRow(reader);
			if(header == null){
				throw new IOException(file + " has no header.");
			}
			header.set(0, header.getFirst().replaceFirst("^\uFEFF", ""));
			header.replaceAll(String::strip);
			if(header.stream().anyMatch(String::isEmpty) || new HashSet<>(header).size() != header.size()){
				throw new IOException(file + " has empty or duplicate column names.");
			}
			var columns = header.stream().map(name->name.replaceFirst(":string$", "")).toList();
			if(new HashSet<>(columns).size() != columns.size() || !header.contains("id") ||
				(file.getFileName().toString().equals("edges.csv") &&
					(!(header.contains("source") || header.contains("src")) ||
					 !(header.contains("target") || header.contains("dst"))))){
				throw new IOException(file + " has missing required columns or duplicate property names.");
			}
			int record = 1;
			for(List<String> values; (values = readRow(reader)) != null;){
				record++;
				if(values.size() == 1 && values.getFirst().isEmpty()){
					continue;
				}
				try{
					if(values.size() != header.size()){
						throw new IllegalArgumentException("Expected " + header.size() + " fields, found " + values.size());
					}
					Map<String, String> row = new HashMap<>();
					for(int column = 0; column < header.size(); column++){
						row.put(header.get(column), values.get(column));
					}
					accept.accept(row);
				}catch(IllegalArgumentException e){
					throw new IOException(file + " record " + record + ": " + e.getMessage(), e);
				}
			}
		}
	}

	private static List<String> readRow(PushbackReader reader) throws IOException{
		List<String> fields = new ArrayList<>();
		StringBuilder field = new StringBuilder();
		boolean quoted = false;
		boolean closed = false;
		boolean read = false;
		for(int next; (next = reader.read()) != -1;){
			read = true;
			char ch = (char)next;
			if(quoted){
				if(ch != '"'){
					field.append(ch);
				}else{
					int following = reader.read();
					if(following == '"'){
						field.append('"');
					}else{
						quoted = false;
						closed = true;
						if(following != -1){
							reader.unread(following);
						}
					}
				}
			}else if(ch == ',' || ch == '\n' || ch == '\r'){
				fields.add(field.toString());
				if(ch != ','){
					if(ch == '\r'){
						int following = reader.read();
						if(following != '\n' && following != -1){
							reader.unread(following);
						}
					}
					return fields;
				}
				field.setLength(0);
				closed = false;
			}else if(ch == '"' && field.isEmpty() && !closed){
				quoted = true;
			}else if(ch == '"' || closed){
				throw new IOException("Unexpected character in quoted CSV field.");
			}else{
				field.append(ch);
			}
		}
		if(quoted){
			throw new IOException("Unterminated quoted CSV field.");
		}
		if(!read){
			return null;
		}
		fields.add(field.toString());
		return fields;
	}

	public int nodeCount(){
		return nodes.size();
	}

	public int edgeCount(){
		return edgeCount;
	}

	@Override
	public Stream<Node> nodes(){
		return nodes.stream();
	}

	@Override
	public Node node(int id){
		return nodes.get(id);
	}

	@Override
	public Stream<Edge> outgoing(int node){
		return outgoing.get(node).stream();
	}

	@Override
	public Stream<Edge> incoming(int node){
		return incoming.get(node).stream();
	}
}
