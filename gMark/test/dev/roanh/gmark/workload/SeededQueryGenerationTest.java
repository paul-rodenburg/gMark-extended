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
package dev.roanh.gmark.workload;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.roanh.gmark.gen.workload.ConfigParser;
import dev.roanh.gmark.gen.workload.QueryGenerator;
import dev.roanh.gmark.gen.workload.Workload;
import dev.roanh.gmark.output.ConcreteSyntax;
import dev.roanh.gmark.util.Util;

class SeededQueryGenerationTest{

	@Test
	void reproducesAllExportFormatsForIndependentlyLoadedWorkloads() throws Exception{
		var configPath = Path.of("client/resources/example.xml");
		var first = ConfigParser.parse(configPath);
		var second = ConfigParser.parse(configPath);
		for(Workload workload : first.getWorkloads()){
			if(workload.getType().supportsGeneration()){
				var original = export(workload, -42);
				Util.getRandom().nextLong();
				var repeated = export(second.getWorkloadByID(workload.getID()), -42);
				assertEquals(original, repeated, workload.getType().getName());
			}
		}

		var cpq = first.getWorkloadByID(0);
		assertNotEquals(export(cpq, 42), export(cpq, 43));
	}

	private static List<List<String>> export(Workload workload, long seed) throws Exception{
		var random = Util.getRandom();
		var queries = QueryGenerator.generateSeededQueries(workload, seed, null);
		assertSame(random, Util.getRandom());
		assertEquals(workload.getSize(), queries.size());
		return Arrays.stream(ConcreteSyntax.values()).filter(syntax->syntax.supports(queries)).map(syntax->
			queries.getQueries().stream().map(syntax::convert).toList()).toList();
	}
}
