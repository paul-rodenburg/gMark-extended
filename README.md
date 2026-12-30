# gMark [![](https://img.shields.io/github/release/RoanH/gMark.svg)](https://github.com/RoanH/gMark/releases)
gMark is a domain- and query language-independent query workload generator, as well as a general utility library for working with the CPQ (conjunctive path query), RPQ (regular path query), and CQ (conjunctive query) query languages. gMark also includes a complete query evaluation pipeline for the CPQ and RPQ query languages. This project was originally started as a rewrite of the original version of gMark available on GitHub at [gbagan/gmark](https://github.com/gbagan/gmark), with as goal to make gMark easier to extend and better documented. However, presently the focus of the project has shifted primarily towards query languages, notably CPQ. Graph generation is currently out of scope for this project, though full feature parity for query generation is still planned. Presently, most of the features available for RPQs in the original version of gMark are available for CPQs in this version, with the exception of some output formats. However, the utilities available within gMark for working with query languages in general are much more extensive than those available in the original version of gMark. In addition, this version of gMark also has a highly optimised evaluation pipeline for CPQ and RPQ queries.

## Documentation & Research
The current state of the repository is the result of several research projects, each of these research items can be consulted for more information on a specific component in gMark:

- [Indexing Conjunctive Path Queries for Accelerated Query Evaluation](https://thesis.roanh.dev/), this is my master's thesis on constructing a CPQ-native Graph Database Index. This document currently contains the most extensive and detailed write-up of how CPQs are structured, and contains the specification for the algorithms in gMark for CPQ Query Graph Computation, Query Homomorphism testing, CPQ Core Computation, and [various other utility algorithms](https://github.com/RoanH/gMark/releases/tag/v1.2). The reference implementation for the CPQ-native Index itself can be found at [RoanH/CPQ-native-index](https://github.com/RoanH/CPQ-native-index).
- [Graph Database & Query Evaluation Terminology](https://research.roanh.dev/Graph%20Database%20&%20Query%20Evaluation%20Terminology%20v1.3.pdf), this report focuses on bridging the gap between query languages and query evaluation. All of the database operations implemented in gMark are described in detail in this report, as well as the construction of RPQ and CPQ queries, and AST creation. More detailed information on this topic can be found in the [Querying Graphs](https://perso.liris.cnrs.fr/angela.bonifati/pubs/book-Bonifati-et-al-18.pdf) and [Database System Concepts](https://www.db-book.com/) books.
- [Recognising Conjunctive Path Queries](https://research.roanh.dev/Recognising%20Conjunctive%20Path%20Queries%20v1.0.pdf), this reports contains the theory behind the algorithm used to parse arbitrary graphs into CPQs.
- [CPQ Keys: a survey of graph canonization algorithms](https://research.roanh.dev/cpqkeys/CPQ%20Keys%20v1.1.pdf), the main purpose of this literature survey was to find suitable algorithms to use for CPQ core canonization. Within gMark the CPQ API was implemented for this purpose, including CPQ parsing, the initial Query Graph construction, and random CPQ generation. More details about the project can be found on its [site](https://cpqkeys.roanh.dev/) and in its repository at [RoanH/CPQKeys](https://github.com/RoanH/CPQKeys).
- [Conjunctive Path Query Generation for Benchmarking](https://research.roanh.dev/Conjunctive%20Path%20Query%20Generation%20for%20Benchmarking%20v2.8.pdf), this report was the original motivation for this gMark rewrite and contains details on the CPQ workload generation algorithms and data structures. The current GUI for gMark was also written primarily with the use case in this report in mind.
- [gMark: Schema-Driven Generation of Graphs and Queries](https://arxiv.org/abs/1511.08386), this is the paper for the original version of gMark which details the motivation behind all the original design choices.
- [Language-aware Indexing for Conjunctive Path Queries](https://arxiv.org/abs/2003.03079), this is the first paper that introduced the CPQ query language under its current name.

The javadoc documentation for this repository can be found at: [gmark.docs.roanh.dev](https://gmark.docs.roanh.dev/)

## Getting started with gMark
To support a wide variety of of use cases gMark is a available in a number of different formats. 

- [As a standalone executable with both a graphical and command line interface](#executable-download)
- [As a docker image](#docker-image-)
- [As a maven artifact](#maven-artifact-)

### Command line usage
gMark can be used from the command line to either evaluate queries on a database graph, or to generate a workload of queries.

#### Evaluating Queries
When using gMark on the command line to evaluate queries the following arguments are supported.

```
usage: gmark evaluate [-f] [-g <data>] [-h] [-l <query language>] [-o <file>] [-q <query>] [-s
       <source>] [-t <target>] [-w <path>]
 -f,--force                       Overwrite the output file if present.
 -g,--graph <data>                A database .edge file, or a CSV graph directory for GQL and SQL/PGQ.
 -h,--help                        Prints this help text.
 -l,--language <query language>   The query language for the queries to execute (cpq, rpq, gql or pgq).
 -o,--output <file>               The file to write the query output to.
 -q,--query <query>               The query to evaluate.
 -s,--source <source>             Optionally the bound source node for the query.
 -t,--target <target>             Optionally the bound target node for the query.
 -w,--workload <path>             A workload file with one query per line, or an exported
                                  GQL or SQL/PGQ folder.
```

The evaluator is intended to be used with either a single query to evaluate (`-s`/`-q`/`-t`) or with a complete workload of queries (`-w`). For CPQ and RPQ, the database graph is expected to be provided in a simple text based graph format with on the first line the number of vertices, edges and labels, and a single edge definition following the `source target label` format on the remaining lines. CPQ and RPQ workload files contain one query per line following the `source,query,target` format, if the source/target is not bound `*` can be provided instead. Finally, note that vertices and labels are represented by integers. Various example graphs and query workloads can be found in the [workload](gMark/test/workload) folder.

For example, a single CPQ query can be evaluated using:

```sh
gmark evaluate -l cpq -s 56 -q "a ◦ b" -t 5 -g ./graph.edge -o out.txt
```

Alternatively, an entire workload of queries can be evaluated using:

```sh
gmark evaluate -l cpq -w ./queries.cpq -g ./graph.edge -o out.txt
```

Note that only limited query evaluation output is written to the console, in particular, the result paths are only written to the provided output file if any.

##### Graph Query Language (GQL)

Select **GQL** in the desktop Query Evaluation tab after loading an `.edge` file, or run:

```sh
gmark evaluate -l gql -g gMark/client/resources/example.edge \
  -q 'MATCH (a)-[:L0]->(b) RETURN DISTINCT a.id AS source, b.id AS target'
```

The desktop displays the returned columns and rows. The CLI prints them to the console by default, and `-o` writes them to a file. Use `-w` for a workload with one complete GQL statement per line.

In an `.edge` graph, nodes have a numeric `id` and no labels. Edge label 0 can be matched as `L0` or `0`. Edges expose `id`, `source`, `target`, and `label`. The loader treats identical source-target-label triples as one edge.

##### SQL Property Graph Queries (SQL/PGQ)

Select **PGQ** in the desktop Query Evaluation tab after loading an `.edge` file, or run:

```sh
gmark evaluate -l pgq -g gMark/client/resources/example.edge \
  -q 'SELECT DISTINCT * FROM GRAPH_TABLE (gmark MATCH (a)-[:L0]->(b) COLUMNS (a.id AS source, b.id AS target))'
```

SQL/PGQ uses `SELECT [DISTINCT] * FROM GRAPH_TABLE (gmark MATCH ... COLUMNS (...))` with the same matching and projection features as GQL. The loaded graph is named `gmark`. Use `-w` for one complete statement per line or `-o` to save the results.

##### Navigation and property filters

Both languages support comma-separated patterns joined on shared variables. A global `WHERE` or an inline node or edge `WHERE` accepts property comparisons, `IS [NOT] NULL`, and conditions joined by `AND`.

```gql
MATCH (a)-[:L0]->{1,4}(b), (b)-[:L1]->(c)
WHERE a.id = 0 AND c.id <> a.id
RETURN DISTINCT b.id, c.id
```

Quantify a single anonymous edge with `*`, `+`, `?`, `{n}`, `{min,max}`, or `{min,}`. Repetition matches walks, which may revisit nodes and edges. For reachability, use `DISTINCT` to return endpoint results. Use `p = ANY SHORTEST` and `PATH_LENGTH(p)` for the minimum number of edges within the specified bounds for each matching endpoint pair.

```gql
MATCH p = ANY SHORTEST (a)-[:L0]->+(b)
WHERE a.id = 0 AND b.id = 5
RETURN PATH_LENGTH(p) AS hops
```

gMark also supports repeating a conjunctive motif. The first inner pattern names the motif's entry and exit, and subsequent inner patterns can constrain that step. Inner variables are local to the motif. Bounds count motif repetitions. `PATH_LENGTH` counts the edges followed by the first inner pattern, so a motif that follows two edges adds two per repetition. The other inner patterns add nothing.

```gql
MATCH (a:Account) ((x)-[e:transfer]->(y),
      (x)-[:uses]->(device)<-[:uses]-(y) WHERE e.cents >= 100) {1,4} (b:Account)
WHERE a.id = 'acct-1'
RETURN DISTINCT b.id
```

These are read-only local query subsets. The repeated conjunctive motif uses gMark syntax. Path quantifiers apply to one standalone edge or a standalone motif. Graph updates, general SQL clauses, and returning entire shortest paths are outside the current scope.

##### CSV property graphs

In the desktop Query Evaluation tab, select **Load Database Graph** and open `nodes.csv`. In the CLI, pass its directory or the file itself to `-g`. Put `edges.csv` in the same directory.

- `nodes.csv` requires `id`.
- `edges.csv` requires `id`, `source`, and `target`. It also accepts `src` and `dst` as endpoint column names.
- Both files accept a label column named `label` or `kind`. Extra columns become properties. Numeric and boolean values are inferred, empty fields are missing, and a `:string` suffix on a column name forces text. Identifiers remain strings and parallel edges keep their distinct IDs.

For example, the following inputs define one labeled edge between accounts.

```csv
id,kind
acct-1,Account
acct-2,Account
```

```csv
id,src,dst,kind,cents
transfer-1,acct-1,acct-2,transfer,500
```

#### Benchmark configurations

Open the **Benchmark** tab, choose **Load Benchmark**, and select the [example benchmark JSON](gMark/client/resources/example-benchmark.json). Select a query variant to see its statement. The tab validates and previews the manifest. Timing runs will use these settings once a benchmark runner is added.

A benchmark JSON is a reusable recipe for one dataset and a specific set of queries. Keep the graph data in its original files. The manifest references those files and groups equivalent query variants so they can be compared under the same settings. The existing workload XML continues to define how gMark generates queries.

| Field | Contents |
| --- | --- |
| `schemaVersion` | Required. Currently `1`. |
| `name`, `description` | A required display name and an optional description. |
| `dataset` | `format` is `edge` or `csv`. `path` points to the graph file or the folder containing `nodes.csv` and `edges.csv`. Relative paths are resolved from the JSON file's directory. |
| `runs` | Optional. `warmups` defaults to 1 and can be zero. `iterations` defaults to 5 and must be positive. These counts apply to each variant. |
| `queries` | One or more cases. Each has a unique `id`, a `family` such as `shortest-path`, and a `variants` object mapping languages to query statements. |

Use `gql` or `pgq` for either dataset format. An `edge` dataset also accepts `cpq` and `rpq`. Include only the language variants available for a case. The loader checks the statements against gMark's parsers. It checks that the dataset files are readable, with graph parsing deferred until evaluation.

#### Workload Generation
When using gMark on the command line for workload generation the following arguments are supported:

```
usage: gmark workload [-c <file>] [-f] [-h] [-o <folder>] [-s <syntax>] [--seed <integer>]
 -c,--config <file>     The workload and graph configuration file.
 -f,--force             Overwrite existing files if present.
 -h,--help              Prints this help text.
 -o,--output <folder>   The folder to write the generated output to.
 -s,--syntax <syntax>   The concrete syntax(es) to output (sql, formal, xml, gql, or sql-pgq).
    --seed <integer>    The seed for reproducible query generation.
```

For example, export one workload in SQL, GQL, and SQL/PGQ:

```sh
gmark workload -c config.xml -o ./output -s sql gql sql-pgq
```

Add `--seed 42` to reproduce the queries in each workload with the same configuration and gMark version. The CLI starts each workload with that seed, so a workload generated on its own produces the same queries. In **Query Generation**, use **Set Seed** to enter a signed 64-bit integer and **Clear Seed** to return to random generation. The results show the seed used for that run.

Generated CPQ workloads export to the `gql` and `sql-pgq` subfolders. In the desktop app, **Save Workload** includes both formats. Run exported queries on the corresponding gMark `.edge` graph. Boolean queries return one row with `matched = true` when the pattern exists, or zero rows otherwise.

```sh
gmark evaluate -l gql -g ./graph.edge -w ./output/workload-0/gql
gmark evaluate -l pgq -g ./graph.edge -w ./output/workload-0/sql-pgq
```

An example configuration XML file can be found both [in this repository](gMark/client/resources/example.xml) and in the graphical interface of the standalone executable. The example RPQ workload configuration files included in the original gMark repository are also compatible and can be found [in the use-cases folder](https://github.com/gbagan/gmark/tree/master/use-cases).

Load the example XML in **Query Generation**, then click **Generate queries** on **GQL Workload 2** for `MATCH ... RETURN` statements or on **SQL/PGQ Workload 3** for `GRAPH_TABLE` statements. **Save generated workload** writes these formats under `gql` and `sql-pgq`. The CLI writes GQL for `type="gql"` and SQL/PGQ for `type="pgq"` by default.

Both workload types use the shared schema-based pattern generator. Optional `<diameter max="4"/>` and `<recursion max="2"/>` elements under `<size>` control conjunct construction and default to those values. Generated queries use numeric labels such as `L0` for `.edge` data, and SQL/PGQ statements refer to the local graph as `gmark`. Unbounded repetitions are exported with `ANY SHORTEST`, because GQL and SQL/PGQ require a path selection there. A repeated motif with joined constraints uses gMark syntax.

#### Generating navigation queries

Open or drop [example.xml](gMark/client/resources/example.xml) in **Query Generation**. Choose **GQL Workload 4** or **SQL/PGQ Workload 5**, set seed `42`, and generate. These workloads use identical settings. Each chooses one eligible condition per query, skipping identity relations. The other conditions keep their original multiplicity. Omit `navigation` for the original CPQ-based generation.

```xml
<navigation>
    <repetition min="1" max="4"/>
    <shortest probability="0.5"/>
    <repeatedPattern probability="0.5"/>
    <propertyFilter probability="0.75" target="target" property="id" operator="&gt;=" value="3"/>
</navigation>
```

- Bounds count applications of the entire selected condition. Use `max="*"` for no upper bound. Without explicit bounds, shortest and repeated multi-edge steps default to zero or more. A filter alone preserves the original multiplicity.
- `shortest` adds `ANY SHORTEST` and a distance column for the selected condition. The configured arity counts projected vertex variables. A distance can therefore add one extra column. It counts edges, not steps.
- `repeatedPattern` chooses between a multi-edge step and a single edge. Add `kind="joined"` to require an additional joined constraint in the multi-edge case. If the element is omitted, either size is eligible. Sampling retries incompatible CPQs and reports an error if no compatible step is found within the retry limit.
- Each probability is an independent draw per query. A present option defaults to probability 1. Set all three to 1 to exercise the combined features on every query.
- A filter checks each step's `source` or `target` vertex, or its first traversed `edge`. Declare the property in `<schema>`, for example `<property owner="node" name="id" type="number"/>`. Supported owners are `node` and `edge`, with types `number`, `string` and `boolean`. The graph must supply the actual values. A zero-step match traverses no edges and bypasses the step filter.
- The UI saves both graph formats, formal text and XML. Plain SQL export is skipped for workloads containing navigation constraints. Repeated groups with joined constraints use gMark-specific syntax.


### Executable download
gMark is available as a standalone portable executable that has both a graphical interface and a command line interface. The graphical interface will only be launched when no command line arguments are passed. This version of gMark requires Java 25 or higher to run.
   
- [Windows executable download](https://github.com/RoanH/gMark/releases/download/v2.2/gMark-v2.2.exe)    
- [Runnable Java archive (JAR) download](https://github.com/RoanH/gMark/releases/download/v2.2/gMark-v2.2.jar)

All releases: [releases](https://github.com/RoanH/gMark/releases)    
GitHub repository: [RoanH/gMark](https://github.com/RoanH/gMark)

#### Command line usage of the standalone executable
The following commands show how to generate a workload of queries in SQL format using the standalone executable. Note that more detailed command line usage instructions are given in [command line usage](#command-line-usage). 

##### Windows executable
```bat
./gMark.exe workload -c config.xml -o ./output -s sql
```

##### Runnable Java archive
```sh
java -jar gMark.jar workload -c config.xml -o ./output -s sql
```

### Docker image [![](https://img.shields.io/docker/v/roanh/gmark?sort=semver)](https://hub.docker.com/r/roanh/gmark)
gMark is available as a [docker image](https://hub.docker.com/r/roanh/gmark) on Docker Hub. This means that you can obtain the image using the following command:

```sh
docker pull roanh/gmark:latest
```

Using the image then works much the same as the regular [command line](#command-line-usage) version of gMark. For example, we can generate the example workload of queries in SQL format using the following command:

```sh
docker run --rm -v "$PWD/data:/data" roanh/gmark:latest workload -c /data/config.xml -o /data/queries -s sql
```

Note that we mount a local folder called `data` into the container to pass our configuration file and to retrieve the generated queries.

### Maven artifact [![Maven Central](https://img.shields.io/maven-central/v/dev.roanh.gmark/gmark)](https://mvnrepository.com/artifact/dev.roanh.gmark/gmark)
gMark is available on Maven central as [an artifact](https://mvnrepository.com/artifact/dev.roanh.gmark/gmark) so it can be included directly in another Java project using Gradle or Maven. This way it becomes possible to directly use all the implemented constructs and utilities. A hosted version of the javadoc for gMark can be found at [gmark.docs.roanh.dev](https://gmark.docs.roanh.dev/).

##### Gradle 
```groovy
repositories{
	mavenCentral()
}

dependencies{
	implementation 'dev.roanh.gmark:gmark:2.2'
}
```

##### Maven
```xml
<dependency>
	<groupId>dev.roanh.gmark</groupId>
	<artifactId>gmark</artifactId>
	<version>2.2</version>
</dependency>
```

## Query Language API
Most of the query language API is accessible directly via the [CPQ](https://gmark.docs.roanh.dev/dev/roanh/gmark/lang/cpq/CPQ.html), [RPQ](https://gmark.docs.roanh.dev/dev/roanh/gmark/lang/rpq/RPQ.html), and [CQ](https://gmark.docs.roanh.dev/dev/roanh/gmark/lang/cq/CQ.html) classes. For example, queries can be constructed using:

```java
Predicate a = new Predicate(0, "a");

CPQ query = CPQ.parse("a ∩ a");
CPQ query = CPQ.intersect(a, a);
CPQ query = CPQ.generateRandomCPQ(4, 1);
CPQ query = CPQ.parse(graph, source, target);
CPQ query = CPQ.parse(ast);

RPQ query = RPQ.parse("a ◦ a");
RPQ query = RPQ.disjunct(RPQ.concat(a, a), a);
RPQ query = RPQ.generateRandomRPQ(4, 1);
RPQ query = RPQ.parse(ast);

CQ query = CQ.parse("(f1, f2) ← one(b1, f2), zero(f1, b1)");
CQ query = CPQ.parse("a ∩ a").toCQ();
CQ query = CQ.parse(ast);
CQ query = CQ.empty();
query.addAtom(
	query.addFreeVariable("f1"),
	a,
	query.addBoundVariable("b1")
);
```

For CPQs query graphs and cores can be constructed using:

```java
CPQ query = ...;

QueryGraphCPQ graph = query.toQueryGraph();
QueryGraphCPQ core = query.toQueryGraph().computeCore();
QueryGraphCPQ core = query.computeCore();
```

For CQs query graphs can be constructed using:

```java
CQ query = ...;

QueryGraphCQ graph = query.toQueryGraph();
```

Other notable utilities for CPQ, RPQ, and CQ are:

```java
CPQ query = ...;
QueryGraphCPQ graph = ...;

String sql = query.toSQL();
String formal = query.toFormalSyntax();
QueryTree ast = query.toAbstractSyntaxTree();
CPQ querySyntax = graph.toCPQ();
```

Note that since CPQs, RPQs, and CQs can also be constructed from an AST, this can sometimes be used to convert between query languages:

```java
RPQ rpq = RPQ.parse("a ◦ a");
CPQ cpq = CPQ.parse(rpq.toAbstractSyntaxTree());
CQ cq = cpq.toCQ();
```

All more general utilities can be found under the `dev.roanh.gmark.util` package.

## Development of gMark
This repository contain an [Eclipse](https://www.eclipse.org/) & [Gradle](https://gradle.org/) project. Development work can be done using the Eclipse IDE or using any other Gradle compatible IDE. Unit testing is employed to test core functionality, CI will also check for regressions using these tests. A hosted version of the javadoc for gMark can be found at [gmark.docs.roanh.dev](https://gmark.docs.roanh.dev/). Compiling the runnable Java archive (JAR) release of gMark using Gradle can be done using the following command in the `gMark` directory:

```sh
./gradlew client:shadowJar
```

After which the generated JAR can be found in the `build/libs` directory. On windows `./gradlew.bat` should be used instead of `./gradlew`.

## History
Project development started: 25th of September, 2021.
