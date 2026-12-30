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
package dev.roanh.gmark.gen.workload;

import java.math.BigDecimal;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

import org.w3c.dom.Element;

import dev.roanh.gmark.gen.workload.cpq.ConjunctCPQ;
import dev.roanh.gmark.query.NavigationConstraints;
import dev.roanh.gmark.query.PathSelection;
import dev.roanh.gmark.query.PropertyFilter;
import dev.roanh.gmark.query.Query;
import dev.roanh.gmark.query.RepetitionBounds;
import dev.roanh.gmark.type.schema.Schema;
import dev.roanh.gmark.util.Util;

/** XML options shared by the two graph-pattern workload types. */
public record NavigationOptions(RepetitionBounds bounds, double shortest, Double repeatedPattern, boolean joined,
		double filterProbability, PropertyFilter filter){

	static NavigationOptions parse(Element element, Schema schema){
		var children = ConfigParser.stream(element.getChildNodes()).filter(Element.class::isInstance)
			.map(Element.class::cast).toList();
		var names = Set.of("repetition", "shortest", "repeatedPattern", "propertyFilter");
		if(children.isEmpty() || children.stream().anyMatch(e->!names.contains(e.getTagName())) ||
			children.stream().map(Element::getTagName).distinct().count() != children.size()){
			throw new IllegalArgumentException("Expected unique navigation settings from " + names);
		}
		Element repeat = ConfigParser.getElement(element, "repetition");
		Element pattern = ConfigParser.getElement(element, "repeatedPattern");
		Element path = ConfigParser.getElement(element, "shortest");
		Element property = ConfigParser.getElement(element, "propertyFilter");
		RepetitionBounds bounds = null;
		if(repeat != null){
			String max = repeat.getAttribute("max");
			bounds = new RepetitionBounds(Integer.parseInt(repeat.getAttribute("min")),
				max.equals("*") ? null : Integer.valueOf(max));
		}
		String kind = pattern == null ? "" : pattern.getAttribute("kind");
		if(!kind.isEmpty() && !kind.equals("joined") && !kind.equals("multiEdge")){
			throw new IllegalArgumentException("Expected repeatedPattern kind multiEdge or joined.");
		}
		return new NavigationOptions(bounds, probability(path), pattern == null ? null : probability(pattern), kind.equals("joined"),
			probability(property), property == null ? null : parseFilter(property, schema));
	}

	private static double probability(Element e){
		if(e == null) return 0;
		double value = e.hasAttribute("probability") ? Double.parseDouble(e.getAttribute("probability")) : 1;
		if(!Double.isFinite(value) || value < 0 || value > 1){
			throw new IllegalArgumentException(e.getTagName() + " probability must be between 0 and 1.");
		}
		return value;
	}

	private static PropertyFilter parseFilter(Element e, Schema schema){
		var target = PropertyFilter.Target.valueOf(e.getAttribute("target").toUpperCase(Locale.ROOT));
		String name = e.getAttribute("property");
		String key = (target == PropertyFilter.Target.EDGE ? "edge." : "node.") + name;
		var type = schema.getProperties().get(key);
		if(type == null || !e.hasAttribute("value")){
			throw new IllegalArgumentException("Declare " + key + " in the schema and specify a filter value.");
		}
		String value = e.getAttribute("value");
		Object literal = switch(type){
			case STRING -> value;
			case NUMBER -> {
				if(!value.matches("[+-]?[0-9]+(?:\\.[0-9]+)?")){
					throw new IllegalArgumentException("Expected a numeric filter value for " + key);
				}
				yield new BigDecimal(value);
			}
			case BOOLEAN -> {
				if(!value.equals("true") && !value.equals("false")){
					throw new IllegalArgumentException("Expected true or false for " + key);
				}
				yield Boolean.valueOf(value);
			}
		};
		return new PropertyFilter(target, name, e.getAttribute("operator"), literal);
	}

	/** Sample once per query. Retrying an incompatible CPQ must not change the requested features. */
	Request sample(){
		var random = Util.getRandom();
		boolean distance = random.nextDouble() < shortest;
		Boolean multi = repeatedPattern == null ? null : random.nextDouble() < repeatedPattern;
		return new Request(bounds, distance, multi, joined && Boolean.TRUE.equals(multi),
			random.nextDouble() < filterProbability ? Optional.of(filter) : Optional.empty());
	}

	record Request(RepetitionBounds bounds, boolean shortest, Boolean multiEdge, boolean joined, Optional<PropertyFilter> filter){
		/** Return empty for an identity-only query or one without the requested kind of step. */
		Optional<Query> apply(Query query){
			if(bounds == null && !shortest && !Boolean.TRUE.equals(multiEdge) && filter.isEmpty()){
				return Optional.of(query);
			}
			var parts = query.getBody().getConjuncts();
			for(int i = 0; i < parts.size(); i++){
				var part = (ConjunctCPQ)parts.get(i);
				var graph = part.getCPQ().toQueryGraph();
				if(graph.getSourceVertex().equals(graph.getTargetVertex()) ||
					(multiEdge != null && multiEdge != (graph.getEdgeCount() > 1)) ||
					// A connected graph with a cycle has at least one constraint outside the endpoint path.
					(joined && graph.getEdgeCount() < graph.getVertexCount())){
					continue;
				}
				var interval = bounds;
				if(interval == null){
					interval = shortest || Boolean.TRUE.equals(multiEdge) || part.hasStar()
						? new RepetitionBounds(0, null) : new RepetitionBounds(1, 1);
				}
				var selection = shortest ? PathSelection.ANY_SHORTEST : PathSelection.REACHABLE;
				return Optional.of(new Query(query.getBody(), query.getVariables(),
					new NavigationConstraints(i, interval, selection, filter)));
			}
			return Optional.empty();
		}
	}
}
