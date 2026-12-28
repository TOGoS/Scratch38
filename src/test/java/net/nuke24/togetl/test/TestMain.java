package net.nuke24.togetl.test;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.io.StringWriter;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function; // Until/unless we decide to use TS34P10 functions instead!

import net.nuke24.togetl.Namespaces;
import net.nuke24.togetl.cli.ImportCommand;
import net.nuke24.togetl.cli.VocabCommand;
import net.nuke24.togetl.dialect.Dialect;
import net.nuke24.togetl.dialect.Format;
import net.nuke24.togetl.dialect.FormatAndDialect;
import net.nuke24.togetl.dialect.TEFDialect;
import net.nuke24.togetl.dialect.TEFDocumentSink;
import net.nuke24.togetl.etl.ImportReport;
import net.nuke24.togetl.etl.ReportParseException;
import net.nuke24.togetl.etl.DocumentImport;
import net.nuke24.togetl.etl.BlobInfo;
import net.nuke24.togetl.hash.Base32;
import net.nuke24.togetl.hash.BitprintDigest;
import net.nuke24.togetl.hash.SHA1Scheme;
import net.nuke24.togetl.hash.BitprintScheme;
import net.nuke24.togetl.hash.Tiger;
import net.nuke24.togetl.hash.TigerTree;
import net.nuke24.togetl.ident.Identifiers;
import net.nuke24.togetl.mapping.MappingTable;
import net.nuke24.togetl.mapping.MappingTEFDialect;
import net.nuke24.togetl.mapping.ReflistesqueInterpreter;
import net.nuke24.togetl.mapping.ReflistesqueNode;
import net.nuke24.togetl.mapping.ReflistesqueParser;
import net.nuke24.togetl.org.OrgDiagnostic;
import net.nuke24.togetl.org.OrgDocument;
import net.nuke24.togetl.org.OrgHeading;
import net.nuke24.togetl.org.OrgParser;
import net.nuke24.togetl.org.OrgTable;
import net.nuke24.togetl.org.OrgTableRow;
import net.nuke24.togetl.rdf.BlankNode;
import net.nuke24.togetl.rdf.IRI;
import net.nuke24.togetl.rdf.Literal;
import net.nuke24.togetl.SourcePosition;
import net.nuke24.togetl.rdf.Statement;
import net.nuke24.togetl.rdf.StatementConsumer;
import net.nuke24.togetl.tef.TEFComment;
import net.nuke24.togetl.tef.TEFDirective;
import net.nuke24.togetl.tef.TEFDocument;
import net.nuke24.togetl.tef.TEFEntry;
import net.nuke24.togetl.tef.TEFHeader;
import net.nuke24.togetl.tef.TEFReadException;
import net.nuke24.togetl.tef.TEFReader;
import net.nuke24.togetl.tef.TEFSink;
import net.nuke24.togetl.togetltsv.AliasTable;
import net.nuke24.togetl.togetltsv.TOGETLTSVReader;
import net.nuke24.togetl.togetltsv.TOGETLTSVWriter;
import net.nuke24.togetl.util.MultiSink;
import net.nuke24.togetl.util.LineChunker;
import net.nuke24.togetl.util.Sink;
import net.nuke24.togetl.util.PercentCoder;
import net.nuke24.togetl.vocab.Vocabulary;
import net.nuke24.togetl.vocab.VocabularyLoader;
import net.nuke24.togetl.vocab.VocabularyReport;

// TODO: Store test inputs in the repo instead of
// writing a bunch of temp files every run.
// Alternatively, use in-memory virtual files.

/**
 * Minimal test runner. Keeps the build dependency-free.
 */
public final class TestMain {
	private static final String DOC = "tag:nuke24.net,2026-11:togetl:document:abc";
	private static final String PART = "tag:nuke24.net,2026-11:togetl:part:p1310";
	private static final String TOGETL = "tag:nuke24.net,2026-11:togetl:";
	private static final String RDF = "http://www.w3.org/1999/02/22-rdf-syntax-ns#";
	private static final String XSD = "http://www.w3.org/2001/XMLSchema#";
			
	private static int failures = 0;
	private static int passed = 0;
	private static int skipped = 0;
	/**
	 * Categories that run. "core" is always on; the others are opt-in with
	 * --include=file-tests,memory-tests, because they touch the file system or
	 * take a while.
	 */
	private static final Set<String> enabledCategories = new HashSet<String>(
			Collections.singletonList("core"));
			
	private interface Check {
		void run() throws Exception;
	}
	
	private TestMain() {
	}
	
	public static void main(String[] args) {
		for (String arg : args) {
			if (arg.startsWith("--include=")) {
				for (String category : arg.substring("--include=".length()).split(",")) {
					enabledCategories.add(category.trim());
				}
			} else {
				System.err.println("Usage: TestMain [--include=file-tests,memory-tests]");
				System.exit(2);
			}
		}
		run("percent coder", TestMain::testPercentCoder);
		run("locations", TestMain::testLocations);
		run("aliases", TestMain::testAliases);
		run("writer/reader round trip", TestMain::testRoundTrip);
		run("stream concatenation", TestMain::testConcatenation);
		run("deterministic output", TestMain::testDeterminism);
		run("hand-written stream", TestMain::testHandWrittenStream);
		run("tef basic entry", TestMain::testTefBasicEntry);
		run("tef headers and continuations", TestMain::testTefHeadersAndContinuations);
		run("tef content boundaries", TestMain::testTefContentBoundaries);
		run("tef equals escape", TestMain::testTefEqualsEscape);
		run("tef escaped header equals", TestMain::testTefEscapedHeaderEquals);
		run("tef comments and directives", TestMain::testTefCommentsAndDirectives);
		run("tef orphan continuation", TestMain::testTefOrphanContinuation);
		run("tef header without colon", TestMain::testTefHeaderWithoutColon);
		run("tef tight header", TestMain::testTefTightHeader);
		run("tef byte order mark", TestMain::testTefByteOrderMark);
		run("tef invalid utf-8", TestMain::testTefInvalidUtf8);
		run("tef spans", TestMain::testTefSpans);
		run("tef crlf", TestMain::testTefCrLf);
		run("tef streamed input", TestMain::testTefStreamedInput);
		run("tef utf-8 split across blocks", TestMain::testTefUtf8SplitAcrossBlocks);
		run("tef invalid utf-8 split across blocks", TestMain::testTefInvalidUtf8SplitAcrossBlocks);
		run("tef entries arrive before end of input", TestMain::testTefEntriesArriveBeforeEnd);
		run("tef file-level headers", TestMain::testTefFileLevelHeaders);
		run("rdf exporter", TestMain::testRDFExporter);
		run("mapping org dialect", TestMain::testMappingOrgDialect);
		run("TOGProjectOrg ingestion", TestMain::testTogProjectOrg);
		run("org subject typing", TestMain::testOrgSubjectTypes);
		run("interpretation resolution", TestMain::testInterpretationResolution);
		run("manifest reader", TestMain::testManifestReader);
		run("manifest dialects", TestMain::testManifestDialects);
		run("individual naming", TestMain::testIndividualNamingInvariant);
		run("source registry", TestMain::testSourceRegistry);
		run("asWritten notes", TestMain::testAsWrittenNotes);
		run("mapping table guards", TestMain::testMappingTableGuards);
		run("dialect uris", TestMain::testDialectUris);
		run("blob info", TestMain::testBlobInfo);
		run("line chunker", TestMain::testLineChunker);
		run("strong format signal", TestMain::testStrongFormatSignals);
		run("format head window", TestMain::testFormatHeadWindow);
		run("multi sink order", TestMain::testMultiSinkOrder);
		run("reflistesque tokenizer", TestMain::testReflistesqueTokenizer);
		run("reflistesque interpreter", TestMain::testReflistesqueInterpreter);
		run("identifiers", TestMain::testIdentifiers);
		run("hash known answers", TestMain::testHashKnownAnswers);
		run("unmapped reporting and provenance", TestMain::testUnmappedReporting);
		run("dialect statements round trip", TestMain::testMappingDialectRoundTrip);
		run("parts mapping", TestMain::testPartsMapping);
		run("bintypes mapping", TestMain::testBintypesMapping);
		run("bintypes similar-to", TestMain::testBintypesSimilarToNoInherit);
		run("projects mapping", TestMain::testProjectsMapping);
		run("orders mapping", TestMain::testOrdersMapping);
		run("staineditems mapping", TestMain::testStaineditemsMapping);
		run("plants mapping", TestMain::testPlantsMapping);
		run("entry content types", TestMain::testEntryContentTypes);
		run("parts conflicts and duplicates", TestMain::testPartsConflicts);
		run("parts reference annotations", TestMain::testPartsReferenceAnnotations);
		run("import report tsv", TestMain::testImportReportTsv);
		run("namespaces mapping", TestMain::testNamespacesMapping);
		run("vocabulary report", TestMain::testVocabularyReport);
		run("namespace catalog", TestMain::testNamespaceCatalog);
		run("vocab command", TestMain::testVocabCommand);
		run("org parser", TestMain::testOrgParser);
		run("org heading metadata", TestMain::testOrgHeadingMetadata);
		run("org directives and tables", TestMain::testOrgDirectivesAndTables);
		run("org recovery", TestMain::testOrgRecovery);
		run("org affiliated keywords", TestMain::testOrgAffiliatedKeywords);
		run("org property drawers", TestMain::testOrgPropertyDrawers);
		run("org line endings and cells", TestMain::testOrgLineEndingsAndCells);
		run("org chunked input", TestMain::testOrgChunkedInput);
		run("org keywords and duplicates", TestMain::testOrgKeywordsAndDuplicates);
		run("org table separator and input rules", TestMain::testOrgTableSeparatorAndInputRules);
		run("import command", TestMain::testImportCommand);
		
		run("file-tests", "import leaves no output on syntax error", TestMain::testImportNoOutputOnError);
		run("file-tests", "import syntax error exits 2", TestMain::testImportSyntaxErrorExitCode2);
		run("file-tests", "import warning keeps exit 0", TestMain::testImportWarningDoesNotChangeExitCode);
		run("file-tests", "import positional inputs", TestMain::testImportPositionalInputs);
		run("file-tests", "import --source-uri single input only", TestMain::testImportSourceUriSingleInputOnly);
		run("file-tests", "import continues past fatal file", TestMain::testImportContinuesPastFatalFile);
		run("file-tests", "import source identity", TestMain::testImportSourceIdentity);
		run("file-tests", "import rejects --tolerance", TestMain::testImportRejectsTolerance);
		run("file-tests", "import writes provenance", TestMain::testImportWritesProvenance);
		run("file-tests", "import from stdin", TestMain::testImportFromStdin);
		run("file-tests", "import derives bitprint source", TestMain::testImportDerivesBitprint);
		run("file-tests", "import derives sha1 source", TestMain::testImportDerivesSha1);
		run("file-tests", "import rejects mismatched bitprint", TestMain::testImportRejectsMismatchedBitprint);
		run("file-tests", "import rejects bad source options", TestMain::testImportRejectsBadSourceOptions);
		run("file-tests", "import --report=- to stderr", TestMain::testImportReportToStderr);
		
		run("memory-tests", "import streams in a small heap", TestMain::testImportStreamsInSmallHeap);
		
		System.out.println();
		if (failures > 0) {
			System.out.println(failures + " test(s) failed, " + passed + " passed, " + skipped + " skipped");
			System.exit(1);
		}
		System.out.println(passed + " test(s) passed, " + skipped + " skipped");
	}
	
	private static void run(String name, Check check) {
		run("core", name, check);
	}
	
	private static void run(String category, String name, Check check) {
		if (!enabledCategories.contains(category)) {
			skipped++;
			System.out.println("skip " + name + " (needs --include=" + category + ")");
			return;
		}
		try {
			check.run();
			passed++;
			System.out.println("ok   " + name);
		} catch (Throwable t) {
			failures++;
			System.out.println("FAIL " + name);
			t.printStackTrace(System.out);
		}
	}
	
	private static void testPercentCoder() {
		assertEquals("Bob%20Hope", PercentCoder.encode("Bob Hope"), "space encoding");
		assertEquals("a%2Cb%7Cc%25d%23e", PercentCoder.encode("a,b|c%d#e"), "reserved characters");
		String value = "line1\nline2 \u00e9 \ud83d\ude00";
		assertEquals(value, PercentCoder.decode(PercentCoder.encode(value)), "unicode round trip");
		assertEquals("data:,Bob%20Hope", Literal.of("Bob Hope").getDataUri(), "literal data URI");
		assertEquals(
				"data:text/org,Bob%20Hope",
				Literal.of("Bob Hope", null, "text/org").getDataUri(),
				"literal data URI with media type");
	}
	
	private static void testLocations() {
		assertEquals("l0c0", SourcePosition.atOffset(0, 0).toString(), "zero-based position");
		assertEquals("l0c0...l1c2", SourcePosition.spanOffsets(0, 0, 1, 2).toString(), "line span");
		assertEquals("-", SourcePosition.none().toString(), "none position");
		assertEquals(SourcePosition.atOffset(0, 0), SourcePosition.parse("l0c0"), "zero-based parse");
		assertEquals(SourcePosition.atOffset(1, 2), SourcePosition.parse("L2C3"), "one-based parse");
		assertEquals("b42...b99", SourcePosition.byteSpan(42, 99).toString(), "byte span");
		assertEquals(SourcePosition.byteSpan(42, 99), SourcePosition.parse("b42...b99"), "byte span parse");
	}
	
	private static void testAliases() {
		AliasTable aliases = Namespaces.newAliasTable();
		assertEquals(RDF + "type", aliases.expand("rdf:type"), "expand default alias");
		assertEquals("rdf:type", aliases.compress(RDF + "type"), "compress default alias");
		assertEquals(RDF, aliases.expand("rdf:"), "expand namespace alias");
		
		aliases.define("title", aliases.expand("dcterms:title"));
		assertEquals("http://purl.org/dc/terms/title", aliases.expand("title"), "alias in terms of alias");
		assertEquals("title", aliases.compress("http://purl.org/dc/terms/title"), "exact alias compression");
		
		aliases.define("ex:", "http://example.com/");
		aliases.define("ex-sub:", "http://example.com/sub/");
		assertEquals("http://example.com/sub/x", aliases.expand("ex-sub:x"), "longest alias wins");
		assertEquals("ex-sub:x", aliases.compress("http://example.com/sub/x"), "longest target wins");
		
		// Catalog entries: external borrows + instance spaces.
		assertEquals("http://www.w3.org/ns/sosa/Observation", aliases.expand("sosa:Observation"), "sosa alias");
		assertEquals("http://schema.org/keywords", aliases.expand("schema:keywords"), "schema alias");
		assertEquals("tag:nuke24.net,2026-11:workshop:CoatApplication", aliases.expand("workshop:CoatApplication"), "work alias");
		assertEquals("tag:nuke24.net,2026-11:notes:20261202T2017-hi-there-note",
				aliases.expand("notes:20261202T2017-hi-there-note"), "notes alias");
		assertEquals("tag:nuke24.net,2026-11:prints:20240928T1952-KM",
				aliases.expand("prints:20240928T1952-KM"), "prints alias");
		assertEquals("tag:nuke24.net,2026-11:thingies:slicer:print:S0675",
				aliases.expand("thingies:slicer:print:S0675"), "thingies alias");
		assertEquals("urn:oid:1.3.6.1.4.1.44868.262.4330", aliases.expand("jarsb:4330"), "jarsb OID alias");
	}
	
	private static void testRoundTrip() throws Exception {
		Statement type = new Statement(
				DOC, SourcePosition.atOffset(11, 0), IRI.of(PART), IRI.of(RDF + "type"), IRI.of(TOGETL + "Part"));
		Statement name = new Statement(
				DOC, SourcePosition.atOffset(12, 0), IRI.of(PART), IRI.of(TOGETL + "name"), Literal.of("Bob Hope"));
		Statement count = new Statement(
				DOC, SourcePosition.atOffset(13, 0), IRI.of(PART), IRI.of(TOGETL + "count"),
				Literal.of("42", IRI.of(XSD + "integer")));
		Statement note = new Statement(
				DOC, SourcePosition.atOffset(14, 0), IRI.of(PART), IRI.of(TOGETL + "note"), BlankNode.of("h1"));
		Statement body = new Statement(
				DOC, SourcePosition.atOffset(15, 0), IRI.of(PART), IRI.of(TOGETL + "body"),
				Literal.of("Hi there", null, "text/org"));
				
		String text = write(type, name, count, note, body);
		check(text.contains("data:,Bob%20Hope"), "literal is percent-encoded");
		check(text.contains("data:,42|xsd:integer"), "datatype is compressed");
		check(text.contains("data:text/org,Hi%20there"), "media type rides in the data URI");
		
		List<Statement> read = TOGETLTSVReader.readAll(new StringReader(text));
		assertEquals(5, read.size(), "statement count");
		assertEquals(type, read.get(0), "statement 0");
		assertEquals(name, read.get(1), "statement 1");
		assertEquals(count, read.get(2), "statement 2");
		assertEquals(note, read.get(3), "statement 3");
		assertEquals(body, read.get(4), "media typed literal round trips");
	}
	
	private static void testConcatenation() throws Exception {
		Statement a = new Statement(
				DOC, SourcePosition.atOffset(0, 0), IRI.of(PART), IRI.of(TOGETL + "name"), Literal.of("A"));
		Statement b = new Statement(
				DOC, SourcePosition.atOffset(1, 0), IRI.of(PART), IRI.of(TOGETL + "name"), Literal.of("B"));
		String first = write(a);
		String second = write(b);
		
		List<Statement> read = TOGETLTSVReader.readAll(new StringReader(first + second));
		assertEquals(2, read.size(), "concatenated statement count");
		assertEquals(a, read.get(0), "first concatenated statement");
		assertEquals(b, read.get(1), "second concatenated statement");
	}
	
	private static void testDeterminism() throws Exception {
		Statement statement = new Statement(
				DOC, SourcePosition.atOffset(0, 0), IRI.of(PART), IRI.of(TOGETL + "name"), Literal.of("A"));
		assertEquals(write(statement), write(statement), "identical input produces identical output");
	}
	
	private static void testHandWrittenStream() throws Exception {
		String text =
				"#format urn:uuid:b783bac7-58e9-4340-93ef-7973914732d5\n"
				+ "# a comment\n"
				+ "#alias doc tag:nuke24.net,2026-11:togetl:document:abc\n"
				+ "#alias togetl: tag:nuke24.net,2026-11:togetl:\n"
				+ "#alias rdf: http://www.w3.org/1999/02/22-rdf-syntax-ns#\n"
				+ "#alias name togetl:name\n"
				+ "\n"
				+ "doc l0c13 doc rdf:type togetl:Part\n"
				+ "doc L1C1 doc name data:,Bob%20Hope\n";
				
		List<Statement> read = TOGETLTSVReader.readAll(new StringReader(text));
		assertEquals(2, read.size(), "hand-written statement count");
		assertEquals(
				new Statement(
						DOC, SourcePosition.atOffset(0, 13), IRI.of(DOC), IRI.of(RDF + "type"), IRI.of(TOGETL + "Part")),
				read.get(0),
				"hand-written type statement");
		assertEquals(
				new Statement(
						DOC, SourcePosition.atOffset(0, 0), IRI.of(DOC), IRI.of(TOGETL + "name"), Literal.of("Bob Hope")),
				read.get(1),
				"hand-written name statement");
	}
	
	private static void testTefBasicEntry() throws Exception {
		TEFDocument document = readTef("=part p1310\nname: Widget\n\nSome content\n");
		assertEquals(1, document.getEntries().size(), "entry count");
		
		TEFEntry entry = document.getEntries().get(0);
		assertEquals("part", entry.getType(), "entry type");
		assertEquals("p1310", entry.getValue(), "entry value");
		assertEquals(1, entry.getHeaders().size(), "header count");
		assertEquals("name", entry.getHeaders().get(0).getKey(), "header key");
		assertEquals("Widget", entry.getHeaders().get(0).getValue(), "header value");
		assertEquals("Some content\n", entry.getContent(), "content");
	}
	
	private static void testTefHeadersAndContinuations() throws Exception {
		String text =
				"=foo bar baz\r\n"
				+ "hi:there: foo bar\r\n"
				+ "\tbaz quux\n"
				+ "bill: ted\r\n"
				+ "empty:\n"
				+ "empty: \n"
				+ "kyanu:\n"
				+ "\thorsey\n"
				+ "kevin: \n"
				+ "\t";
				
		TEFDocument document = readTef(text);
		assertEquals(1, document.getEntries().size(), "entry count");
		
		TEFEntry entry = document.getEntries().get(0);
		assertEquals("foo", entry.getType(), "entry type");
		assertEquals("bar baz", entry.getValue(), "entry value");
		assertEquals(6, entry.getHeaders().size(), "header count");
		assertEquals("hi:there", entry.getHeaders().get(0).getKey(), "colon in key");
		assertEquals("foo bar\r\nbaz quux", entry.getHeaders().get(0).getValue(), "crlf continuation");
		assertEquals("bill", entry.getHeaders().get(1).getKey(), "second key");
		assertEquals("ted", entry.getHeaders().get(1).getValue(), "second value");
		assertEquals("empty", entry.getHeaders().get(2).getKey(), "bare key");
		assertEquals("", entry.getHeaders().get(2).getValue(), "bare key value");
		assertEquals("empty", entry.getHeaders().get(3).getKey(), "second bare key");
		assertEquals("", entry.getHeaders().get(3).getValue(), "second bare key value");
		assertEquals("kyanu", entry.getHeaders().get(4).getKey(), "continuation-only header");
		assertEquals("\nhorsey", entry.getHeaders().get(4).getValue(), "lf continuation");
		assertEquals("kevin", entry.getHeaders().get(5).getKey(), "empty continuation header");
		assertEquals("\n", entry.getHeaders().get(5).getValue(), "empty continuation");
		assertEquals("", entry.getContent(), "content");
	}
	
	private static void testTefContentBoundaries() throws Exception {
		TEFDocument document = readTef("=foo bar\n\nhello\n=foo baz\n\nworld");
		assertEquals(2, document.getEntries().size(), "entry count");
		assertEquals("hello", document.getEntries().get(0).getContent(), "first content");
		assertEquals("world", document.getEntries().get(1).getContent(), "second content");
	}
	
	private static void testTefEqualsEscape() throws Exception {
		TEFDocument document = readTef("=foo bar\n\nhello\n==\n");
		assertEquals(1, document.getEntries().size(), "entry count");
		assertEquals("hello\n=\n", document.getEntries().get(0).getContent(), "escaped equals");
	}
	
	private static void testTefEscapedHeaderEquals() throws Exception {
		TEFDocument document = readTef("=foo bar\n==note: value\n\ncontent");
		assertEquals(1, document.getEntries().size(), "entry count");
		
		TEFEntry entry = document.getEntries().get(0);
		assertEquals(1, entry.getHeaders().size(), "header count");
		assertEquals("=note", entry.getHeaders().get(0).getKey(), "escaped header key");
		assertEquals("value", entry.getHeaders().get(0).getValue(), "escaped header value");
	}
	
	private static void testTefCommentsAndDirectives() throws Exception {
		String text =
				"#format x\n"
				+ "# a comment\n"
				+ "=part p1\n"
				+ "# inner comment\n"
				+ "name: Bob\n"
				+ "\n"
				+ "content";
				
		TEFDocument document = readTef(text);
		assertEquals(1, document.getDirectives().size(), "document directive count");
		assertEquals("format", document.getDirectives().get(0).getName(), "directive name");
		assertEquals("x", document.getDirectives().get(0).getValue(), "directive value");
		assertEquals(1, document.getComments().size(), "document comment count");
		assertEquals("# a comment", document.getComments().get(0).getText(), "document comment");
		
		TEFEntry entry = document.getEntries().get(0);
		assertEquals(1, entry.getComments().size(), "entry comment count");
		assertEquals("# inner comment", entry.getComments().get(0).getText(), "entry comment");
		assertEquals("Bob", entry.getHeaders().get(0).getValue(), "header value");
		assertEquals("content", entry.getContent(), "content");
	}
	
	private static void testTefOrphanContinuation() throws Exception {
		checkTefError("=part p1\n name: Bob\n", "Unexpected indented line");
	}
	
	private static void testTefHeaderWithoutColon() throws Exception {
		checkTefError(
				"=part p1\nname: Bob\nThis is content.\n\nmore",
				"Header line has no 'key: value' colon");
	}
	
	private static void testTefTightHeader() throws Exception {
		checkTefError(
				"=recording x\nx-rdf-subject:urn:bitprint:ABC\ntitle: Bob\n",
				"Missing space after header colon");
	}
	
	private static void testTefByteOrderMark() throws Exception {
		byte[] body = "=part p1\n".getBytes(StandardCharsets.UTF_8);
		byte[] bytes = new byte[body.length + 3];
		bytes[0] = (byte) 0xEF;
		bytes[1] = (byte) 0xBB;
		bytes[2] = (byte) 0xBF;
		System.arraycopy(body, 0, bytes, 3, body.length);
		
		TEFDocument document = TEFReader.read(DOC, bytes);
		check(document.hasBom(), "BOM should be detected");
		assertEquals((long) bytes.length, document.getByteLength(), "byte length");
		assertEquals(1, document.getEntries().size(), "entry count");
		assertEquals("part", document.getEntries().get(0).getType(), "entry type");
		assertEquals("p1", document.getEntries().get(0).getValue(), "entry value");
	}
	
	private static void testTefInvalidUtf8() throws Exception {
		byte[] prefix = "=part p1\nname: ".getBytes(StandardCharsets.UTF_8);
		byte[] bytes = new byte[prefix.length + 2];
		System.arraycopy(prefix, 0, bytes, 0, prefix.length);
		bytes[prefix.length] = (byte) 0xFF;
		bytes[prefix.length + 1] = (byte) '\n';
		checkTefError(bytes, "Invalid UTF-8");
		
		byte[] truncated = new byte[prefix.length + 1];
		System.arraycopy(prefix, 0, truncated, 0, prefix.length);
		truncated[prefix.length] = (byte) 0xC3;
		checkTefError(truncated, "Invalid UTF-8");
	}
	
	private static void testTefStreamedInput() throws Exception {
		StringBuilder text = new StringBuilder("=part p1\nname: Bob\n\n");
		for (int i = 0; i < 20000; i++) {
			text.append("caf\u00e9 line ").append(i).append('\n');
		}
		byte[] body = text.toString().getBytes(StandardCharsets.UTF_8);
		byte[] bytes = new byte[body.length + 3];
		bytes[0] = (byte) 0xEF;
		bytes[1] = (byte) 0xBB;
		bytes[2] = (byte) 0xBF;
		System.arraycopy(body, 0, bytes, 3, body.length);
		
		TEFDocument expected = TEFReader.read(DOC, bytes);
		final byte[] source = bytes;
		InputStream oneByteAtATime = new InputStream() {
			private int pos;
			
			@Override
			public int read() {
				return pos < source.length ? (source[pos++] & 0xFF) : -1;
			}
			
			@Override
			public int read(byte[] b, int off, int len) {
				if (pos >= source.length) {
					return -1;
				}
				b[off] = source[pos++];
				return 1;
			}
		};
		final List<TEFEntry> entries = new ArrayList<TEFEntry>();
		TEFReader.read(DOC, oneByteAtATime, new TEFSink() {
			@Override
			public void documentComment(TEFComment comment) {
			}
			
			@Override
			public void documentDirective(TEFDirective directive) {
			}
			
			@Override
			public void documentHeader(TEFHeader header) {
			}
			
			@Override
			public void entry(TEFEntry entry) {
				entries.add(entry);
			}
		});
		assertEquals(expected.getEntries().size(), entries.size(), "entry count");
		TEFEntry entry = entries.get(0);
		assertEquals("part", entry.getType(), "entry type survives BOM stripping");
		assertEquals("Bob", entry.getHeaders().get(0).getValue(), "header value");
		assertEquals(expected.getEntries().get(0).getContent(), entry.getContent(), "content");
		check(entry.getContent().contains("caf\u00e9 line 19999"), "content should reach the last line");
	}
	
	/** Collects what a TEFSink receives, for tests that inspect the stream. */
	private static final class RecordingSink implements TEFSink {
		final List<TEFEntry> entries = new ArrayList<TEFEntry>();
		final List<TEFComment> comments = new ArrayList<TEFComment>();
		final List<TEFDirective> directives = new ArrayList<TEFDirective>();
		final List<TEFHeader> headers = new ArrayList<TEFHeader>();
		
		@Override
		public void documentComment(TEFComment comment) {
			comments.add(comment);
		}
		
		@Override
		public void documentDirective(TEFDirective directive) {
			directives.add(directive);
		}
		
		@Override
		public void documentHeader(TEFHeader header) {
			headers.add(header);
		}
		
		@Override
		public void entry(TEFEntry entry) {
			entries.add(entry);
		}
	}
	
	/** Feeds bytes to a parser in blocks of the given size, then ends the input. */
	private static RecordingSink parseInBlocks(byte[] bytes, int blockSize) throws Exception {
		RecordingSink sink = new RecordingSink();
		Sink<byte[]> parser = TEFReader.parser(DOC, sink);
		for (int offset = 0; offset < bytes.length; offset += blockSize) {
			int end = Math.min(bytes.length, offset + blockSize);
			parser.accept(Optional.of(Arrays.copyOfRange(bytes, offset, end)));
		}
		parser.accept(Optional.<byte[]>empty());
		return sink;
	}
	
	private static String describe(List<TEFEntry> entries) {
		StringBuilder out = new StringBuilder();
		for (TEFEntry entry : entries) {
			out.append(entry.getType()).append(' ').append(entry.getValue()).append('\n');
			for (TEFHeader header : entry.getHeaders()) {
				out.append(header.getKey()).append('=').append(header.getValue()).append('\n');
			}
			out.append(entry.getContent()).append("\n--\n");
		}
		return out.toString();
	}
	
	private static void testTefUtf8SplitAcrossBlocks() throws Exception {
		String[] samples = {"caf\u00e9", "\u20ac", "\ud83d\ude00"};
		for (String sample : samples) {
			String text = "\uFEFF=part p1\nname: " + sample + " x\n\n" + sample + sample + "\n";
			byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
			String whole = describe(parseInBlocks(bytes, bytes.length).entries);
			for (int blockSize : new int[] {1, 2, 3, 5, 7}) {
				assertEquals(whole, describe(parseInBlocks(bytes, blockSize).entries),
						"parse with blocks of " + blockSize + " for " + sample);
			}
		}
	}
	
	private static void testTefInvalidUtf8SplitAcrossBlocks() throws Exception {
		byte[][] invalid = {
				{(byte) 0xE2, (byte) 0x82},
				{(byte) 0xE2, (byte) 0x28, (byte) 0xA1},
				{(byte) 0xF0, (byte) 0x9F, (byte) 0x98},
		};
		byte[] prefix = "=part p1\nname: ".getBytes(StandardCharsets.UTF_8);
		byte[] newline = {(byte) '\n'};
		for (byte[] badSequence : invalid) {
			byte[] bytes = concat(prefix, badSequence, newline);
			for (int blockSize : new int[] {1, 2, bytes.length}) {
				boolean threw = false;
				try {
					parseInBlocks(bytes, blockSize);
				} catch (TEFReadException expected) {
					threw = true;
					check(expected.getMessage().contains("Invalid UTF-8"),
							"error should be invalid UTF-8: " + expected.getMessage());
				}
				check(threw, "invalid UTF-8 should be rejected with blocks of " + blockSize);
			}
		}
		
		byte[] truncated = concat(prefix, new byte[] {(byte) 0xE2, (byte) 0x82}, new byte[0]);
		boolean threw = false;
		try {
			parseInBlocks(truncated, 1);
		} catch (TEFReadException expected) {
			threw = true;
		}
		check(threw, "input ending mid-character should be rejected");
	}
	
	private static byte[] concat(byte[]... parts) {
		int total = 0;
		for (byte[] part : parts) {
			total += part.length;
		}
		byte[] out = new byte[total];
		int offset = 0;
		for (byte[] part : parts) {
			System.arraycopy(part, 0, out, offset, part.length);
			offset += part.length;
		}
		return out;
	}
	
	private static void testTefEntriesArriveBeforeEnd() throws Exception {
		RecordingSink sink = new RecordingSink();
		Sink<byte[]> parser = TEFReader.parser(DOC, sink);
		parser.accept(Optional.of("=part a\nname: 1\n\nx\n=part b\nname: 2\n\n".getBytes(StandardCharsets.UTF_8)));
		assertEquals(1, sink.entries.size(), "first entry is delivered before end of input");
		assertEquals("a", sink.entries.get(0).getValue(), "first entry value");
		parser.accept(Optional.<byte[]>empty());
		assertEquals(2, sink.entries.size(), "second entry is delivered at end of input");
	}
	
	private static void testBlobInfo() throws Exception {
		byte[] plain = "=part p1\n".getBytes(StandardCharsets.UTF_8);
		byte[] withBom = concat(new byte[] {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF}, plain);
		
		BlobInfo p = BlobInfo.of(withBom);
		assertEquals(Identifiers.sha256(withBom), p.getSha256(), "sha256 of all bytes including BOM");
		assertEquals((long) withBom.length, p.getByteLength(), "byte length includes BOM");
		check(p.hasBom(), "BOM detected");
		check(!BlobInfo.of(plain).hasBom(), "no BOM in plain input");
		
		BlobInfo.Digester digester = new BlobInfo.Digester();
		for (byte b : withBom) {
			digester.accept(Optional.of(new byte[] {b}));
		}
		digester.accept(Optional.<byte[]>empty());
		BlobInfo streamed = digester.result();
		assertEquals(p.getSha256(), streamed.getSha256(), "streamed sha256");
		assertEquals(p.getByteLength(), streamed.getByteLength(), "streamed length");
		check(streamed.hasBom(), "BOM detected when split across blocks");
		
		boolean threw = false;
		try {
			new BlobInfo.Digester().result();
		} catch (IllegalStateException expected) {
			threw = true;
		}
		check(threw, "result before end of input should be refused");
	}
	
	private static void testTefFileLevelHeaders() throws Exception {
		String text =
				"#format http://ns.nuke24.net/TEF/Formats/SyntaxV0.3\n"
				+ "# a preamble comment\n"
				+ "togetl:file-id: tag:nuke24.net,2026-11:togetl:sources:Thing\n"
				+ "plain-header: value\n"
				+ "\n"
				+ "Preamble prose.\n"
				+ "\n"
				+ "=part p1\n"
				+ "name: Widget\n";
		net.nuke24.togetl.tef.TEFDocument document =
				net.nuke24.togetl.tef.TEFReader.read(DOC, text.getBytes(StandardCharsets.UTF_8));
		assertEquals(2, document.getHeaders().size(), "file-level header count");
		assertEquals("togetl:file-id", document.getHeaders().get(0).getKey(), "namespaced header key");
		assertEquals("tag:nuke24.net,2026-11:togetl:sources:Thing",
				document.getHeaders().get(0).getValue(), "header value");
		assertEquals("plain-header", document.getHeaders().get(1).getKey(), "plain header key");
		// The prose after the blank line still forms an implicit entry, but the
		// file-level headers belong to the document, not to it.
		assertEquals(2, document.getEntries().size(), "entry count");
		assertEquals(0, document.getEntries().get(0).getHeaders().size(),
				"implicit preamble entry keeps no file-level headers");
		check(!document.getEntries().get(0).getContent().isEmpty(),
				"preamble prose remains an implicit entry");
		assertEquals("part", document.getEntries().get(1).getType(), "real entry follows");
		
	}
	
	private static void testSourceRegistry() throws Exception {
		String text =
				"=source tag:nuke24.net,2026-11:togetl:sources:Canonical\n"
				+ "alias: tag:nuke24.net,2026-11:togetl:sources:OldName\n"
				+ "file-host: music-files\n"
				+ "\n"
				+ "=source tag:nuke24.net,2026-11:togetl:sources:Other\n"
				+ "file-host: not a host!\n";
		java.io.File temp = java.io.File.createTempFile("sources", ".tef");
		try {
			java.io.FileOutputStream outBytes = new java.io.FileOutputStream(temp);
			try {
				outBytes.write(text.getBytes(StandardCharsets.UTF_8));
			} finally {
				outBytes.close();
			}
			net.nuke24.togetl.ident.SourceRegistry registry =
					net.nuke24.togetl.ident.SourceRegistry.load(temp.toPath());
			assertEquals("tag:nuke24.net,2026-11:togetl:sources:Canonical",
					registry.canonicalize("tag:nuke24.net,2026-11:togetl:sources:OldName"),
					"alias resolves to canonical");
			check(registry.isKnown("tag:nuke24.net,2026-11:togetl:sources:Canonical"),
					"canonical is known");
			check(!registry.isKnown("tag:nuke24.net,2026-11:togetl:sources:Missing"),
					"unknown is not known");
			assertEquals("music-files",
					registry.getFileHost("tag:nuke24.net,2026-11:togetl:sources:OldName"),
					"host follows the alias to the canonical entry");
			assertEquals(null,
					registry.getFileHost("tag:nuke24.net,2026-11:togetl:sources:Other"),
					"invalid file-host is ignored");
			check(!registry.isEmpty(), "loaded registry is not empty");
		} finally {
			temp.delete();
		}
	}
	
	private static void testMappingOrgDialect() throws Exception {
		String text =
				"#+TOGETL-SOURCE-DIALECT: tag:nuke24.net,2026-11:togetl:dialects:3DPrintingLog\n"
				+ "* Print one\n"
				+ ":PROPERTIES:\n"
				+ ":CUSTOM_ID: 2025-01-01T10:00-KM\n"
				+ ":Z_OFFSET: 0.1mm\n"
				+ ":Z_OFFSET: 0.05mm\n"
				+ ":GCODE_ID: p1404a\n"
				+ ":END:\n"
				+ "print body\n"
				+ "* Note\n"
				+ ":PROPERTIES:\n"
				+ ":CUSTOM_ID: 2025-02-03-anchor\n"
				+ ":END:\n"
				+ "note body\n"
				+ "* Anchor\n"
				+ ":PROPERTIES:\n"
				+ ":CUSTOM_ID: whatever-anchor\n"
				+ ":END:\n"
				+ "anchor body\n"
				+ "* Item heading\n"
				+ ":PROPERTIES:\n"
				+ ":CUSTOM_ID: WSITEM-200718\n"
				+ ":Z_OFFSET: 0.05mm\n"
				+ ":GCODE_ID: p1404a\n"
				+ ":END:\n"
				+ "item prose\n"
				+ "* Part heading\n"
				+ ":PROPERTIES:\n"
				+ ":CUSTOM_ID: p1150\n"
				+ ":END:\n"
				+ "part prose\n"
				+ "* Gcode heading\n"
				+ ":PROPERTIES:\n"
				+ ":CUSTOM_ID: bt008a\n"
				+ ":SLICED: 2026-02-17T23:34\n"
				+ ":slicer_xy_compensation: -0.15\n"
				+ ":END:\n"
				+ "gcode prose\n"
				+ "* Config heading\n"
				+ ":PROPERTIES:\n"
				+ ":CUSTOM_ID: S0675\n"
				+ ":END:\n"
				+ "config prose\n"
				+ "#+NAME: print_1\n"
				+ "| Print | GCode    | Print    |  . |\n"
				+ "| ID    | number   | duration |  . |\n"
				+ "|-------+----------+----------+----|\n"
				+ "| [[#2025-01-01T10:00-KM][2025-01-01T10:00-KM]] | p1404a | 3:22 | . |\n"
				+ "| [[#WSITEM-201318][2025-03-03T08:15-E3]] | p1404a | 2:05 | . |\n"
				+ "\n"
				+ "#+NAME: slicing_1\n"
				+ "| GCode  | Part STL | SS    |\n"
				+ "| number | Number   |       |\n"
				+ "|--------+----------+-------|\n"
				+ "| p1404a | p1404    | S0612 |\n"
				+ "| p2654e4a | p2654  | S0612 |\n"
				+ "\n"
				+ "#+NAME: item_123456\n"
				+ "| WSITEM | STL    | Print                 |\n"
				+ "| number | number | ID                    |\n"
				+ "|--------+--------+-----------------------|\n"
				+ "| 123456 | p1404  | 2025-01-01T10:00-KM   |\n"
				+ "\n"
				+ "#+NAME: item_0\n"
				+ "| Desc           | STL   | GCode  | Material  | Print started    | PD | Item # |\n"
				+ "|----------------+-------+--------+-----------+------------------+----+--------|\n"
				+ "| Caliper holder | p1003 | p1003a | Green PLA | 2023-05-08T14    |    | 200501 |\n"
				+ "\n"
				+ "#+NAME: p1404a_et_al_filament_usage\n"
				+ "| GCode  | Config | Filament | Filament | Cost  |\n"
				+ "| number |        |   length |   volume | (USD) |\n"
				+ "|--------+--------+----------+----------+-------|\n"
				+ "| p1404a | S0612  |    12077 |      290 |  7.59 |\n"
				+ "\n"
				+ "#+NAME: slicer_config_1\n"
				+ "| Name  | Print | Filmt |\n"
				+ "|       | conf  | conf  |\n"
				+ "|-------+-------+-------|\n"
				+ "| S0640 | S0640 | S0640 |\n";
		byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
		net.nuke24.togetl.org.OrgDocument doc = orgRead(bytes);
		net.nuke24.togetl.etl.BlobInfo blob =
				net.nuke24.togetl.etl.BlobInfo.of(bytes);
		String docIri = blob.getSha1Uri();
		DocumentImport source = DocumentImport.of(
				blob.withUri(docIri), "org", net.nuke24.togetl.Version.ORG_PARSER_VERSION, "vocab/1",
				"TOGProjectOrg",
				"tag:nuke24.net,2026-11:togetl:sources:TestLog", "log.org", null);
		ImportReport report = new ImportReport();
		final List<Statement> statements = new ArrayList<Statement>();
		net.nuke24.togetl.dialect.MappingOrgDialect dialect =
				new net.nuke24.togetl.dialect.MappingOrgDialect(
						"3DPrintingLog",
						MappingTable.load("TOGProjectOrg"));
		dialect.map(doc, source, new net.nuke24.togetl.rdf.StatementConsumer() {
			@Override
			public void accept(Statement statement) {
				statements.add(statement);
			}
		}, report);
		String print = Namespaces.PRINTS_NS + "20250101T1000-KM";
		String note = Namespaces.NOTES_NS + "20250203-anchor";
		String anchor = Namespaces.THINGIES_NS + "anchor:TestLog:whatever-anchor";
		
		long metadata = 0;
		for (Statement statement : statements) {
			if (statement.getPredicate().equals(Namespaces.TOGETL_PARSER_VERSION)) {
				metadata++;
			}
		}
		check(metadata == 1, "document metadata emitted exactly once: " + metadata);
		check(has(statements, print, Namespaces.RDF_TYPE,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "PrintEvent").toString()),
				"print-slug heading becomes workshop:PrintEvent in prints:");
		check(has(statements, print,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "zOffset"),
				Literal.of("0.1mm", Namespaces.TOGETL_QUANTITY).toString())
				&& has(statements, print,
						net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "zOffset"),
						Literal.of("0.05mm", Namespaces.TOGETL_QUANTITY).toString()),
				"mid-print Z_OFFSET changes both kept, no conflict");
		check(has(statements, print,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "gcodeRef"),
				Namespaces.THINGIES_NS + "gcode:p1404a"),
				"variant gcode ids stage as thingies:gcode: IRIs (joinable)");
		check(has(statements, print,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.DCTERMS_NS + "description"),
				Literal.of("print body\n", null, "text/org").toString()),
				"print body describes the event");
		check(has(statements, note,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.SIOC_NS + "content"),
				Literal.of("note body\n", null, "text/org").toString()),
				"note body is sioc:content - the entry links its text");
		check(!has(statements, note, Namespaces.RDFS_COMMENT,
				Literal.of("note body\n", null, "text/org").toString()),
				"identical note texts cannot conflate entries via comment");
		check(has(statements, note, Namespaces.RDF_TYPE,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.GENERAL_LOG_ENTRY.toString()).toString()),
				"dated anchor becomes notes: LogEntry");
		check(has(statements, anchor, Namespaces.RDF_TYPE,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "Anchor").toString()),
				"undated anchor staged in thingies:");
		// Entity-shaped CUSTOM_IDs stop being anchors; printer-instruction
		// settings are PRINT-ONLY (owner ruling).
		// On an item heading they suppress to unmapped-field report rows...
		check(!has(statements, Namespaces.WSITEM_NS + "200718",
				net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "zOffset"),
				Literal.of("0.05mm", Namespaces.TOGETL_QUANTITY).toString())
				&& reportHas(report, "unmapped-field", "item", "Z_OFFSET"),
				"Z_OFFSET on an item heading reports instead of emitting");
		// ...but relational keys stay wildcard: item -> gcode is meaningful.
		check(has(statements, Namespaces.WSITEM_NS + "200718",
				net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "gcodeRef"),
				Namespaces.THINGIES_NS + "gcode:p1404a"),
				"GCODE_ID stays meaningful on non-print headings");
		check(has(statements, Namespaces.PARTS3D_PARTS_NS + "1150",
				net.nuke24.togetl.rdf.IRI.of(Namespaces.DCTERMS_NS + "description"),
				Literal.of("part prose\n", null, "text/org").toString()),
				"p#### heading: body describes the part entity (cross-doc join)");
		check(has(statements, Namespaces.THINGIES_NS + "gcode:bt008a",
				net.nuke24.togetl.rdf.IRI.of(Namespaces.DCTERMS_NS + "description"),
				Literal.of("gcode prose\n", null, "text/org").toString()),
				"bt008a heading joins the slicing gcode entity (not the part)");
		check(has(statements, Namespaces.THINGIES_NS + "gcode:bt008a",
						net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "slicedAt"),
						Literal.of("2026-02-17T23:34", Namespaces.XSD_DATE_TIME).toString())
				&& has(statements, Namespaces.THINGIES_NS + "gcode:bt008a",
						net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "xyCompensation"),
						Literal.of("-0.15", Namespaces.TOGETL_QUANTITY).toString()),
				"gcode heading drawer keys land on the slicing entity");
		check(has(statements, Namespaces.THINGIES_NS + "slicer:print:S0675",
				net.nuke24.togetl.rdf.IRI.of(Namespaces.DCTERMS_NS + "description"),
				Literal.of("config prose\n", null, "text/org").toString()),
				"S0675 heading joins the staged slicer profile");
		check(!statements.toString().contains("anchor:WSITEM-200718")
				&& !statements.toString().contains("anchor:p1150"),
				"entity-shaped ids are no longer staged in thingies:anchor:");
		check(!reportHas(report, "unmapped-field", "anchor", "tef:content-type"),
				"synthetic content-type header is consumed, not reported");
		// Registry tables: route A print->gcode->part,
		// route B print<-item->part, all joins through real IRIs.
		String gcode = Namespaces.THINGIES_NS + "gcode:p1404a";
		String item = Namespaces.WSITEM_NS + "123456";
		check(has(statements, gcode, Namespaces.RDF_TYPE,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "GcodeFile").toString()),
				"slicing table rows mint workshop:GcodeFile staging entities");
		check(has(statements, gcode,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "slicedFromPart"),
				Namespaces.PARTS3D_PARTS_NS + "1404"),
				"slicing row links gcode to its part (route A second hop)");
		check(has(statements, gcode,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "slicerSettings"),
				Namespaces.THINGIES_NS + "slicer:print:S0612"),
				"SS column stages the slicer profile");
		String durObs = Identifiers.observationIri(
				print, Namespaces.WORKSHOP_NS + "actualPrintDuration", "", "3:22");
		check(has(statements, print,
						net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "actualPrintDuration"),
						durObs)
				&& has(statements, durObs, Namespaces.SOSA_HAS_SIMPLE_RESULT,
						Literal.of("3:22", Namespaces.TOGETL_QUANTITY).toString())
				&& has(statements, durObs, Namespaces.SOSA_HAS_FEATURE_OF_INTEREST, print),
				"table duration is a sosa:Observation of the heading print");
		check(has(statements, item, Namespaces.RDF_TYPE,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "PrintedItem").toString()),
				"item table row types the WSITEM as workshop:PrintedItem");
		check(has(statements, item,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.PROV_NS + "wasGeneratedBy"),
				print),
				"item prov:wasGeneratedBy print (route B first hop)");
		check(has(statements, item,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "printedFromPart"),
				Namespaces.PARTS3D_PARTS_NS + "1404"),
				"item links to its part (route B second hop)");
		check(!reportHas(report, "table-row-skipped", "print", "2025-01-01T10:00-KM"),
				"padded/link cells do not trigger row-skip reports");
		// printer codes include digit suffixes (E3); when a print cell links
		// through a mismatched anchor, the display text rescues the id
		String e3 = Identifiers.printsIri("2025-03-03T08:15-E3");
		String e3Obs = Identifiers.observationIri(
				e3, Namespaces.WORKSHOP_NS + "actualPrintDuration", "", "2:05");
		check(has(statements, e3,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "actualPrintDuration"),
				e3Obs),
				"E3 print codes parse and mismatched link targets fall back to display text");
		String legacy = Namespaces.WSITEM_NS + "200501";
		check(has(statements, legacy,
						net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "printedFromPart"),
						Namespaces.PARTS3D_PARTS_NS + "1003")
				&& has(statements, legacy,
						net.nuke24.togetl.rdf.IRI.of(Namespaces.DCTERMS_NS + "description"),
						Literal.of("Caliper holder").toString()),
				"legacy item_0 survives: part -> item derivable despite quirks");
		check(has(statements, legacy,
						net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "printStarted"),
						Literal.of("2023-05-08T14", Namespaces.TOGETL_HOUR_DATE_TIME).toString()),
				"hour-precision Print started keeps its own datatype");
		check(has(statements, Namespaces.THINGIES_NS + "gcode:p1404a",
						net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "costUsd"),
						Literal.of("7.59", Namespaces.TOGETL_QUANTITY).toString()),
				"filament_usage tables attach cost to the gcode entity");
		// mapped dialects emit statement SETS: one profile listed in two
		// columns of its own config row is one slicerIncludes line.
		check(countObject(statements,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "slicerIncludes"),
				Namespaces.THINGIES_NS + "slicer:print:S0640") == 1,
				"identical triples deduped per document (mapped dialect)");
		check(reportHas(report, "reference-annotation", "print:print_1",
						"[[#WSITEM-201318][2025-03-03T08:15-E3]]"),
				"rescued id is flagged in the report for doc fixing");
		check(has(statements, Namespaces.THINGIES_NS + "gcode:p2654e4a",
				net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "slicedFromPart"),
				Namespaces.PARTS3D_PARTS_NS + "2654"),
				"multi-char gcode variants (p2654e4a) map like single-letter ones");
	}
	
	/** Planning org files via the unified TOGProjectOrg. */
	private static void testTogProjectOrg() throws Exception {
		String text =
				"#+TITLE: Plan for 2026-W50\n"
				+ "#+TODO: COULDDO(c) TODO(t) INPROGRESS(p) DAILY(i) | TABLED(b) MOVED(m) DONE(d)\n"
				+ "** Idea Dump\n"
				+ "*** COULDDO Velcro wire panels :ideadump:\n"
				+ ":PROPERTIES:\n"
				+ ":COMMENT: holds nicely\n"
				+ ":ABOUT_PROJECT_ID: WSPROJECT-100550\n"
				+ ":CUSTOM_ID: M4909T-280\n"
				+ ":END:\n"
				+ "Goal text here.\n"
				+ "*** TODO Printed the box\n"
				+ ":PROPERTIES:\n"
				+ ":CUSTOM_ID: 20261206T1430-KM\n"
				+ ":END:\n"
				+ "Printed fine.\n"
				+ "*** COULDDO Unanchored gizmo idea\n"
				+ "Loose prose.\n"
				+ "*** COULDDO Prose aside\n"
				+ ":PROPERTIES:\n"
				+ ":CUSTOM_ID: M4909T-281\n"
				+ ":status: done (2026 budget)\n"
				+ ":END:\n"
				+ "*** COULDDO Out-of-range week\n"
				+ ":PROPERTIES:\n"
				+ ":CUSTOM_ID: M4909T-282\n"
				+ ":status/2026W99: done\n"
				+ ":END:\n"
				+ "*** COULDDO Two date asides\n"
				+ ":PROPERTIES:\n"
				+ ":CUSTOM_ID: M4909T-283\n"
				+ ":status: done (2026-12-06; 2026-W50)\n"
				+ ":END:\n";
		byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
		net.nuke24.togetl.org.OrgDocument doc = orgRead(bytes);
		net.nuke24.togetl.etl.BlobInfo blob =
				net.nuke24.togetl.etl.BlobInfo.of(bytes);
		DocumentImport source = DocumentImport.of(
				blob.withUri(blob.getSha1Uri()), "org",
				net.nuke24.togetl.Version.ORG_PARSER_VERSION, net.nuke24.togetl.Version.VOCAB_VERSION,
				"TOGProjectOrg",
				"tag:nuke24.net,2026-11:togetl:sources:TestPlan",
				"plan.org", null);
		ImportReport report = new ImportReport();
		final List<Statement> statements = new ArrayList<Statement>();
		net.nuke24.togetl.dialect.Dialects.org(net.nuke24.togetl.dialect.Dialect.TOGPROJECTORG).map(
				doc, source, new net.nuke24.togetl.rdf.StatementConsumer() {
					@Override
					public void accept(Statement statement) {
						statements.add(statement);
					}
				}, report);
		
		String task = Namespaces.M4909T_NS + "280";
		check(has(statements, task, Namespaces.SIOC_CONTENT, Literal.of("Goal text here.\n", null, "text/org").toString()),
				"M4909T-280 resolves to the .257 entity and links its body");
		check(has(statements, task,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.FOAF_NS + "primaryTopic"),
				Namespaces.WSITEM_NS + "100550"),
				"ABOUT_PROJECT_ID aliases foaf:primaryTopic");
		check(has(statements, task, Namespaces.RDFS_COMMENT,
				Literal.of("holds nicely").toString()),
				"COMMENT is rdfs:comment on the entity");
		check(has(statements, task,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.SCHEMA_NS + "keywords"),
				Literal.of("ideadump").toString()),
				"heading tags map to schema:keywords");
		String statusObs = Identifiers.observationIri(task, Namespaces.GENERAL_STATUS.toString(),
				"2026-W50", "COULDDO");
		check(has(statements, task,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.GENERAL_STATUS.toString()), statusObs)
				&& has(statements, statusObs, Namespaces.SOSA_RESULT_TIME,
						Literal.of("2026W50", Namespaces.TOGETL_WEEK).toString()),
				"keyword status becomes a week-scoped observation");
		check(has(statements, Namespaces.PRINTS_NS + "20261206T1430-KM",
				Namespaces.RDF_TYPE,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "PrintEvent").toString()),
				"basic-form print CUSTOM_ID classifies as a print, canonical subject");
		String anchorIri = Namespaces.THINGIES_NS + "anchor:TestPlan:"
				+ Identifiers.encodeKey("Unanchored gizmo idea");
		check(has(statements, anchorIri,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.GENERAL_STATUS.toString()),
				Identifiers.observationIri(anchorIri, Namespaces.GENERAL_STATUS.toString(),
						"2026-W50", "COULDDO")),
				"id-less keyed heading gets a file-local entity");
		check(!statements.toString().contains("Idea_Dump")
				&& !statements.toString().contains("Idea%20Dump"),
				"pure section headings are skipped, not minted");
		
		// A period prefix followed by prose is not a date: the text stays a
		// comment instead of being dropped into an unparsed date claim.
		String proseTask = Namespaces.M4909T_NS + "281";
		String proseObs = Identifiers.observationIri(proseTask, Namespaces.GENERAL_STATUS.toString(), "", "done");
		check(
			has(statements, proseObs, Namespaces.RDFS_COMMENT, Literal.of("2026 budget").toString()),
			"a year followed by prose stays a comment, not a date"
		);
		
		// Shape-only recognition is not enough to type a custom period
		// datatype: togetl:week promises yyyyWnn, so W99 is reported.
		String badWeekTask = Namespaces.M4909T_NS + "282";
		String badWeekObs = Identifiers.observationIri(
			badWeekTask, Namespaces.GENERAL_STATUS.toString(),
			"2026W99", "done"
		);
		check(
			(  !has(statements, badWeekObs, Namespaces.SOSA_RESULT_TIME,
			        Literal.of("2026W99", Namespaces.TOGETL_WEEK).toString())
			&&  !has(statements, badWeekObs, Namespaces.TOGETL_AS_WRITTEN,
			        Literal.of("status/2026W99").toString())
			&&  reportHas(report, "unparsed-value", "m4909t", "status/*")),
			"out-of-range week is reported, not typed and not asWritten'd"
		);
		
		// A second date aside is typed like the first instead of being fed
		// to a null literal.
		String twoTask = Namespaces.M4909T_NS + "283";
		String twoObs = Identifiers.observationIri(twoTask, Namespaces.GENERAL_STATUS.toString(), "2026-12-06", "done");
		check(
			(   has(statements, twoObs, Namespaces.SOSA_RESULT_TIME,
			        Literal.of("2026-12-06", Namespaces.XSD_DATE).toString())
			&&  has(statements, twoObs, Namespaces.SOSA_RESULT_TIME,
			        Literal.of("2026W50", Namespaces.TOGETL_WEEK).toString())),
			"a second date aside is typed, not crashed on"
		);
		
		// An undated org document with no #+TOGETL-* directives still imports
		// when a dialect is chosen explicitly: anchors fall back to the
		// document hash and statuses mint timeless observations, matching TEF.
		String nameless = "* TODO Undated wander\nprose\n";
		byte[] nb = nameless.getBytes(StandardCharsets.UTF_8);
		net.nuke24.togetl.etl.BlobInfo namelessBlob = net.nuke24.togetl.etl.BlobInfo.of(nb);
		DocumentImport namelessSource = DocumentImport.of(
				namelessBlob.withUri(namelessBlob.getSha1Uri()),
				"org", net.nuke24.togetl.Version.ORG_PARSER_VERSION,
				net.nuke24.togetl.Version.VOCAB_VERSION, "TOGProjectOrg",
				null, "wander.org", null);
		final List<Statement> namelessStatements = new ArrayList<Statement>();
		net.nuke24.togetl.dialect.Dialects.org(net.nuke24.togetl.dialect.Dialect.TOGPROJECTORG).map(
				orgRead(nb),
				namelessSource,
				new net.nuke24.togetl.rdf.StatementConsumer() {
					@Override
					public void accept(Statement statement) {
						namelessStatements.add(statement);
					}
				},
				new ImportReport());
		String docScopedAnchor = Namespaces.THINGIES_NS + "anchor:doc-"
				+ Identifiers.documentHash(namelessSource.getDocumentIri()) + ":"
				+ Identifiers.encodeKey("Undated wander");
		check(has(namelessStatements, docScopedAnchor,
				Namespaces.RDF_TYPE, Namespaces.WORKSHOP_NS + "Anchor")
				&& has(namelessStatements, docScopedAnchor,
						net.nuke24.togetl.rdf.IRI.of(Namespaces.GENERAL_STATUS.toString()),
						Identifiers.observationIri(docScopedAnchor,
								Namespaces.GENERAL_STATUS.toString(), "", "TODO")),
				"undated, directive-free org document imports with doc-hash anchor and timeless status");
	}
	
	/** Type rulings: declared beats guessed; identity never moves. */
	private static void testOrgSubjectTypes() throws Exception {
		String text =
				"#+TITLE: Type Rulings Plan\n"
				+ "#+TOGETL-FILE-ID: tag:nuke24.net,2026-11:togetl:sources:TestTypes\n"
				+ "#+TOGETL-TODO-SUBJECT-TYPE: tag:nuke24.net,2026-11:workshop:Project\n"
				+ "#+TODO: COULDDO(c) TODO(t) | DONE(d)\n"
				+ "* DONE Plain idea\n"
				+ "CLOSED: [2026-11-03 Tue 14:22]\n"
				+ ":PROPERTIES:\n"
				+ ":CREATED: <2026-11-01>\n"
				+ ":END:\n"
				+ "idea body\n"
				+ "** Untyped section\n"
				+ "just a section\n"
				+ "* TODO Explicit task\n"
				+ ":PROPERTIES:\n"
				+ ":SUBJECT_TYPE: tag:nuke24.net,2026-11:workshop:Task\n"
				+ ":SUBJECT_TYPE: tag:nuke24.net,2026-11:workshop:Widget\n"
				+ ":END:\n"
				+ "task body\n"
				+ "* COULDDO Ruled print\n"
				+ ":PROPERTIES:\n"
				+ ":CUSTOM_ID: 20261109T1000-KM\n"
				+ ":END:\n"
				+ "a print-shaped heading in a statused-project file\n"
				+ "* Drawer without status\n"
				+ ":PROPERTIES:\n"
				+ ":CREATED: 2026-11\n"
				+ ":END:\n"
				+ "no keyword, so the directive stays quiet\n";
		byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
		net.nuke24.togetl.org.OrgDocument doc = orgRead(bytes);
		net.nuke24.togetl.etl.BlobInfo blob = net.nuke24.togetl.etl.BlobInfo.of(bytes);
		DocumentImport source = DocumentImport.of(
				blob.withUri(blob.getSha1Uri()), "org",
				net.nuke24.togetl.Version.ORG_PARSER_VERSION, net.nuke24.togetl.Version.VOCAB_VERSION,
				"TOGProjectOrg",
				"tag:nuke24.net,2026-11:togetl:sources:TestTypes",
				"types.org", null);
		ImportReport report = new ImportReport();
		final List<Statement> statements = new ArrayList<Statement>();
		net.nuke24.togetl.dialect.Dialects.org(net.nuke24.togetl.dialect.Dialect.TOGPROJECTORG).map(
				doc, source, new net.nuke24.togetl.rdf.StatementConsumer() {
					@Override
					public void accept(Statement statement) {
						statements.add(statement);
					}
				}, report);
		
		String project = Namespaces.WORKSHOP_NS + "Project";
		net.nuke24.togetl.rdf.IRI type = Namespaces.RDF_TYPE;
		String idea = Namespaces.THINGIES_NS + "anchor:TestTypes:"
				+ Identifiers.encodeKey("Plain idea");
		check(has(statements, idea, type, project),
				"keyword + file directive types the heading's entity Project");
		check(!has(statements, idea, type, Namespaces.WORKSHOP_NS + "Anchor"),
				"the declared type replaces the guess, not joins it");
		String statusObs = Identifiers.observationIri(idea,
				Namespaces.GENERAL_STATUS.toString(), "2026-11-03T14:22", "DONE");
		check(has(statements, statusObs, Namespaces.SOSA_RESULT_TIME,
				Literal.of("2026-11-03T14:22", Namespaces.XSD_DATE_TIME).toString()),
				"CLOSED dates the done-state claim it records entry into");
		check(has(statements, idea,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.DCTERMS_NS + "created"),
				Literal.of("2026-11-01", Namespaces.XSD_DATE).toString()),
				"bracketed drawer timestamps parse like any other date");
		
		String task = Namespaces.THINGIES_NS + "anchor:TestTypes:"
				+ Identifiers.encodeKey("Explicit task");
		check(has(statements, task, type, Namespaces.WORKSHOP_NS + "Task"),
				"heading :SUBJECT_TYPE: outranks the file directive");
		check(!has(statements, task, type, project),
				"exactly one declared type");
		
		String print = Identifiers.printsIri("20261109T1000-KM");
		check(has(statements, print, type, project)
				&& !has(statements, print, type, Namespaces.WORKSHOP_NS + "PrintEvent"),
				"a statused print slug becomes whatever the file says it is");
		
		String drawer = Namespaces.THINGIES_NS + "anchor:TestTypes:"
				+ Identifiers.encodeKey("Ruled print");
		check(!statements.toString().contains(drawer)
				&& statements.toString().contains(print),
				"print-slug identity survives the retype");
		String plainAnchor = Namespaces.THINGIES_NS + "anchor:TestTypes:"
				+ Identifiers.encodeKey("Drawer without status");
		check(has(statements, plainAnchor, type, Namespaces.WORKSHOP_NS + "Anchor"),
				"no keyword means no promotion; the row's guess stands");
		check(has(statements, plainAnchor,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.DCTERMS_NS + "created"),
				Literal.of("2026-11", Namespaces.XSD_GYEAR_MONTH).toString()),
				":CREATED: lands on dcterms:created exactly like TEF's created:");
		check(!statements.toString().contains(Identifiers.encodeKey("Untyped section")),
				"section headings stay skipped");
		check(reportHas(report, "conflict", "anchor", "SUBJECT_TYPE"),
				"differing duplicate declarations conflict on the fix list");
		
		// Bad file-level directives report once, at their own lines.
		String bogusText =
				"#+TITLE: Bogus Types Plan\n"
				+ "#+TOGETL-FILE-ID: tag:nuke24.net,2026-11:togetl:sources:TestBogusTypes\n"
				+ "#+TOGETL-SUBJECT-TYPE: tag:nuke24.net,2026-11:workshop:Task\n"
				+ "#+TOGETL-TODO-SUBJECT-TYPE: not a valid uri\n"
				+ "#+TODO: COULDDO(c) | DONE(d)\n"
				+ "* COULDDO Bogus heading\n"
				+ "* DONE Bad closed date\n"
				+ "CLOSED: [2026-11-03 Tueday 14:22]\n"
				+ ":PROPERTIES:\n"
				+ ":SUBJECT_TYPE: workshop:Task\n"
				+ ":SUBJECT_TYPE: tag:nuke24.net,2026-11:workshop:Task\n"
				+ ":END:\n"
				+ "* TODO Invalid second type\n"
				+ ":PROPERTIES:\n"
				+ ":CUSTOM_ID: M4909T-900\n"
				+ ":SUBJECT_TYPE: workshop:Task\n"
				+ ":SUBJECT_TYPE: not a uri\n"
				+ ":END:\n";
		byte[] bogusBytes = bogusText.getBytes(StandardCharsets.UTF_8);
		net.nuke24.togetl.etl.BlobInfo bogusBlob =
				net.nuke24.togetl.etl.BlobInfo.of(bogusBytes);
		ImportReport bogusReport = new ImportReport();
		final List<Statement> bogusStatements = new ArrayList<Statement>();
		net.nuke24.togetl.dialect.Dialects.org(net.nuke24.togetl.dialect.Dialect.TOGPROJECTORG).map(
				orgRead(bogusBytes),
				DocumentImport.of(bogusBlob.withUri(bogusBlob.getSha1Uri()), "org",
						net.nuke24.togetl.Version.ORG_PARSER_VERSION,
						net.nuke24.togetl.Version.VOCAB_VERSION,
						"TOGProjectOrg",
						"tag:nuke24.net,2026-11:togetl:sources:TestBogusTypes",
						"bogus.org", null),
				new net.nuke24.togetl.rdf.StatementConsumer() {
					@Override
					public void accept(Statement statement) {
						bogusStatements.add(statement);
					}
				}, bogusReport);
		check(reportHas(bogusReport, "invalid-iri", "", "TOGETL-TODO-SUBJECT-TYPE"),
				"malformed class declared once at the directive, not per heading");
		check(reportHas(bogusReport, "unmapped-field", "", "TOGETL-SUBJECT-TYPE"),
				"a typo'd directive name surfaces on the report");
		check(reportHas(bogusReport, "unparsed-value", "anchor", "CLOSED"),
				"malformed CLOSED timestamp reports unparsed-value instead of vanishing");
		check(!reportHas(bogusReport, "conflict", "anchor", "SUBJECT_TYPE"),
				"equivalent CURIE and full-URI :SUBJECT_TYPE: spellings do not conflict");
		check(reportHas(bogusReport, "invalid-iri", "m4909t", "SUBJECT_TYPE")
				&& !reportHas(bogusReport, "conflict", "m4909t", "SUBJECT_TYPE"),
				"malformed second :SUBJECT_TYPE: reports invalid-iri, not conflict");
		String bogusSubject = Namespaces.THINGIES_NS + "anchor:TestBogusTypes:"
				+ Identifiers.encodeKey("Bogus heading");
		check(has(bogusStatements, bogusSubject, Namespaces.RDF_TYPE,
				Namespaces.WORKSHOP_NS + "Anchor"),
				"an invalid file declaration degrades to the row's guess");
	}
	
	/** TSVFileManifestV1 format parsing, spec examples verbatim where possible. */
	private static void testManifestReader() throws Exception {
		String text =
				"#format http://ns.nuke24.net/Formats/TSVFileManifestV1\n"
				+ "# a comment\n"
				+ "\n"
				+ "foo/bar/helloworld.txt\turn:bitprint:SQ5HALIG6NCZTLXB7DNI56PXFFQDDVUZ.276TET7NAXG7FVCDQWOENOX4VABJSZ4GBV7QATQ\tdata:,Hello,%20world!\n"
				+ "urn:bitprint:SQ5HALIG6NCZTLXB7DNI56PXFFQDDVUZ.276TET7NAXG7FVCDQWOENOX4VABJSZ4GBV7QATQ\tdata:,Hello,%20world!\n"
				+ "urn:bitprint:SQ5HALIG6NCZTLXB7DNI56PXFFQDDVUZ.276TET7NAXG7FVCDQWOENOX4VABJSZ4GBV7QATQ\t: bz:fileLength @ 13\n"
				+ "hello%20world.txt\tdata:,Hello,%20world!\t: bz:fileLength @ 13 : dc:modified @ 1646098188\n"
				+ "broken/metadata.png\turn:bitprint:X.Y\t: dangling @\n"
				+ "file://couch/root/abs/p1.png\turn:bitprint:QQQQAAAAWWWWEEEEFFFFGGGGDDDDHHHHKKKKLLLLOOOONNNNPPPP\t: dc:modified @ 1700000000000\n"
				+ "misc/a+b.png\turn:bitprint:BBBBCCCCDDDDEEEEFFFFGGGGHHHHIIIIJJJJKKKKLLLLMMMMNNNNOOOO\t\n";
		net.nuke24.togetl.manifest.ManifestDocument doc =
				net.nuke24.togetl.manifest.ManifestReader.read(new java.io.ByteArrayInputStream(
						text.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
		java.util.List<net.nuke24.togetl.manifest.ManifestEntry> entries = doc.getEntries();
		check(entries.size() == 7, "blank/comment lines skipped, all data lines kept: " + entries.size());
		net.nuke24.togetl.manifest.ManifestEntry first = entries.get(0);
		assertEquals("foo/bar/helloworld.txt", first.getPath(), "path token");
		check(first.getContentUri() != null && first.getContentUri().startsWith("urn:bitprint:SQ5"),
				"first URI is content URI");
		check("data:,Hello,%20world!".equals(first.getInlineUri()),
				"data: URI kept as inline content, not identity");
		check(entries.get(1).getPath() == null
				&& entries.get(1).getContentUri().startsWith("urn:bitprint:"),
				"nameless line: URI is the entry's content URI");
		check(!entries.get(2).getMetadata().isEmpty()
				&& "13".equals(entries.get(2).getMetadata().get(0).value)
				&& "bz:fileLength".equals(entries.get(2).getMetadata().get(0).property),
				"metadata pairs parsed");
		assertEquals("hello world.txt", entries.get(3).getPath(), "percent-decoded path");
		assertEquals("hello%20world.txt", entries.get(3).getRawPath(), "raw path preserved");
		check(entries.get(3).getMetadata().size() == 2, "two colon-separated metadata pairs");
		check(!doc.getDiagnostics().isEmpty(), "dangling metadata value diagnosed, not guessed");
		net.nuke24.togetl.manifest.ManifestEntry abs = entries.get(5);
		check("file://couch/root/abs/p1.png".equals(abs.getLocationUri())
				&& abs.getContentUri() != null && abs.getContentUri().startsWith("urn:bitprint:QQQQ"),
				"absolute URI column names the entry, hash URN stays the blob identity");
		// Paths are percent-encoded, not form-encoded: '+' is data, never space.
		assertEquals("misc/a+b.png", entries.get(6).getPath(),
				"literal '+' in a path component survives decoding");
	}
		// signature recognition is Format.signal's job now; see
		// testInterpretationResolution for the manifest #format dispatch
	
	/** The parts-rendering manifest scan over one fixture document. */
	private static void testManifestDialects() throws Exception {
		String text =
				"#format http://ns.nuke24.net/Formats/TSVFileManifestV1\n"
				+ "alemencase/back-panel/p1485.png\turn:bitprint:VCBUMRGE2N7SK7HZW5QGLG2WGGFDLWQ2.WTBEW6XPH3JFVKSC5GWIYUC3N4IESYWD6CXWM4A\t: dc:modified @ 1721143409000 : bz:fileLength @ 5651\n"
				+ "togridpile/p1840-v2.23.6-v3.png\turn:bitprint:AAAABBBBCCCCDDDDEEEEFFFFGGGGHHHHIIIIJJJJKKKKLLLLMMMMNNNN\t: bz:fileLength @ 123\n"
				+ "misc/oneandaquarter-v3-fn32-render.png\turn:bitprint:ZZZZYYYYXXXXWWWWVVVVUUUUTTTTSSSSRRRRQQQQPPPOOOONNNN\t\n"
				+ "file://couch/root/abs/p1.png\turn:bitprint:QQQQAAAAWWWWEEEEFFFFGGGGDDDDHHHHKKKKLLLLOOOONNNNPPPP\t: dc:modified @ 1700000000000\n";
		byte[] bytes = text.getBytes(java.nio.charset.StandardCharsets.UTF_8);
		net.nuke24.togetl.manifest.ManifestDocument doc =
				net.nuke24.togetl.manifest.ManifestReader.read(new java.io.ByteArrayInputStream(bytes));
		net.nuke24.togetl.etl.BlobInfo blob =
				net.nuke24.togetl.etl.BlobInfo.of(bytes);
		DocumentImport source = DocumentImport.of(
				blob.withUri(blob.getSha1Uri()), "manifest",
				net.nuke24.togetl.Version.MANIFEST_PARSER_VERSION, "vocab/1", "Parts",
				"tag:nuke24.net,2026-11:togetl:sources:TestManifest", "test.manifest", null);
		
		String urn1 = "urn:bitprint:VCBUMRGE2N7SK7HZW5QGLG2WGGFDLWQ2.WTBEW6XPH3JFVKSC5GWIYUC3N4IESYWD6CXWM4A";

		// parts-rendering scan: p####* files feed the existing parts mapping
		final List<Statement> renderings = new ArrayList<Statement>();
		ImportReport report = new ImportReport();
		net.nuke24.togetl.dialect.Dialects.manifest(net.nuke24.togetl.dialect.Dialect.PARTS).map(
				doc, source, new net.nuke24.togetl.rdf.StatementConsumer() {
					@Override
					public void accept(Statement statement) {
						renderings.add(statement);
					}
				}, report);
		// identity layering: blob URNs carry only derivable claims; the
		// mtime stays off them even through the rendering scan
		check(!has(renderings, urn1, Namespaces.DCTERMS_MODIFIED,
						Literal.of("1721143409000", Namespaces.XSD_INTEGER).toString()),
				"dc:modified is about the file entry, never the blob URN");
		String part = Namespaces.PARTS3D_PARTS_NS + "1485";
		String expectedUrl = "http://picture-files.nuke24.net/uri-res/raw/" + urn1 + "/p1485.png";
		check(has(renderings, part,
				net.nuke24.togetl.rdf.IRI.of("tag:nuke24.net,2026-11:3dparts:openscadRendering"),
				expectedUrl),
				"p1485.png -> <part p1485> 3dparts:openscadRendering <picture-files URL>");
		check(has(renderings, Namespaces.PARTS3D_PARTS_NS + "1840",
				net.nuke24.togetl.rdf.IRI.of("tag:nuke24.net,2026-11:3dparts:openscadRendering"),
				"http://picture-files.nuke24.net/uri-res/raw/"
				+ "urn:bitprint:AAAABBBBCCCCDDDDEEEEFFFFGGGGHHHHIIIIJJJJKKKKLLLLMMMMNNNN"
				+ "/p1840-v2.23.6-v3.png"),
				"suffix-spelling renderings join the base part (p1840-v2.23.6 -> p1840)");
		check(!renderings.toString().contains("oneandaquarter"),
				"non-part names skipped by the scan");
		check(reportHas(report, "unmapped-entry-type", "manifest-entry-unmatched", ""),
				"skipped non-part entries are counted in the report");
	}
	
	private static void testImportReportToStderr() throws Exception {
		Path dir = tempDir();
		Path input = dir.resolve("data.tef");
		Files.write(input, ("=part p1\nname: Widget\nmystery: x\n").getBytes(StandardCharsets.UTF_8));
		Path out = dir.resolve("o.togetltsv");
		java.io.ByteArrayOutputStream errBuf = new java.io.ByteArrayOutputStream();
		java.io.PrintStream originalErr = System.err;
		try {
			System.setErr(new java.io.PrintStream(errBuf, true, "UTF-8"));
			assertEquals(0, ImportCommand.run(new String[] {
					"--input", input.toString(), "--output", out.toString(),
					"--source-uri", "file:///data.tef", "--dialect", "Parts",
					"--report", "-",
			}), "report-to-stderr run exit code");
		} finally {
			System.setErr(originalErr);
		}
		String err = errBuf.toString("UTF-8");
		check(err.contains("unmapped-field\tpart\tmystery"), "report TSV reached stderr");
		check(err.contains("# Imported"), "chatter is '# '-prefixed when the report shares stderr");
		// the stream file itself must be pure TOGETLTSV (no report contamination)
		String stream = new String(Files.readAllBytes(out), StandardCharsets.UTF_8);
		for (String line : stream.split("\n")) {
			check(line.isEmpty() || line.startsWith("#") || line.split("\t").length >= 1,
					"stdout stream untouched by the report");
			if (!line.isEmpty() && !line.startsWith("#")) {
				check(!line.contains("unmapped-field\t"), "report rows absent from the output stream");
			}
		}
		// regression for the tracked "./-" fluke (Dec 3): no file named "-" may appear
		check(!new java.io.File("-").exists(), "--report=- must not create a literal '-' file");
	}
	
	private static void testRDFExporter() throws Exception {
		java.io.StringWriter nt = new java.io.StringWriter();
		net.nuke24.togetl.togetltsv.RDFExporter e1 =
				new net.nuke24.togetl.togetltsv.RDFExporter(nt, "nt", Namespaces.newAliasTable());
		e1.write(new Statement(DOC, SourcePosition.atOffset(2, 0), IRI.of(PART), IRI.of(TOGETL + "count"),
				Literal.of("42", IRI.of(XSD + "integer"))));
		e1.write(new Statement(DOC, SourcePosition.atOffset(3, 0), IRI.of(PART), IRI.of(TOGETL + "body"),
				Literal.of("Note\nhere", null, "text/org")));
		e1.finish();
		String expected =
				"<" + PART + "> <" + TOGETL + "count> \"42\"^^<" + XSD + "integer> .\n"
				+ "<" + PART + "> <" + TOGETL + "body> <data:text/org,Note%0Ahere> .\n";
		assertEquals(expected, nt.toString(), "n-triples output");
		
		java.io.StringWriter nq = new java.io.StringWriter();
		net.nuke24.togetl.togetltsv.RDFExporter e2 =
				new net.nuke24.togetl.togetltsv.RDFExporter(nq, "nq", Namespaces.newAliasTable());
		e2.write(new Statement(DOC, SourcePosition.atOffset(2, 0), IRI.of(PART), IRI.of(RDF + "type"),
				BlankNode.of("b7")));
		e2.finish();
		assertEquals("<" + PART + "> <" + RDF + "type> _:b7 <" + DOC + "> .\n",
			nq.toString(), "n-quads: source becomes the graph");
		
		java.io.StringWriter ttl = new java.io.StringWriter();
		net.nuke24.togetl.togetltsv.RDFExporter e3 =
				new net.nuke24.togetl.togetltsv.RDFExporter(ttl, "ttl", Namespaces.newAliasTable());
		e3.write(new Statement("-", SourcePosition.atOffset(0, 0), IRI.of(PART), IRI.of(TOGETL + "count"),
				Literal.of("42", IRI.of(XSD + "integer"))));
		e3.finish();
		check(ttl.toString().contains("togetl:count \"42\"^^xsd:integer ."),
				"turtle compresses via alias table: " + ttl);
		check(!ttl.toString().contains("\nGRAPH"), "default graph has no GRAPH block");
		
		java.io.StringWriter ttl2 = new java.io.StringWriter();
		net.nuke24.togetl.togetltsv.RDFExporter e4 =
				new net.nuke24.togetl.togetltsv.RDFExporter(ttl2, "ttl", Namespaces.newAliasTable());
		e4.write(new Statement(DOC, SourcePosition.atOffset(0, 0),
				IRI.of("tag:nuke24.net,2026-11:3dparts:Thing"), IRI.of(TOGETL + "x"),
				IRI.of("tag:nuke24.net,2026-11:3dparts:Y")));
		e4.finish();
		check(ttl2.toString().contains("@prefix p-3dparts: <tag:nuke24.net,2026-11:3dparts:> ."),
				"digit-start alias prefix is sanitized for Turtle: " + ttl2);
		check(!ttl2.toString().contains("@prefix 3dparts:"),
				"invalid bare-digit prefix never declared: " + ttl2);
		
		java.io.StringWriter ttl3 = new java.io.StringWriter();
		net.nuke24.togetl.togetltsv.RDFExporter e5 =
				new net.nuke24.togetl.togetltsv.RDFExporter(ttl3, "ttl", Namespaces.newAliasTable());
		e5.write(new Statement(DOC, SourcePosition.atOffset(0, 0), IRI.of(PART), IRI.of(TOGETL + "x"),
				IRI.of("x-git-object:039bb#CableBoltDown0.scad#mode=cap")));
		e5.finish();
		check(ttl3.toString().contains("<x-git-object:039bb#CableBoltDown0.scad%23mode=cap>"),
				"IRIs with PN_LOCAL-illegal chars stay absolute, extra '#' escaped: " + ttl3);
		check(!ttl3.toString().contains("@prefix ns-039bb"),
				"prefix declared only when a usable qname exists: " + ttl3);
		
		java.io.StringWriter flat = new java.io.StringWriter();
		net.nuke24.togetl.togetltsv.RDFExporter e6 =
				new net.nuke24.togetl.togetltsv.RDFExporter(flat, "ttl", Namespaces.newAliasTable(), true);
		e6.write(new Statement(DOC, SourcePosition.atOffset(0, 0), IRI.of(PART), IRI.of(TOGETL + "count"),
				Literal.of("42", IRI.of(XSD + "integer"))));
		e6.write(new Statement("tag:nuke24.net,2026-11:togetl:document-import:other", SourcePosition.atOffset(1, 0),
				IRI.of(PART), IRI.of(TOGETL + "count"), Literal.of("42", IRI.of(XSD + "integer"))));
		e6.finish();
		String flatText = flat.toString();
		check(!flatText.contains("GRAPH"), "flatten emits no GRAPH blocks");
		int qnameCount = flatText.split("togetl:count", -1).length - 1;
		check(qnameCount == 1, "flatten deduplicates cross-graph duplicates: " + flatText);
		
		java.io.StringWriter owl = new java.io.StringWriter();
		net.nuke24.togetl.togetltsv.RDFExporter e7 =
				new net.nuke24.togetl.togetltsv.RDFExporter(owl, "owl", Namespaces.newAliasTable());
		e7.write(new Statement(DOC, SourcePosition.atOffset(0, 0), IRI.of(PART), Namespaces.RDF_TYPE,
				IRI.of(Namespaces.RDFS_NS + "Class")));
		e7.write(new Statement(DOC, SourcePosition.atOffset(1, 0), IRI.of(PART), IRI.of(Namespaces.RDFS_NS + "subClassOf"),
				IRI.of("http://www.w3.org/ns/prov#Activity")));
		e7.write(new Statement(DOC, SourcePosition.atOffset(2, 0), IRI.of(PART), IRI.of(TOGETL + "count"),
				Literal.of("3")));
		e7.finish();
		String owlText = owl.toString();
		check(owlText.contains("owl:Class"), "rdfs:Class recast as owl:Class: " + owlText);
		check(owlText.contains("prov:Activity") || owlText.contains("http://www.w3.org/ns/prov#Activity"),
				"subclass target kept");
		check(!owlText.contains("togetl:count"), "instance statements dropped");
		check(!owlText.contains("GRAPH"), "owl output is default-graph");
		check(owlText.contains("owl:Ontology"), "ontology declaration header present");
		
		java.io.StringWriter owl2 = new java.io.StringWriter();
		net.nuke24.togetl.togetltsv.RDFExporter e8 =
				new net.nuke24.togetl.togetltsv.RDFExporter(owl2, "owl", Namespaces.newAliasTable());
		e8.write(new Statement(DOC, SourcePosition.atOffset(0, 0), IRI.of(PART), Namespaces.RDF_TYPE,
				IRI.of(Namespaces.RDFS_NS + "Class")));
		e8.write(new Statement(DOC, SourcePosition.atOffset(1, 0), IRI.of(PART),
				IRI.of(Namespaces.GENERAL_NS + "shortDescription"), Literal.of("a part")));
		e8.finish();
		check(owl2.toString().contains("rdfs:comment"),
				"vocab short-description promoted to rdfs:comment: " + owl2);
		
		java.io.StringWriter proxied = new java.io.StringWriter();
		java.util.List<String[]> pairs = new java.util.ArrayList<String[]>();
		pairs.add(new String[] {"tag:nuke24.net,2026-11:", "http://ns.nuke24.net/prox/"});
		net.nuke24.togetl.togetltsv.RDFExporter e9 =
				new net.nuke24.togetl.togetltsv.RDFExporter(proxied, "ttl",
						Namespaces.newAliasTable(), false, pairs);
		e9.write(new Statement(DOC, SourcePosition.atOffset(0, 0), IRI.of(PART), IRI.of(TOGETL + "count"),
				Literal.of("42", IRI.of(XSD + "integer"))));
		e9.finish();
		String px = proxied.toString();
		check(px.contains("@prefix togetl: <http://ns.nuke24.net/prox/togetl:>"),
				"alias namespace proxied in declaration: " + px);
		check(!px.contains("tag:nuke24.net,2026-11"), "no tag: survives the proxy: " + px);
		check(px.contains("togetl:count \"42\"^^xsd:integer"),
				"qnames still used through the proxy: " + px);
	}
	
	private static void testAsWrittenNotes() throws Exception {
		// The `asWritten=` note is the contract behind AGENTS.md's
		// "legacy spellings warn, never silently" rule; pin parse + emission.
		List<String> lines = Arrays.asList(
				"#entry",
				"entryType\tsubjectTemplate\ttype\tnote",
				"quirk\t${value}\tgeneral:Category\tasWritten=quirk",
				"#field",
				"field\tentryType\theader\tpredicate\tvalueParser\tcardinality\tnote",
				"field\tquirk\told-key\tgeneral:name\tplain\t1\tasWritten=old-key");
		MappingTable table = MappingTable.parse("dsl-test", lines);
		assertEquals("quirk", table.entryRule("quirk").getAsWritten(), "entry note parsed");
		assertEquals("old-key", table.fieldRule("quirk", "old-key").getAsWritten(), "field note parsed");
		
		DocumentImport source = DocumentImport.of(BlobInfo.of("=quirk thing\nold-key: Name\n".getBytes(StandardCharsets.UTF_8)).withUri("https://example.com/dsl.tef"), "tef", "test/1", "vocab/1");
		ImportReport report = new ImportReport();
		MappingTEFDialect dialect = new MappingTEFDialect("dsl-test", table);
		List<Statement> statements = collect(dialect,
				"=quirk thing\nold-key: Name\n".getBytes(StandardCharsets.UTF_8), source, report);
		check(has(statements, "thing", Namespaces.TOGETL_AS_WRITTEN, Literal.of("quirk").toString()),
				"entry asWritten statement emitted");
		check(has(statements, "thing", Namespaces.TOGETL_AS_WRITTEN, Literal.of("old-key").toString()),
				"field asWritten statement emitted");
		check(reportHas(report, "as-written-entry", "quirk", ""), "entry note reported");
		check(reportHas(report, "as-written-field", "quirk", "old-key"), "field note reported");
	}
	
	private static void testMappingTableGuards() {
		// tef:content-type is dialect-handled: a table row for it would be
		// silently dead, so table loading must refuse it outright.
		List<String> dead = Arrays.asList(
				"#entry",
				"entryType\tsubjectTemplate\ttype\tnote",
				"part\t${value}\tgeneral:Category\t",
				"#field",
				"field\tentryType\theader\tpredicate\tvalueParser\tcardinality\tnote",
				"field\t*\ttef:content-type\ttogetl:contentType\tplain\t1\t");
		try {
			MappingTable.parse("dead-test", dead);
			check(false, "mapping tef:content-type should be refused");
		} catch (IllegalArgumentException expected) {
			check(expected.getMessage().contains("tef:content-type"), "refusal names the header");
		}
		// A mistyped note option changes nothing silently; the load must
		// refuse it (barely prose tokens without '=' stay free-form).
		List<String> badNote = Arrays.asList(
				"#entry",
				"entryType\tsubjectTemplate\ttype\tnote",
				"part\t${value}\tgeneral:Category\t",
				"#field",
				"field\tentryType\theader\tpredicate\tvalueParser\tcardinality\tnote",
				"field\t*\tnum\tgeneral:name\tplain\t1\tbare-observe yes bares=never");
		try {
			MappingTable.parse("badnote", badNote);
			check(false, "typo note options should be refused");
		} catch (IllegalArgumentException expected) {
			check(expected.getMessage().contains("bares="),
					"refusal names the offending token");
		}
		// Stray tab-separated columns after note must fail rather than
		// silently dropping note options like bare=observe.
		List<String> extraEntryCol = Arrays.asList(
				"#entry",
				"entryType\tsubjectTemplate\ttype\tnote",
				"task\t${notesIri}\tworkshop:Task\tcontent=sioc:content\tcontent=description");
		try {
			MappingTable.parse("extraentry", extraEntryCol);
			check(false, "extra entry columns should fail table load");
		} catch (IllegalArgumentException expected) {
			check(expected.getMessage().contains("too many columns"),
					"extra entry column error explains why");
		}
		List<String> extraFieldCol = Arrays.asList(
				"#entry",
				"entryType\tsubjectTemplate\ttype\tnote",
				"part\t${value}\tgeneral:Category\t",
				"#field",
				"field\tentryType\theader\tpredicate\tvalueParser\tcardinality\tnote",
				"field\t*\tstatus\tgeneral:status\tobservation\t*\tresult=plain\tbare=observe");
		try {
			MappingTable.parse("extrafield", extraFieldCol);
			check(false, "extra field columns should fail table load");
		} catch (IllegalArgumentException expected) {
			check(expected.getMessage().contains("too many columns"),
					"extra field column error explains why");
		}
		// Unknown valueParser names must fail at table load, not at emission.
		List<String> badParser = Arrays.asList(
				"#entry",
				"entryType\tsubjectTemplate\ttype\tnote",
				"part\t${value}\tgeneral:Category\t",
				"#field",
				"field\tentryType\theader\tpredicate\tvalueParser\tcardinality\tnote",
				"field\t*\tnum\tgeneral:name\tnumbr\t1\t");
		try {
			MappingTable.parse("badparser", badParser);
			check(false, "unknown valueParser should fail table load");
		} catch (IllegalArgumentException expected) {
			check(expected.getMessage().contains("numbr"), "unknown parser names the value");
		}
		// AGENTS.md: "-ref" representation suffixes must not reach predicates.
		for (String tableName : Arrays.asList("Parts", "Namespaces")) {
			MappingTable table = MappingTable.load(tableName);
			for (net.nuke24.togetl.mapping.FieldRule rule : table.getFieldRules()) {
				String local = rule.getPredicate();
				local = local.substring(local.lastIndexOf(':') + 1);
				check(!local.endsWith("Ref") && !local.endsWith("-ref"),
						table.getName() + ": predicate keeps no -ref suffix: " + rule.getPredicate());
			}
		}
	}
	
	private static void testIndividualNamingInvariant() {
		// Round-11 naming rule, enforced: we-minted individual NAMES are
		// capitalized; directory segments are NOT a rule (togetl: dirs are
		// singular; owner-named spaces keep their chosen spelling). This
		// pins the current surface so any change is intentional.
		for (net.nuke24.togetl.dialect.Dialect d : net.nuke24.togetl.dialect.Dialect.values()) {
			String uri = d.getUri();
			check(uri.startsWith("tag:nuke24.net,2026-11:togetl:dialects:")
							&& nameFor(uri) != null,
					"dialect URI under the plural dialects directory: " + uri);
			String individual = uri.substring(uri.lastIndexOf(':') + 1);
			// "Capitalized" in the owner's sense: not lowercase. Digits are
			// legal openers (3DPrintingLog reads as a name, not a version).
			check(!individual.isEmpty() && !Character.isLowerCase(individual.charAt(0)),
					"dialect individual is not lowercase: " + uri);
		}
		check(Identifiers.documentImportIri("urn:sha1:ABC", "tef", "Parts", "test/1", "vocab/1")
						.startsWith(Namespaces.TOGETL_NS + "document-imports:"),
				"document-imports directory plural per round-12 rule");
		check(Identifiers.observationIri("urn:x", "tag:y", "", "v")
						.startsWith(Namespaces.TOGETL_NS + "observations:"),
				"observations directory plural");
		check(Identifiers.notesIri("2026-01-02-x").startsWith(Namespaces.NOTES_NS),
				"notes: individual space pinned (owner-chosen plural stands)");
	}
	
	private static String nameFor(String dialectUri) {
		try {
			return net.nuke24.togetl.dialect.Dialects.resolve(dialectUri).getBasicName();
		} catch (IllegalArgumentException e) {
			return null;
		}
	}
	
	private static void testDialectUris() {
		String uri = net.nuke24.togetl.dialect.Dialect.PARTS.getUri();
		assertEquals("tag:nuke24.net,2026-11:togetl:dialects:Parts", uri, "dialect URI shape");
		boolean rejected = false;
		try {
			net.nuke24.togetl.dialect.Dialects.resolve(
					"tag:nuke24.net,2026-11:togetl:dialect:parts");
		} catch (IllegalArgumentException gone) {
			rejected = true;
		}
		check(rejected, "legacy lowercase singular dialect URI no longer resolves");
		assertEquals(net.nuke24.togetl.dialect.Dialect.PARTS,
				net.nuke24.togetl.dialect.Dialects.resolve(uri), "resolve accepts a URI");
		assertEquals(net.nuke24.togetl.dialect.Dialect.PARTS,
				net.nuke24.togetl.dialect.Dialects.resolve("Parts"), "resolve accepts a name");
		assertEquals(net.nuke24.togetl.dialect.Dialect.PARTS,
				net.nuke24.togetl.dialect.Dialects.resolve("  " + uri + " "),
				"resolve trims");
		try {
			net.nuke24.togetl.dialect.Dialects.resolve("tag:nuke24.net,2026-11:togetl:dialect:nope");
			check(false, "unknown dialect URI should throw");
		} catch (IllegalArgumentException expected) {
			check(expected.getMessage().contains("nope"), "unknown dialect URI names the value");
		}
		try {
			net.nuke24.togetl.dialect.Dialects.resolve("nope");
			check(false, "unknown dialect name should throw");
		} catch (IllegalArgumentException expected) {
			check(expected.getMessage().contains("nope"), "unknown dialect name is reported");
		}
		check(net.nuke24.togetl.dialect.Dialects.tef(net.nuke24.togetl.dialect.Dialect.PARTS) != null, "Dialects.tef() builds a dialect");
		check(FormatAndDialect.resolve(null, Format.TEF, Dialect.TOGPROJECTORG).format() == net.nuke24.togetl.dialect.Format.ORG,
				"single-format dialect overrides a weak signal");
		boolean manifestSignalSticks = FormatAndDialect.resolve(
			Format.MANIFEST,null, Dialect.PARTS
		).format() == Format.MANIFEST;
		check(manifestSignalSticks, "the #format signal selects the Parts reading");
		try {
			net.nuke24.togetl.dialect.FormatAndDialect.resolve(
					net.nuke24.togetl.dialect.Format.MANIFEST,
					null,
					net.nuke24.togetl.dialect.Dialect.NAMESPACES);
			check(false, "manifest format not valid for TEF-only dialect");
		} catch (IllegalArgumentException expected) {
			check(true, "manifest format not valid for TEF-only dialect");
		}
		check(net.nuke24.togetl.dialect.Dialect.PARTS.getSupportedFormats().size() == 2,
				"Parts reads two formats");
		boolean partsManifest = net.nuke24.togetl.dialect.Dialect.PARTS.getSupportedFormats().contains(
				net.nuke24.togetl.dialect.Format.MANIFEST);
		check(partsManifest, "Parts spans TEF and manifest");
		try {
			net.nuke24.togetl.dialect.Dialects.org(net.nuke24.togetl.dialect.Dialect.PARTS);
			check(false, "Dialects.org() should refuse a non-Org dialect");
		} catch (IllegalArgumentException expected) {
			check(expected.getMessage().contains("not an Org dialect"),
					"family refusal is named in the message");
		}
		try {
			net.nuke24.togetl.dialect.Dialects.tef(net.nuke24.togetl.dialect.Dialect.TOGPROJECTORG);
			check(false, "Dialects.tef() should refuse an Org dialect");
		} catch (IllegalArgumentException expected) {
			check(true, "single-format dialects refuse the wrong family");
		}
		// URI matching is exact: trailing segments of unrelated URIs must
		// not be read as dialects (a sources: entity sharing a name).
		String[] hijacks = {
				"urn:whatever:Parts",
				"tag:nuke24.net,2026-11:togetl:sources:Parts",
				"tag:nuke24.net,2026-11:togetl:dialect:Parts",
		};
		for (String uriish : hijacks) {
			boolean refused = false;
			try {
				net.nuke24.togetl.dialect.Dialects.resolve(uriish);
			} catch (IllegalArgumentException expected) {
				refused = true;
			}
			check(refused, "only canonical dialects: URIs resolve: " + uriish);
		}
		check("3DPrintingLog".equals(net.nuke24.togetl.dialect.Dialect.PRINTING3DLOG.getBasicName())
						&& net.nuke24.togetl.dialect.Dialect.PRINTING3DLOG
								== net.nuke24.togetl.dialect.Dialects.resolve(
										net.nuke24.togetl.dialect.Dialect.PRINTING3DLOG.getUri()),
				"alias name round-trips through its own URI");
	}
	
	
	private static void testInterpretationResolution() throws Exception {
		Path dir = tempDir();
		// (a) undeclared TEF stream, no --dialect: refused per file
		Path plain = dir.resolve("plain.tef");
		Files.write(plain, ("=part p1\nname: Widget\n").getBytes(StandardCharsets.UTF_8));
		Path out = dir.resolve("out.togetltsv");
		Path rep = dir.resolve("report.tsv");
		assertEquals(1, ImportCommand.run(new String[] {
				"--input", plain.toString(), "--output", out.toString(),
				"--derive-source-uri", "bitprint", "--report", rep.toString(),
		}), "no-dialect run must fail");
		check(!Files.exists(out) || new String(Files.readAllBytes(out),
						StandardCharsets.UTF_8).isEmpty(),
				"refused input contributes no statements");

		// (b) the file declares its dialect: no flag needed
		Path declared = dir.resolve("declared.tef");
		Files.write(declared, ("togetl:source-dialect: tag:nuke24.net,2026-11:togetl:dialects:Parts\n"
				+ "\n=part p1\nname: Widget\n").getBytes(StandardCharsets.UTF_8));
		Path out2 = dir.resolve("out2.togetltsv");
		assertEquals(0, ImportCommand.run(new String[] {
				"--input", declared.toString(), "--output", out2.toString(),
				"--derive-source-uri", "bitprint",
		}), "declared dialect must import");
		String stream2 = new String(Files.readAllBytes(out2), StandardCharsets.UTF_8);
		check(stream2.contains("name"), "declared Parts import mapped the name header");

		// (c) --dialect beats a differing declaration; report records it
		Path conflict = dir.resolve("conflict.tef");
		Files.write(conflict, ("togetl:source-dialect: tag:nuke24.net,2026-11:togetl:dialects:BinTypes\n"
				+ "\n=part p1\nname: Widget\n").getBytes(StandardCharsets.UTF_8));
		Path out3 = dir.resolve("out3.togetltsv");
		Path rep3 = dir.resolve("report3.tsv");
		assertEquals(0, ImportCommand.run(new String[] {
				"--input", conflict.toString(), "--output", out3.toString(),
				"--dialect", "Parts", "--derive-source-uri", "bitprint",
				"--report", rep3.toString(),
		}), "CLI dialect supersedes the declaration");
		String rep3text = new String(Files.readAllBytes(rep3), StandardCharsets.UTF_8);
		check(!rep3text.contains("dialect-override"),
				"a superseded declaration needs no report row: the line stands in the bytes");

		// (d) manifest bytes with a nameless-ish extension: the #format
		// line alone selects the manifest reader
		Path blob = dir.resolve("blob.dat");
		Files.write(blob, (
				"#format http://ns.nuke24.net/Formats/TSVFileManifestV1\n"
				+ "togridpile/p1840.png\turn:bitprint:AAAABBBBCCCCDDDDEEEEFFFFGGGGHHHHIIIIJJJJKKKKLLLLMMMMNNNN\t\n"
				).getBytes(StandardCharsets.UTF_8));
		Path out4 = dir.resolve("out4.togetltsv");
		assertEquals(0, ImportCommand.run(new String[] {
				"--input", blob.toString(), "--output", out4.toString(),
				"--dialect", "Parts", "--derive-source-uri", "bitprint",
		}), "manifest must be recognized from its #format line alone");
		String stream4 = new String(Files.readAllBytes(out4), StandardCharsets.UTF_8);
		check(stream4.contains("openscadRendering"), "manifest rows scanned through Parts");

		// (e) filenames are meaningless: a markerless name still imports
		// when the document self-identifies by title; the identity
		// fallback mints from the stem, which is a name, not a date
		Path orgish = dir.resolve("nudge-stream.markdown");
		Files.write(orgish, ("#+TITLE: 2026-12-06 nudge\n"
				+ "** TODO Nudge the thing\nbody text\n").getBytes(StandardCharsets.UTF_8));
		Path out5 = dir.resolve("out5.togetltsv");
		assertEquals(0, ImportCommand.run(new String[] {
				"--input", orgish.toString(), "--output", out5.toString(),
				"--dialect", "TOGProjectOrg", "--derive-source-uri", "bitprint",
		}), "Org dialect must import a stream with any name");
		String stream5 = new String(Files.readAllBytes(out5), StandardCharsets.UTF_8);
		check(stream5.contains("anchor:nudge-stream:"), "stream parsed as Org");
		check(stream5.contains("2026-12-06"), "title dated the statuses");

		// (f) a bogus dialect URI in the file refuses that file only
		Path bad = dir.resolve("bad.tef");
		Files.write(bad, ("togetl:source-dialect: urn:whatever:Parts\n\n=part p1\n").getBytes(StandardCharsets.UTF_8));
		Path out6 = dir.resolve("out6.togetltsv");
		Path rep6 = dir.resolve("report6.tsv");
		java.io.ByteArrayOutputStream err6 = new java.io.ByteArrayOutputStream();
		java.io.PrintStream originalErr6 = System.err;
		int code6;
		try {
			System.setErr(new java.io.PrintStream(err6, true, "UTF-8"));
			code6 = ImportCommand.run(new String[] {
					"--input", bad.toString(), "--input", declared.toString(),
					"--output", out6.toString(), "--derive-source-uri", "bitprint",
					"--report", rep6.toString(),
			});
		} finally {
			System.setErr(originalErr6);
		}
		assertEquals(1, code6, "bad declaration must fail the run");
		check(err6.toString("UTF-8").contains("Unknown dialect URI: urn:whatever:Parts"
				+ " (a declared dialect must be the canonical dialects:<Name> URI)"),
				"the refusal names the bogus declaration and the canonical-URI rule");
		String stream6 = new String(Files.readAllBytes(out6), StandardCharsets.UTF_8);
		check(stream6.contains("name"), "sibling files survive one bad declaration");
		String rep6text = new String(Files.readAllBytes(rep6), StandardCharsets.UTF_8);
		check(!rep6text.contains("unknown-dialect"),
				"refusals speak on stderr, not in report rows");
	}

	private static void testMultiSinkOrder() throws Exception {
		final List<String> log = new ArrayList<String>();
		Sink<String> first = new Sink<String>() {
			@Override
			public void accept(Optional<String> item) {
				log.add("first:" + item.orElse("<end>"));
			}
		};
		Sink<String> second = new Sink<String>() {
			@Override
			public void accept(Optional<String> item) {
				log.add("second:" + item.orElse("<end>"));
			}
		};
		Sink<String> both = new MultiSink<String>(Arrays.asList(first, second));
		both.accept(Optional.of("a"));
		both.accept(Optional.of("b"));
		both.accept(Optional.<String>empty());
		assertEquals("[first:a, second:a, first:b, second:b, first:<end>, second:<end>]",
				log.toString(), "every target sees every item and the end, in order");
	}
	
	/**
	 * Pins the ReflistesqueParser tokenizer tree shapes. Infrastructure only:
	 * the corpus cases the ref/file interpreters will consume later, and
	 * the syntax boundaries (comma-without-space, spaced slashes, nested
	 * parens) that make the see-also tag-URI mangling impossible.
	 */
	private static void testReflistesqueTokenizer() throws Exception {
		Function<String, ReflistesqueNode> refs  = ReflistesqueParser.REF_LIST_PARSER;
		Function<String, ReflistesqueNode> files = ReflistesqueParser.FILE_PARSER;
		
		// A comma not followed by whitespace is never a list separator, so
		// RFC 4151 tag URIs (and p195,197,198-style shorthands) stay intact.
		assertEquals("VALUE[PHRASE(\"tag:nuke24.net,2026-11:notes:20261103-large-terrarium\")]",
			refs.apply("tag:nuke24.net,2026-11:notes:20261103-large-terrarium").toString(),
			"tag-URI comma doesn't split");
		assertEquals("VALUE[PHRASE(\"WSITEM-3408 p195,197,198\")]",
			refs.apply("WSITEM-3408 p195,197,198").toString(),
			"no-space shorthand is one phrase, for the interpreter to keep or expand");

		// Parens are legal URI characters too: only whitespace-preceded (or
		// leading) groups are comments. (The ';v=2' case fails to split both
		// because ')' isn't whitespace and the group isn't hoisted to a space.)
		assertEquals("VALUE[PHRASE(\"https://en.wikipedia.org/wiki/Grid_beam_(construction)\")]",
			refs.apply("https://en.wikipedia.org/wiki/Grid_beam_(construction)").toString(),
			"URI-embedded parens survive whole");
		assertEquals("VALUE[PHRASE(\"https://example.com/a(b);v=2\")]",
			refs.apply("https://example.com/a(b);v=2").toString(),
			"no hoisting, so no phantom whitespace before the URI semicolon either");

		assertEquals("VALUE[COMMA_LIST[PHRASE(\"p1541\"), PHRASE(\"p1542\"), PHRASE(\"p1543\")]]",
			refs.apply("p1541, p1542, p1543").toString(), "comma+space splits a list");
		assertEquals("VALUE[SLASH_LIST[PHRASE(\"p1248a\"), PHRASE(\"WSITEM-200773\")], PAREN_COMMENT(\"back\")]",
			refs.apply("p1248a / WSITEM-200773 (back)").toString(),
			"spaced slash list, trailing paren comment");
		assertEquals("VALUE[COMMA_LIST[PHRASE(\"a\"), SLASH_LIST[PHRASE(\"b\"), PHRASE(\"c\")], PHRASE(\"d\")]]",
			refs.apply("a, b / c, d").toString(), "slash groups nest inside comma items");
		// The Separator list is constructor data: a COMMA-only parser has no
		// slash level, so spaced slashes are just text inside one phrase.
		assertEquals("VALUE[PHRASE(\"a / b\")]",
			new ReflistesqueParser(
				java.util.Arrays.asList(
					ReflistesqueParser.Separator.COMMA))
				.apply("a / b").toString(),
			"nesting levels come from the constructor");
		assertEquals("VALUE[PHRASE(\"a/b\")]", refs.apply("a/b").toString(),
			"slash without surrounding whitespace is not a separator (5/16 survives)");
		// Item+page idiom: the inner space is significant, so this stays one phrase.
		assertEquals("VALUE[PHRASE(\"WSITEM-3424 p180\")]",
			refs.apply("WSITEM-3424 p180").toString(), "WSITEM page idiom survives");
		// "members: ... p15465" style typo-ish ref shapes are phrases; deciding
		// they're references is the interpreter's job, not the tokenizer's.
		assertEquals("VALUE[PHRASE(\"p15465\")]", refs.apply("p15465").toString(),
			"ref-looking tokens are opaque phrases");

		// Parenthesized groups hoist out whole, nesting and all.
		assertEquals("VALUE[PAREN_COMMENT(\"foo bar baz (quux zzz)\")]",
			refs.apply("(foo bar baz (quux zzz))").toString(),
			"nested parens are one comment token");
		assertEquals("VALUE[PHRASE(\"WSITEM-101060\"), PAREN_COMMENT(\"one side, ends, some holes\")]",
			refs.apply("WSITEM-101060 (one side, ends, some holes)").toString(),
			"commas inside parens are data, not separators");
		assertEquals("VALUE[PHRASE(\"done\"), PAREN_COMMENT(\"2022-12\"), SEMI_COMMENT(\"though more could be done ; really\")]",
			refs.apply("done (2022-12) ; though more could be done ; really").toString(),
			"core first, then parens; everything after the first ';' is one comment");
		assertEquals("VALUE[SEMI_COMMENT(\"hi there\")]", refs.apply("; hi there").toString(),
			"a leading semicolon claims nothing");
		// ';' is a legal URI character: only a comment-introducing one
		// (leading, or after whitespace) splits the value.
		assertEquals("VALUE[PHRASE(\"http://example.com/path;v=2;p=3\")]",
			refs.apply("http://example.com/path;v=2;p=3").toString(),
			"semicolon-heavy URI survives whole");
		assertEquals("VALUE[PHRASE(\"tag:nuke24.net,2026-11:x;frag\")]",
			refs.apply("tag:nuke24.net,2026-11:x;frag").toString(),
			"tag URI with semicolon survives whole");
		assertEquals("VALUE[PHRASE(\"a;b\")]", refs.apply("a;b").toString(),
			"semicolon without preceding whitespace is not a comment boundary");
		assertEquals("VALUE[PHRASE(\"p2404\"), PAREN_COMMENT(\"'oval nut' to go behind drywall\")]",
			refs.apply("p2404 ('oval nut' to go behind drywall),").toString(),
			"trailing comma tolerated, no empty item");
		assertEquals("VALUE[PHRASE(\"a (b\")]", refs.apply("a (b").toString(),
			"unbalanced paren is just text");
		assertEquals("VALUE[]", refs.apply("").toString(), "empty value tokenizes to no children");

		// The VALUE root carries the literal core in its text (computed once
		// during the parse): source up to the comment semicolon, parens in
		// place, whitespace as written, ends trimmed.
		assertEquals("taped (mostly) the seam",
			refs.apply("taped (mostly) the seam ; still holding").text,
			"the root's text is the literal core, parenthetical in place");
		assertEquals("p1, p2", refs.apply("  p1, p2  ").text,
			"the root's text trims the ends but keeps internal spacing");
		ReflistesqueNode listTree = refs.apply("p1, p2");
		check(listTree.children.get(0).text == null,
			"list containers are pure structure; only the root and leaves carry text");

		// File-ish headers: whitespace is the separator, so the value's
		// children are the tokens directly (name + urn, no wrapping list).
		assertEquals("VALUE[PHRASE(\"p1328.png\"), PHRASE(\"urn:bitprint:AAAA.BBB\")]",
			files.apply("p1328.png\t urn:bitprint:AAAA.BBB").toString(),
			"whitespace splits file headers into direct children");
		assertEquals("VALUE[PHRASE(\"a.stl\"), PHRASE(\"urn:X\"), SEMI_COMMENT(\"spare copy\")]",
			files.apply("a.stl urn:X ; spare copy").toString(),
			"semicolon comment shared with the ref-list shape");
		assertEquals("VALUE[PHRASE(\"x\"), PAREN_COMMENT(\"y\")]", files.apply("x (y)").toString(),
			"file mode still hoists parens (the interpreter warns); tokenizer stays mode-agnostic");

		// Type-driven construction validation.
		boolean threw = false;
		try {
			ReflistesqueNode.leaf(
				ReflistesqueNode.Type.COMMA_LIST, "no");
		} catch (IllegalArgumentException expected) {
			threw = true;
		}
		check(threw, "a list type must not be built as a text leaf");

		threw = false;
		try {
			ReflistesqueNode.container(
				ReflistesqueNode.Type.PHRASE,
				new ArrayList<ReflistesqueNode>()
		        );
		} catch (IllegalArgumentException expected) {
			threw = true;
		}
		check(threw, "a leaf type must not be built as a children container");

		// A leaf carries no children list (empty, not null); a container carries no text.
		check(ReflistesqueNode
				.leaf(ReflistesqueNode.Type.PHRASE, "p").children.isEmpty(),
				"leaf children default to empty, never null");
	}
	
	/** Context wired to capture emitted claims and raw edges, report supplied by caller. */
	private static net.nuke24.togetl.mapping.ValueParserContext newInterpContext(
			net.nuke24.togetl.mapping.FieldRule rule,
			final List<net.nuke24.togetl.rdf.Node> claims,
			final List<Statement> rawEdges,
			ImportReport report) {
		net.nuke24.togetl.etl.BlobInfo blob = net.nuke24.togetl.etl.BlobInfo.of(
				"x".getBytes(java.nio.charset.StandardCharsets.UTF_8));
		DocumentImport source = DocumentImport.of(
				blob.withUri("https://example.com/x.tef"), "tef", "test/1", "vocab/1");
		return new net.nuke24.togetl.mapping.ValueParserContext(
				source, "part", 0, IRI.of("https://example.com/subject"), rule,
				new net.nuke24.togetl.mapping.MappedField(
						rule.getHeader(), "", net.nuke24.togetl.SourcePosition.none()),
				0,
				new net.nuke24.togetl.rdf.StatementConsumer() {
					@Override public void accept(Statement statement) {
						rawEdges.add(statement);
					}
				},
				report,
				new net.nuke24.togetl.mapping.ValueEmitter() {
					@Override public void emit(
							net.nuke24.togetl.mapping.ValueParserContext c,
							net.nuke24.togetl.rdf.Node object) {
						claims.add(object);
					}
				});
	}
	
	/** The Faction half: parsed tree + policy -> claims and reports. */
	private static void testReflistesqueInterpreter() throws Exception {
		List<String> lines = Arrays.asList(
			"#entry",
			"entryType\tsubjectTemplate\ttype",
			"part\t${value}\tgeneral:Category",
			"#field",
			"field\tentryType\theader\tpredicate\tvalueParser\tcardinality",
			"field\tpart\tsee-also\tgeneral:seeAlso\tplain\t*",
			"field\tpart\tresult\tgeneral:status\tplain\t*"
	        );
		MappingTable table = MappingTable.parse("interp-test", lines);
		net.nuke24.togetl.mapping.FieldRule seeAlso = table.fieldRule("part", "see-also");
		net.nuke24.togetl.mapping.FieldRule result = table.fieldRule("part", "result");
		
		final List<net.nuke24.togetl.rdf.Node> claims = new ArrayList<net.nuke24.togetl.rdf.Node>();
		final List<Statement> rawEdges = new ArrayList<Statement>();
		
		// STRICT, the regression case: a comma'd tag URI is ONE reference.
		ImportReport report = new ImportReport();
		claims.clear();
		ReflistesqueInterpreter.REFS_STRICT.execute(
				ReflistesqueParser.REF_LIST_PARSER.apply("tag:nuke24.net,2026-11:notes:20261103-large-terrarium-with-large-water-pot"),
				newInterpContext(seeAlso, claims, rawEdges, report)
	        );
		assertEquals(1, claims.size(), "the reported see-also value yields exactly one claim");
		assertEquals(
			"tag:nuke24.net,2026-11:notes:20261103-large-terrarium-with-large-water-pot",
			claims.get(0).toString(), "and it is the whole URI, not a fragment + literal"
	        );
		check(report.getRowCount() == 0, "a resolving tag URI reports nothing");
		
		// STRICT: comma-lists resolve phrase-by-phrase (tight commas are the
		// canonicalizer's splatter, not a tokenizer split).
		report = new ImportReport();
		claims.clear();
		ReflistesqueInterpreter.REFS_STRICT.execute(
			ReflistesqueParser.REF_LIST_PARSER.apply("p1234, p5678"),
			newInterpContext(seeAlso, claims, rawEdges, report)
	        );
		assertEquals(2, claims.size(), "comma-list resolves item by item");
		assertEquals(Identifiers.shortNameToUri("p1234"), claims.get(0).toString(), "first part ref");
		assertEquals(Identifiers.shortNameToUri("p5678"), claims.get(1).toString(), "second part ref");
		
		// Ids over four digits warn: five parses (all typos so far), six+ is
		// overlong whether or not the grammar can resolve it.
		report = new ImportReport();
		claims.clear();
		ReflistesqueInterpreter.REFS_STRICT.execute(
			ReflistesqueParser.REF_LIST_PARSER.apply("p15465, p1234567"),
			newInterpContext(seeAlso, claims, rawEdges, report));
		assertEquals(2, claims.size(), "five-digit id resolves; six-digit claims its literal");
		assertEquals(Identifiers.shortNameToUri("p15465"), claims.get(0).toString(), "same URI as ever");
		check(reportHas(report, "overlong-part-id", "part", "see-also"),
			"both spellings warn as overlong");
		
		// STRICT: alias short forms expand to their tag URIs.
		report = new ImportReport();
		claims.clear();
		ReflistesqueInterpreter.REFS_STRICT.execute(
			ReflistesqueParser.REF_LIST_PARSER.apply("notes:20261103-hi-there"),
			newInterpContext(seeAlso, claims, rawEdges, report)
	        );
		assertEquals("tag:nuke24.net,2026-11:notes:20261103-hi-there",
			claims.get(0).toString(), "notes: alias expands through the resolver");
		
		// STRICT: print slugs resolve into the prints: space.
		report = new ImportReport();
		claims.clear();
		ReflistesqueInterpreter.REFS_STRICT.execute(
			ReflistesqueParser.REF_LIST_PARSER.apply("2024-02-19T22:00-E3"),
			newInterpContext(seeAlso, claims, rawEdges, report)
	        );
		assertEquals(Identifiers.printsIri("2024-02-19T22:00-E3"),
				claims.get(0).toString(), "print slug becomes a prints: individual");
		
		// STRICT: prose fails as a defect; its paren comment is ignored (owner ruling).
		report = new ImportReport();
		claims.clear();
		ReflistesqueInterpreter.REFS_STRICT.execute(
			ReflistesqueParser.REF_LIST_PARSER.apply("some gridbeams (partial coats on outside)"),
			newInterpContext(seeAlso, claims, rawEdges, report)
	        );
		assertEquals(1, claims.size(), "unresolvable phrase claims once, comment contributes nothing");
		assertEquals(Literal.of("some gridbeams").toString(), claims.get(0).toString(),
			"miss keeps the phrase as a literal, parenthetical dropped");
		check(reportHas(report, "unparsed-value", "part", "see-also"),
			"the miss lands on the report (fix list)");
		
		// STRICT: bare trailing words are not salvaged — "WSTYPE-4007 lid"
		// is a miss (parentheticals and ';' comments are the real channels).
		report = new ImportReport();
		claims.clear();
		rawEdges.clear();
		ReflistesqueInterpreter.REFS_STRICT.execute(
			ReflistesqueParser.REF_LIST_PARSER.apply("WSTYPE-4007 lid"),
			newInterpContext(seeAlso, claims, rawEdges, report));
		assertEquals(1, claims.size(), "the miss still claims a literal");
		assertEquals(Literal.of("WSTYPE-4007 lid").toString(), claims.get(0).toString(),
			"the whole phrase, unsalvaged");
		check(reportHas(report, "unparsed-value", "part", "see-also"),
			"and reports as a defect");
		check(!reportHas(report, "reference-annotation", "part", "see-also"),
			"no annotation channel survives here");
		
		// STRICT: empty claims nothing but says so.
		report = new ImportReport();
		claims.clear();
		ReflistesqueInterpreter.REFS_STRICT.execute(
			ReflistesqueParser.REF_LIST_PARSER.apply("(only a note)"),
			newInterpContext(seeAlso, claims, rawEdges, report)
	        );
		check(claims.isEmpty(), "comments alone claim nothing");
		check(
			reportHas(report, "empty-value", "part", "see-also"),
			"and the emptiness is reported, not silent"
		);
		
		// PROSE mode: fully-resolving slash pair becomes references; comment ignored.
		report = new ImportReport();
		claims.clear();
		ReflistesqueInterpreter.REFS_OR_PROSE.execute(
			ReflistesqueParser.REF_LIST_PARSER.apply("p1619 / WSITEM-200774 (front)"),
			newInterpContext(result, claims, rawEdges, report)
	        );
		assertEquals(2, claims.size(), "spaced-slash pair both resolve");
		assertEquals(Identifiers.shortNameToUri("p1619"), claims.get(0).toString(), "g-code side");
		assertEquals(Identifiers.shortNameToUri("WSITEM-200774"), claims.get(1).toString(), "item side");
		check(report.getRowCount() == 0, "prose-tolerant resolves silently");
		
		// PROSE mode: mixed list fails as one whole, with no report noise.
		report = new ImportReport();
		claims.clear();
		ReflistesqueInterpreter.REFS_OR_PROSE.execute(
			ReflistesqueParser.REF_LIST_PARSER.apply("Green Menards bucket with black Gamma Seal lid, WSITEM-200322"),
			newInterpContext(result, claims, rawEdges, report)
	        );
		assertEquals(1, claims.size(), "one prose claim");
		assertEquals(
			Literal.of("Green Menards bucket with black Gamma Seal lid, WSITEM-200322").toString(),
			claims.get(0).toString(), "prose is taken literally from the source (comment-free)");
		check(report.getRowCount() == 0, "prose is a legitimate value: no defect reported");

		// Prose collapse keeps parentheticals (they're part of the sentence),
		// but the semicolon tail stays a dropped comment.
		report = new ImportReport();
		claims.clear();
		ReflistesqueInterpreter.REFS_OR_PROSE.execute(
				ReflistesqueParser.REF_LIST_PARSER.apply(
						"taped it (well, mostly) ; still holding"),
				newInterpContext(result, claims, rawEdges, report));
		assertEquals(1, claims.size(), "one prose claim");
		assertEquals(Literal.of("taped it (well, mostly)").toString(), claims.get(0).toString(),
				"parentheticals survive collapse; the ';' tail does not");

		// Prose is taken literally, not re-rendered from the tree: a
		// mid-sentence parenthetical keeps its place (the tree hoists parens
		// to the end, so reconstructing from it would move this one).
		report = new ImportReport();
		claims.clear();
		ReflistesqueInterpreter.REFS_OR_PROSE.execute(
			ReflistesqueParser.REF_LIST_PARSER.apply("taped (mostly) the seam"),
			newInterpContext(result, claims, rawEdges, report));
		assertEquals(1, claims.size(), "one prose claim");
		assertEquals(Literal.of("taped (mostly) the seam").toString(), claims.get(0).toString(),
			"mid-sentence parenthetical stays in place; whitespace as written");
		
		// Injected canonicalizer: a grammar the default can't resolve rides in
		// the function, not the policy. (S\d+ would pass even without it — the
		// default knows slicer ids — so the probe uses sl-N, which the gcode
		// grammar's no-hyphen rule rejects.)
		report = new ImportReport();
		claims.clear();
		Function<String, List<IRI>> withSlicerIds =
			new Function<String, List<IRI>>() {
				@Override public List<IRI> apply(String phrase) {
					if (phrase.matches("sl-\\d+")) {
						return Collections.singletonList(IRI.of(Namespaces.THINGIES_NS + "slicer:legacy:" + phrase));
					}
					return ReflistesqueInterpreter.CANONICAL_REFERENCE.apply(phrase);
				}
			};
		ReflistesqueInterpreter.refsStrict(withSlicerIds).execute(
			ReflistesqueParser.REF_LIST_PARSER.apply("sl-42, p5678"),
			newInterpContext(seeAlso, claims, rawEdges, report));
		assertEquals(2, claims.size(), "injected grammar resolves alongside the default");
		assertEquals(Namespaces.THINGIES_NS + "slicer:legacy:sl-42", claims.get(0).toString(),
			"the injected rule claims its shape");
		assertEquals(Identifiers.shortNameToUri("p5678"), claims.get(1).toString(),
			"the default rules answer everything else");

		// One phrase, many denotations: the canonicalizer splats, emitting one
		// statement per URI - the door pNNN,MMM lists and p1009..p1015 ranges
		// will walk through.
		Function<String, List<IRI>> splatting =
			new Function<String, List<IRI>>() {
				@Override public List<IRI> apply(String phrase) {
					if ("dual".equals(phrase)) {
						return Arrays.asList(IRI.of("urn:x:first"), IRI.of("urn:x:second"));
					}
					return ReflistesqueInterpreter.CANONICAL_REFERENCE.apply(phrase);
				}
			};
		report = new ImportReport();
		claims.clear();
		ReflistesqueInterpreter.refsStrict(splatting).execute(
			ReflistesqueParser.REF_LIST_PARSER.apply("dual"),
			newInterpContext(seeAlso, claims, rawEdges, report));
		assertEquals(2, claims.size(), "a multi-denotation phrase splats into one claim per URI");
		assertEquals("urn:x:first", claims.get(0).toString(), "first denotation emitted");
		assertEquals("urn:x:second", claims.get(1).toString(), "second denotation emitted");
		check(report.getRowCount() == 0, "splats are resolution, not a miss: nothing reported");

		// 0 is just a small union: recognized, void, silent (unlike null's miss).
		Function<String, List<IRI>> voids =
			new Function<String, List<IRI>>() {
				@Override public List<IRI> apply(String phrase) {
					return "none".equals(phrase) ? Collections.<IRI>emptyList() : null;
				}
			};
		report = new ImportReport();
		claims.clear();
		ReflistesqueInterpreter.refsStrict(voids).execute(
			ReflistesqueParser.REF_LIST_PARSER.apply("none"),
			newInterpContext(seeAlso, claims, rawEdges, report));
		check(claims.isEmpty() && report.getRowCount() == 0,
			"a void reference claims and reports nothing; only null is the special case");

		// List/range shorthand splats through the vanilla canonicalizer —
		// the see-also: WSITEM-3408 p195,197,198 probe case end-to-end.
		report = new ImportReport();
		claims.clear();
		ReflistesqueInterpreter.REFS_STRICT.execute(
			ReflistesqueParser.REF_LIST_PARSER.apply("p195,197,198"),
			newInterpContext(seeAlso, claims, rawEdges, report));
		assertEquals(3, claims.size(), "tight-comma id list fans out to one claim per member");
		assertEquals(Identifiers.shortNameToUri("p195"), claims.get(0).toString(), "first member");
		assertEquals(Identifiers.shortNameToUri("p197"), claims.get(1).toString(), "middle member");
		assertEquals(Identifiers.shortNameToUri("p198"), claims.get(2).toString(), "last member");
		check(report.getRowCount() == 0, "expansion is resolution, nothing to report");

		// Overlapping ranges: each denotation claimed once, overlap flagged.
		report = new ImportReport();
		claims.clear();
		ReflistesqueInterpreter.REFS_STRICT.execute(
			ReflistesqueParser.REF_LIST_PARSER.apply("p1..3,2..4"),
			newInterpContext(seeAlso, claims, rawEdges, report));
		assertEquals(4, claims.size(), "overlap collapses to one claim per distinct part");
		assertEquals(Identifiers.shortNameToUri("p1"), claims.get(0).toString(), "first distinct part");
		assertEquals(Identifiers.shortNameToUri("p2"), claims.get(1).toString(), "second distinct part");
		assertEquals(Identifiers.shortNameToUri("p3"), claims.get(2).toString(), "third distinct part");
		assertEquals(Identifiers.shortNameToUri("p4"), claims.get(3).toString(), "fourth distinct part");
		check(reportHas(report, "reference-overlap", "part", "see-also"),
			"the overlap is reported so the source can be tidied");

		Function<String, List<IRI>> canon = ReflistesqueInterpreter.CANONICAL_REFERENCE;

		// Range binds tighter than comma within one phrase.
		assertEquals(Arrays.asList(
				IRI.of(Identifiers.shortNameToUri("p1")),
				IRI.of(Identifiers.shortNameToUri("p2")),
				IRI.of(Identifiers.shortNameToUri("p3")),
				IRI.of(Identifiers.shortNameToUri("p4")),
				IRI.of(Identifiers.shortNameToUri("p9"))),
			canon.apply("p1,2..4,9"),
			"p1,2..4,9 means {p1, p2, p3, p4, p9}");

		// Pages take the same comma/range syntax, multiplying over ids:
		// "documented on pages 76 and 78 of each of those" is a valid read.
		List<IRI> shelf = canon.apply("WSITEM-1234,567 p76,78..79");
		assertEquals(6, shelf.size(), "two ids times three pages");
		assertEquals(IRI.of(Namespaces.WSITEM_NS + "1234#p76"), shelf.get(0), "id-major, page-minor order");
		assertEquals(IRI.of(Namespaces.WSITEM_NS + "1234#p78"), shelf.get(1), "range inside a page list");
		assertEquals(IRI.of(Namespaces.WSITEM_NS + "1234#p79"), shelf.get(2), "range endpoint inclusive");
		assertEquals(IRI.of(Namespaces.WSITEM_NS + "567#p76"), shelf.get(3), "second id, first page");

		// Zero-padded spans keep their padding ("S042..044" are slicer ids,
		// whose URIs embed the written form).
		List<IRI> configs = canon.apply("S042..044");
		assertEquals(Arrays.asList(
				IRI.of(Namespaces.THINGIES_NS + "slicer:print:S042"),
				IRI.of(Namespaces.THINGIES_NS + "slicer:print:S043"),
				IRI.of(Namespaces.THINGIES_NS + "slicer:print:S044")),
			configs, "padded ranges expand padded");

		// Rejected whole, not fanned: descending and over-cap spans are typos
		// or bombs; a bare-number list has no prefix to share.
		check(canon.apply("p5..1") == null, "descending range: not a reference");
		check(canon.apply("p1..200") == null, "over-cap range: not a reference");
		// lo=0, hi=Long.MAX_VALUE used to overflow hi-lo+1 past the cap and
		// loop ~forever; the guard must reject it without expanding.
		check(canon.apply("p0..9223372036854775807") == null,
			"max-long span is rejected, not expanded (no overflow)");
		// Many small spans must not add up past the cap either.
		check(canon.apply("p1..60,100..160") == null,
			"cumulative span members over cap: not a reference");
		assertEquals(100, canon.apply("p1..100").size(),
			"exactly the cap is allowed");
		check(canon.apply("123,456") == null, "bare numbers are the void grammar's business, not this one");
		assertEquals(Collections.singletonList(IRI.of(Identifiers.shortNameToUri("p1609t"))),
			canon.apply("p1609t"),
			"alphabetic-suffix variants fall through to the singular grammar");
	}
	
	private static void testTefSpans() throws Exception {
		TEFDocument document = readTef("=part p1310\nname: Widget\n\nSome content\n");
		TEFEntry entry = document.getEntries().get(0);
		assertEquals(0, entry.getSpan().startLineOffset, "entry start line offset");
		assertEquals(0, entry.getSpan().startColumnOffset, "entry start column offset");
		check(entry.getSpan().endLineOffset >= 3, "entry span should cover content");
		check(
				entry.getSpan().toPosition().toString().startsWith("l0c0..."),
				"entry position should be a span starting at the origin");
				
		TEFHeader header = entry.getHeaders().get(0);
		assertEquals(1, header.getSpan().startLineOffset, "header start line offset");
		assertEquals(0, header.getSpan().startColumnOffset, "header start column offset");
	}
	
	private static void testTefCrLf() throws Exception {
		TEFDocument document = readTef("=part p1\r\nname: Bob\r\n\r\ncontent\r\n");
		assertEquals(1, document.getEntries().size(), "entry count");
		
		TEFEntry entry = document.getEntries().get(0);
		assertEquals("Bob", entry.getHeaders().get(0).getValue(), "header value");
		assertEquals("content\r\n", entry.getContent(), "content preserves CRLF");
	}
	
	private static String hex(byte[] bytes) {
		StringBuilder out = new StringBuilder();
		for (byte b : bytes) {
			out.append(String.format("%02x", b & 0xFF));
		}
		return out.toString();
	}
	
	private static byte[] digest(MessageDigest digest, byte[] input) {
		digest.reset();
		return digest.digest(input);
	}
	
	private static void testHashKnownAnswers() throws Exception {
		// Tiger-192 test vectors from the Tiger specification.
		assertEquals("3293ac630c13f0245f92bbb1766e16167a4e58492dde73f3",
				hex(digest(new Tiger(), new byte[0])), "Tiger of empty input");
		// SHA-1 reference digests, as urn:sha1 URNs.
		assertEquals("urn:sha1:3I42H3S6NNFQ2MSVX7XZKYAYSCX5QBYJ",
				SHA1Scheme.instance.hashToUri(digest(SHA1Scheme.instance.newDigest(), new byte[0])),
				"urn:sha1 of empty input");
		assertEquals("urn:sha1:VGMT4NSHA2AWVOR6EVYXQUGCNSONBWE5",
				SHA1Scheme.instance.hashToUri(digest(SHA1Scheme.instance.newDigest(),
						"abc".getBytes(StandardCharsets.UTF_8))),
				"urn:sha1 of abc");
		assertEquals("2aab1484e8c158f2bfb8c5ff41b57a525129131c957b5f93",
				hex(digest(new Tiger(), "abc".getBytes(StandardCharsets.US_ASCII))), "Tiger of abc");
				
		// A tree hash of a single leaf is the leaf hash: Tiger over a 0x00 prefix and the data.
		check(Arrays.equals(digest(new Tiger(), new byte[] {0}), digest(new TigerTree(), new byte[0])),
				"TigerTree of empty input is the empty leaf hash");
				
		// RFC 4648 Base32 test vectors, without padding.
		assertEquals("MY", Base32.encode("f".getBytes(StandardCharsets.US_ASCII)), "Base32 of f");
		assertEquals("MZXW6YTB", Base32.encode("fooba".getBytes(StandardCharsets.US_ASCII)), "Base32 of fooba");
		assertEquals("MZXW6YTBOI", Base32.encode("foobar".getBytes(StandardCharsets.US_ASCII)), "Base32 of foobar");
		
		// SHA-1 test vector, and the bitprint URN built from it.
		byte[] content = "abc".getBytes(StandardCharsets.US_ASCII);
		assertEquals("a9993e364706816aba3e25717850c26c9cd0d89d",
				hex(digest(MessageDigest.getInstance("SHA-1"), content)), "SHA-1 of abc");
		String urn = BitprintScheme.instance.hashToUri(digest(new BitprintDigest(), content));
		check(urn.startsWith("urn:bitprint:"), "bitprint prefix: " + urn);
		assertEquals(13 + 32 + 1 + 39, urn.length(), "bitprint URN length");
		assertEquals(Base32.encode(digest(MessageDigest.getInstance("SHA-1"), content)),
				urn.substring(13, 13 + 32), "bitprint SHA-1 part");
	}
	
	private static void testIdentifiers() throws Exception {
		String uri = "https://example.com/a b.tef";
		String documentIri = Identifiers.documentIri(uri);
		String documentImportIri = Identifiers.documentImportIri(
				documentIri, "tef", "Parts", "test/1", "vocab/1");
		assertEquals(uri, documentIri, "document IRI is the source URI");
		assertEquals(documentIri, Identifiers.documentIri(uri), "document IRI is deterministic");
		assertEquals(documentImportIri, Identifiers.documentImportIri(
				documentIri, "tef", "Parts", "test/1", "vocab/1"),
				"document import IRI is deterministic");
		check(!documentImportIri.equals(Identifiers.documentImportIri(
				documentIri, "tef", "Parts", "test/2", "vocab/1")),
				"parser versions produce different document imports");
		check(!documentImportIri.equals(Identifiers.documentImportIri(
				documentIri, "tef", "Parts", "test/1", "vocab/2")),
				"vocab versions produce different document imports");
		// The node asserts togetl:dialect and togetl:format edges, so both
		// belong to its identity: one IRI can never claim two readings.
		check(!documentImportIri.equals(Identifiers.documentImportIri(
				documentIri, "tef", "Namespaces", "test/1", "vocab/1")),
				"differing dialects produce different document imports");
		check(!documentImportIri.equals(Identifiers.documentImportIri(
				documentIri, "org", "Parts", "test/1", "vocab/1")),
				"differing formats produce different document imports");
		check(!documentImportIri.equals(Identifiers.documentImportIri(
				documentIri, "tef", null, "test/1", "vocab/1")),
				"a dialect-less import differs from one naming Parts");
		check(!documentIri.equals(Identifiers.documentIri(uri + "x")), "different URIs differ");
		
		assertEquals(
				"tag:nuke24.net,2026-11:togetl:part:a%2fb",
				Identifiers.mint("part", "a/b"),
				"slash is encoded");
		assertEquals(
				"tag:nuke24.net,2026-11:togetl:part:a:b",
				Identifiers.mint("part", "a:b"),
				"colon is kept");
		
		// WSWHATEVER is open-ended over the letter part,
		// and the enterprise number is 44868 everywhere (44848 was a typo).
		assertEquals(
				"urn:oid:1.3.6.1.4.1.44868.260.4007",
				Identifiers.shortNameToUri("WSFUZZ-4007"),
				"any WS<LETTERS>-<digits> shares the Workspool base");
		assertEquals(
				"urn:oid:1.3.6.1.4.1.44868.260.3424#p180",
				Identifiers.shortNameToUris("WSITEM-3424 p180").get(0),
				"page shorthand applies at the plural (shorthand) level");
		assertEquals("tag:nuke24.net,2026-11:togridpile:TGC211b",
				Identifiers.shortNameToUri("TGC211b"),
				"TGx-family ids mint to the togridpile staging namespace");
		assertEquals("tag:nuke24.net,2026-11:togridpile:TGC11Hi",
				Identifiers.shortNameToUri("TGC11Hi"),
				"the digit-or-letter slot stays loose, not rejected");
		try {
			Identifiers.shortNameToUri("M3");
			check(false, "bare M3 must not mint a gcode URI");
		} catch (IllegalArgumentException expected) {
			// the catch-all letters+digits rule is gone
		}
		try {
			Identifiers.shortNameToUri("p1404A");
			check(false, "uppercase variant tail is not a gcode id");
		} catch (IllegalArgumentException expected) {
		}
		check(Identifiers.isOverlongPartId("p15465a"), "overlong warning covers variants and 6+ digits too");
		assertEquals("urn:oid:1.3.6.1.4.1.44868.260.4007",
				Identifiers.fixOidEnterpriseTypo("urn:oid:1.3.6.1.4.1.44848.260.4007"),
				"legacy typo arc canonicalized");
		assertEquals("urn:oid:1.3.6.1.4.1.44868.260.4007",
				Identifiers.fixOidEnterpriseTypo("urn:oid:1.3.6.1.4.1.44868.260.4007"),
				"canonical arc passes through unchanged");
		assertEquals("WSTYPE", Identifiers.wsAliasTarget("WSTYLE-9"), "WSTYLE aliases to WSTYPE");
		check(Identifiers.wsAliasTarget("WSITEM-9") == null, "canonical prefixes have no alias");
		// JARSB is its own enterprise arc.
		assertEquals(
				"urn:oid:1.3.6.1.4.1.44868.262.4330",
				Identifiers.shortNameToUri("JARSB-4330"),
				"jar codes expand to 44868.262");
		
		// Date+note slugs canonicalize to
		// ISO 8601 basic form; every period/time separator smashes away.
		assertEquals("20240928T1952-KM",
				mcdtSlug("2024-09-28T19:52-KM"), "dash/colon strip");
		assertEquals("20240928T1952-KM",
				mcdtSlug("20240928T1952-KM"), "basic form is idempotent");
		Identifiers.DatedSlug dateSlug = Identifiers.parseDatedSlug("2024-09-28T19:52-KM");
		assertEquals(Identifiers.parseDatedSlug("20240928T1952-KM"), dateSlug,
				"spelling variants are equal slugs");
		check(Identifiers.parseDatedSlug("20240928T1952-KM").hashCode() == dateSlug.hashCode(),
				"equal slugs hash alike");
		assertEquals("20260103",
				mcdtSlug("2026-01-03"), "date-only slug");
		assertEquals("20240928T13",
				mcdtSlug("2024-09-28T13"), "hour-only precision kept");
		assertEquals("202508-km-nozzle",
				mcdtSlug("2025-08-km-nozzle"), "year+month dashes smash");
		assertEquals("202508-km-nozzle",
				mcdtSlug("202508-km-nozzle"), "basic year+month");
		assertEquals("2026W50-gridbeam",
				mcdtSlug("2026-W50-gridbeam"), "year+week dash smashes");
		assertEquals("2026W05-pad",
				mcdtSlug("2026W5-pad"), "week number zero-padded");
		assertEquals("20241301", mcdtSlug("2024-13-01"),
				"shape-only: month 13 stays a DAY, it is not re-read as year plus note");
		assertEquals("20241301", mcdtSlug("20241301"),
				"dashed and basic misspellings canonicalize identically");
		assertEquals("2026W05", mcdtSlug("2026-W5"),
				"the shared recognizer pads weeks");
		assertEquals(Identifiers.Precision.HOUR,
				Identifiers.parseDatedSlug("2026-12-06T14").precision, "hour precision is a kind");
		assertEquals(Identifiers.Precision.MINUTE,
				Identifiers.parseDatedSlug("2026-12-06T14:30").precision, "minute precision is a kind");
		assertEquals(Identifiers.Precision.SECOND,
				Identifiers.parseDatedSlug("2026-12-06T14:30:15.123").precision, "second precision is a kind");
		assertEquals("2026-12-06T14:30:15.123",
				Identifiers.parseDatedSlug("20261206T143015.123").toIso8601String(),
				"extended ISO 8601 rendering of seconds and fraction");
		assertEquals("2026-12-06T14",
				Identifiers.findDatedSlug("Plan 2026-12-06T14 review").toIso8601String(),
				"search form finds a datetime inside prose");
		assertEquals("2026-Q2",
				Identifiers.findDatedSlug("Q2 planning 2026-Q2").toIso8601String(),
				"search form accepts quarter");
		assertEquals("2026",
				Identifiers.findDatedSlug("the 2026 budget").toIso8601String(),
				"search form accepts year");
		check(Identifiers.parseDatedSlug("Plan 2026-12-06") == null,
				"strict form still requires the whole text");
		check(Identifiers.observationIri("feat", "prop", "2026-W50", "v")
						.equals(Identifiers.observationIri("feat", "prop", "2026W50", "v")),
				"observation identity ignores period spelling");
		check(Identifiers.observationIri("feat", "prop", "2026-11-03 Tue 14:22", "v")
						.equals(Identifiers.observationIri("feat", "prop", "2026-11-03T14:22", "v")),
				"observation identity canonicalizes weekday-bearing dates");
		check(!Identifiers.observationIri("feat", "prop", "2026-W50", "v")
						.equals(Identifiers.observationIri("feat", "prop", "2026-W51", "v")),
				"different weeks stay different observations");
		assertEquals("2026Q1-roadmap",
				mcdtSlug("2026-Q1-roadmap"), "year+quarter dash smashes");
		assertEquals("2026Q4-basics",
				mcdtSlug("2026q4-basics"), "lowercase q uppercases");
		assertEquals("2026Q5-x", mcdtSlug("2026Q5-x"),
				"shape-only: an impossible quarter is still date-like; typing is the strict gate's job");
		assertEquals("2026-cat-stuff",
				mcdtSlug("2026-cat-stuff"), "bare year plus note");
		assertEquals("20261202T2017-hi-there-note",
				mcdtSlug("2026-12-02T20:17-hi-there-note."),
				"trailing prose junk trimmed");
		assertEquals("20240928-KM?",
				mcdtSlug("2024-09-28-KM?"),
				"junk after a note stays in the note (no hedge parsing)");
		check(mcdtSlug("2023ish-recipe") == null,
				"hedge glued to year blocks recognition");
		check(mcdtSlug("2024ish-11-30-poopy-butts") == null,
				"date-ish prefix is not an obvious period");
		assertEquals("202613-x", mcdtSlug("202613-x"),
				"shape-only: a six-digit prefix is a month like any other; "
				+ "calendar impossibility is the typing gate's concern");
		check(mcdtSlug("2026T15") == null,
				"time needs a day-level period");
		check(mcdtSlug("no-date-here") == null, "undated is not a dated slug");
		check(Identifiers.notesIri("2026-01-03-status").equals("tag:nuke24.net,2026-11:notes:20260103-status"),
				"notes IRI mint");
		check(Identifiers.notesIri("2026-12-06-cat").equals(Identifiers.notesIri("20261206-cat")),
				"extended and basic spellings are one note entity");
		check(Identifiers.printsIri("2024-09-28T19:52-KM").equals("tag:nuke24.net,2026-11:prints:20240928T1952-KM"),
				"prints IRI mint");
		check(Identifiers.isPrintSlug("2024-09-28T19:52-KM")
				&& Identifiers.isPrintSlug("20240928T1952-KM"),
				"print-slug classification covers both separator forms");
		check(!Identifiers.isPrintSlug("2025-08-km-nozzle"),
				"month precision is a note, not a print");
		check(!Identifiers.isPrintSlug("20240928T1952"),
				"a timestamp without a machine code is not a print");
		check("KM".equals(Identifiers.extractPrinterCodeFromSlug("2024-09-28T19:52-KM"))
				&& "KM".equals(Identifiers.extractPrinterCodeFromSlug("20240928T1952-KM"))
				&& Identifiers.extractPrinterCodeFromSlug("20240928T1952") == null
				&& Identifiers.extractPrinterCodeFromSlug("2025-08-km-nozzle") == null,
				"printer code agrees across spellings, absent when no code");
		assertEquals(Literal.of("2026-12-06", Namespaces.XSD_DATE).toString(),
				net.nuke24.togetl.mapping.ValueParsers.parseTemporalLiteral("20261206").toString(),
				"basic-form date qualifier");
		assertEquals(Literal.of("2026-12-06T14:30", Namespaces.XSD_DATE_TIME).toString(),
				net.nuke24.togetl.mapping.ValueParsers.parseTemporalLiteral("20261206T1430").toString(),
				"basic-form datetime qualifier");
		assertEquals(Literal.of("2026-12-06T14:30:15.123", Namespaces.XSD_DATE_TIME).toString(),
				net.nuke24.togetl.mapping.ValueParsers.parseTemporalLiteral("20261206T143015.123").toString(),
				"fractional seconds survive the shared grammar");
		assertEquals(Literal.of("2026-12-06T14", Namespaces.TOGETL_HOUR_DATE_TIME).toString(),
				net.nuke24.togetl.mapping.ValueParsers.parseTemporalLiteral("20261206T14").toString(),
				"hour-only precision gets the hour datatype, not xsd:dateTime");
		check(net.nuke24.togetl.mapping.ValueParsers.parseTemporalLiteral("202612-cat") == null,
				"a note tail means the value is not purely temporal");
		assertEquals(Literal.of("2026W50", Namespaces.TOGETL_WEEK).toString(),
				net.nuke24.togetl.mapping.ValueParsers.parseTemporalLiteral("2026-W50").toString(),
				"weeks are temporal literals with their own datatype");
		assertEquals(Literal.of("0000", Namespaces.XSD_GYEAR).toString(),
				net.nuke24.togetl.mapping.ValueParsers.parseTemporalLiteral("0000").toString(),
				"year 0000 is a year like any other (ISO 8601 / XSD 1.1)");
	}
	
	private static void testUnmappedReporting() throws Exception {
		String text =
				"#format x\n"
				+ "#custom y\n"
				+ "# a note\n"
				+ "=part p1\n"
				+ "name: Widget\n"
				+ "tag: a\n"
				+ "tag: b\n"
				+ "\n"
				+ "content\n";
		byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
		String sourceUri = "https://example.com/data.tef";
		DocumentImport source = DocumentImport.of(BlobInfo.of(bytes).withUri(sourceUri), "tef", "test/1", "vocab/1");
		ImportReport report = new ImportReport();
		// Namespaces.tsv has no `part` rule, so the whole entry is
		// unmapped: a mapped dialect reports it and emits nothing for it
		// (structural harvest dialects were retired - the report is the
		// fix list; the input is never silently dropped).
		List<Statement> statements =
				collect(net.nuke24.togetl.dialect.Dialects.tef(net.nuke24.togetl.dialect.Dialect.NAMESPACES),
						bytes, source, report);
		String doc = source.getDocumentIri();
		String documentImport = source.getDocumentImportIri();
		assertEquals(statements.size(), countSource(statements, documentImport),
				"all statements use document import source");

		check(has(statements, doc, Namespaces.RDF_TYPE, Namespaces.TOGETL_DOCUMENT.toString()),
				"document type statement");
		check(has(statements, doc, Namespaces.GENERAL_SHA256, Literal.of(Identifiers.sha256(bytes)).toString()),
				"document hash statement");
		check(has(statements, documentImport, Namespaces.RDF_TYPE, Namespaces.TOGETL_DOCUMENT_IMPORT.toString()),
				"document import type statement");
		check(has(statements, documentImport, Namespaces.TOGETL_SOURCE_DOCUMENT, doc),
				"document import links to source document");
		check(has(statements, documentImport, Namespaces.TOGETL_PARSER_VERSION, Literal.of("test/1").toString()),
				"document import parser version");
		check(has(statements, documentImport, Namespaces.TOGETL_VOCAB_VERSION,
				Literal.of("vocab/1").toString()),
				"vocabulary version recorded in import provenance");
		check(has(statements, doc, Namespaces.TOGETL_HAS_BOM,
				Literal.of("false", Namespaces.XSD_BOOLEAN).toString()), "document BOM flag (byte-intrinsic)");
		check(!statements.toString().contains("Widget"),
				"unmapped entries contribute no statements");
		check(!statements.toString().contains(Namespaces.TEF_ENTRY.toString()),
				"no structural tef:Entry nodes (structural harvest retired)");
		// document-level comments and directives come from the shared
		// DialectSupport flow, so they survive without a generic dialect
		assertEquals(1, countObject(statements, Namespaces.TEF_TEXT, Literal.of("# a note").toString()),
				"document comment captured");
		assertEquals(1, countObject(statements, Namespaces.TEF_NAME, Literal.of("custom").toString()),
				"directive captured");

		check(reportHas(report, "unmapped-entry-type", "part", ""), "entry type reported");
		check(reportHas(report, "unmapped-field", "part", "name"), "name field reported");
		check(reportHas(report, "unmapped-field", "part", "tag"), "tag field reported");
		check(reportHas(report, "unmapped-directive", "", "custom"), "custom directive reported");
		check(!reportHas(report, "unmapped-directive", "", "format"), "format directive is known");
	}
	
	private static void testMappingDialectRoundTrip() throws Exception {
		String text = "=part p1\nname: Widget\ntag: a\ntag: b\n\ncontent\n";
		byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
		String sourceUri = "https://example.com/data.tef";
		DocumentImport source = DocumentImport.of(BlobInfo.of(bytes).withUri(sourceUri), "tef", "test/1", "vocab/1");
		ImportReport report = new ImportReport();
		
		List<Statement> statements = collect(
				net.nuke24.togetl.dialect.Dialects.tef(net.nuke24.togetl.dialect.Dialect.PARTS),
				bytes, source, report);
		StringWriter out = new StringWriter();
		TOGETLTSVWriter writer = new TOGETLTSVWriter(out, Namespaces.newAliasTable());
		try {
			for (Statement statement : statements) {
				writer.write(statement);
			}
		} finally {
			writer.close();
		}
		
		List<Statement> read = TOGETLTSVReader.readAll(new StringReader(out.toString()));
		assertEquals(statements, read, "mapping dialect statements round trip");
	}
	
	/** util.LineChunker: byte blocks in, located lines out. */
	private static void testLineChunker() throws Exception {
		final List<Integer> numbers = new ArrayList<Integer>();
		final List<String> sources = new ArrayList<String>();
		final List<String> texts = new ArrayList<String>();
		Sink<net.nuke24.togetl.ValueWithLocation<String>> down =
				new Sink<net.nuke24.togetl.ValueWithLocation<String>>() {
					@Override
					public void accept(Optional<net.nuke24.togetl.ValueWithLocation<String>> line) {
						if (line.isPresent()) {
							numbers.add(line.get().location.position.getLineOffset());
							sources.add(line.get().location.sourceUri);
							texts.add(line.get().value);
						} else {
							numbers.add(-1); // end of input marker
						}
					}
				};
		net.nuke24.togetl.util.LineChunker chunker =
				new net.nuke24.togetl.util.LineChunker("x.org", down);
		// Byte-at-a-time feeding puts every block boundary inside the
		// multi-byte character and between the CR and the LF.
		byte[] input = "ab\r\ncd\u00e9\nlast".getBytes(StandardCharsets.UTF_8);
		for (int i = 0; i < input.length; i++) {
			chunker.accept(Optional.of(new byte[] { input[i] }));
		}
		chunker.accept(Optional.<byte[]>empty());
		check(numbers.equals(Arrays.asList(0, 1, 2, -1)),
				"lines are numbered from zero, then the end-of-input marker");
		check(sources.equals(Arrays.asList("x.org", "x.org", "x.org")),
				"every line carries its source name");
		check(texts.equals(Arrays.asList("ab", "cd\u00e9", "last")),
				"CR before LF is dropped, split UTF-8 reassembles, the unterminated tail is a line");
		try {
			chunker.accept(Optional.of(new byte[] { (byte) 'x' }));
			check(false, "feeding past end of input must be refused");
		} catch (IllegalStateException expected) {
		}
	}
	
	/** Shoves these bytes whole into a byte sink, then ends its input. */
	private static void shove(Sink<byte[]> sink, byte[] bytes) throws java.io.IOException {
		sink.accept(Optional.of(bytes));
		sink.accept(Optional.<byte[]>empty());
	}
	
	/** The Org document these bytes parse to, through the real pipeline. */
	private static OrgDocument orgRead(byte[] bytes) {
		OrgParser parser = new OrgParser();
		try {
			shove(new LineChunker(null, parser), bytes);
		} catch (java.io.IOException e) {
			throw new java.io.UncheckedIOException(e); // the parser never throws
		}
		return parser.document();
	}
	
	private static void testStrongFormatSignals() throws Exception {
		check(Format.parseFormatLine("#format " + Format.MANIFEST_FORMAT_URI) == Format.MANIFEST,
			"`#format "+Format.MANIFEST_FORMAT_URI+"` explicitly indicates the MANIFEST format");
		check(Format.parseFormatLine("#format "+Format.TEF_FORMAT_URI) == Format.TEF,
			"`#format "+Format.TEF_FORMAT_URI+"` explicitly indicates the TEF format");
		check(Format.parseFormatLine("#format http://example.com/YouDontKnowMe") == null,
			"`#format` with unrecognized format URI does not explicitly indicate one of our Formats");
	}
	
	/** The guesser's head window: fail fast, never default. */
	private static void testFormatHeadWindow() throws Exception {
		Path dir = tempDir();
		StringBuilder comments = new StringBuilder();
		while (comments.length() <= 4096) {
			comments.append("# a note that says nothing about the format\n");
		}
		comments.append("=part p1\nname: Late\n");
		Path blind = dir.resolve("blind.tef");
		Files.write(blind, comments.toString().getBytes(StandardCharsets.UTF_8));
		Path out = dir.resolve("blind.togetltsv");
		assertEquals(1, ImportCommand.run(new String[] {
				"--dialect", "Parts", "--derive-source-uri", "bitprint",
				"-o", out.toString(), blind.toString()
		}), "a format unnamed within the head window is refused");
		check(!Files.exists(out) || Files.size(out) == 0,
				"the refusal contributes no statements");
		
		// Even a single-format --dialect does not bypass the head-window
		// requirement: the stream must still signal its format in-head.
		StringBuilder orgText = new StringBuilder();
		while (orgText.length() <= 4096) {
			orgText.append("# filler prose before the title\n");
		}
		orgText.append("#+TITLE: 2026-12-17-window\n* Done thing\n");
		Path titled = dir.resolve("titled.org");
		Files.write(titled, orgText.toString().getBytes(StandardCharsets.UTF_8));
		Path out2 = dir.resolve("titled.togetltsv");
		assertEquals(0, ImportCommand.run(new String[] {
				"--dialect", "3DPrintingLog", "--derive-source-uri", "bitprint",
				"-o", out2.toString(), titled.toString()
		}), "#+TITLE: is enough of a hint that it's org");
		//check(!Files.exists(out2) || Files.size(out2) == 0,
		//		"the refusal contributes no statements");
		
		// This stream also places its #format line past the head window,
		// so it is refused at the format gate before parse-level mismatch
		// checks would apply.
		StringBuilder claimed = new StringBuilder();
		while (claimed.length() <= 4096) {
			claimed.append("# filler under the pinned format\n");
		}
		claimed.append("#format "
				+ net.nuke24.togetl.dialect.Format.MANIFEST_FORMAT_URI + "\n");
		Path claim = dir.resolve("claimed.tef");
		Files.write(claim, (claimed + "name\tfilename\tdesc\n").getBytes(
				StandardCharsets.UTF_8));
		Path out3 = dir.resolve("claimed.togetltsv");
		assertEquals(1, ImportCommand.run(new String[] {
				"--dialect", "Parts", "--derive-source-uri", "bitprint",
				"-o", out3.toString(), claim.toString()
		}), "a format declaration past the head window is refused");
		check(!Files.exists(out3) || Files.size(out3) == 0,
				"the refusal contributes no statements");
		
		// A declaration line straddling the window edge is never gleaned
		// from its fragment: cut noise is not an unknown URI, so the
		// command-line dialect imports the file cleanly instead of the
		// cut prefix refusing it.
		String formatLine = "#format http://ns.nuke24.net/TEF/Formats/SyntaxV0.3\n";
		int declStart = 4096 - "togetl:source-dialect: tag:n".length();
		StringBuilder edge = new StringBuilder(formatLine);
		
		while (declStart - edge.length() > 64) {
			edge.append("# a filler comment line of no particular interest\n");
		}
		while (edge.length() < declStart - 1) edge.append('#');
		edge.append('\n');
		
		edge.append("togetl:source-dialect: tag:nuke24.net,2026-11:togetl:dialects:Parts\n");
		edge.append("\n=part p1\nname: AcrossTheEdge\n");
		Path straddling = dir.resolve("straddling.tef");
		Files.write(straddling, edge.toString().getBytes(StandardCharsets.UTF_8));
		Path outEdge = dir.resolve("straddling.togetltsv");
		assertEquals(0, ImportCommand.run(new String[] {
			"--dialect", "Parts", "--derive-source-uri", "bitprint",
			"-o", outEdge.toString(), straddling.toString()
		}), "a declaration cut by the window edge is ignored, not resolved from fragments");
		
		// A file short enough to fit the window entirely is at true end
		// of input: its unterminated last line is the document's last
		// line, and a declaration there must still count.
		String noFinalNewline = "#format http://ns.nuke24.net/TEF/Formats/SyntaxV0.3\n" +
			"togetl:source-dialect: tag:nuke24.net,2026-11:togetl:dialects:Parts";
		Path stub = dir.resolve("stub.tef");
		Files.write(stub, noFinalNewline.getBytes(StandardCharsets.UTF_8));
		Path outStub = dir.resolve("stub.togetltsv");
		assertEquals(0, ImportCommand.run(new String[] {
			"--derive-source-uri", "bitprint",
			"-o", outStub.toString(), stub.toString()
		}), "an unterminated final line at true end of input is still gleaned");
	}
	
	private static void testPlantsMapping() throws Exception {
		String text =
				"=terrarium WSITEM-800001\n"
				+ "title: big jar\n"
				+ "component: WSITEM-800002\n"
				+ "status/2024Q2: thriving\n"
				+ "statuses/2022-09-25: foggy\n"
				+ "location/2025-11-11: windowsill\n"
				+ "microchip-number: 985123456789012\n"
				+ "\n"
				+ "=task 2025-10-23-soilify\n"
				+ "subject: WSITEM-800001\n"
				+ "date: 2025-10-23\n"
				+ "\n";
		MappingTEFDialect dialect = new MappingTEFDialect(
				"Plants", MappingTable.load("Plants"));
		DocumentImport source = DocumentImport.of(BlobInfo.of(text.getBytes(StandardCharsets.UTF_8)).withUri("https://example.com/plants.tef"), "tef", "test/1", "vocab/1");
		ImportReport report = new ImportReport();
		List<Statement> statements = collect(dialect,
				text.getBytes(StandardCharsets.UTF_8), source, report);
		String jar = Namespaces.WSITEM_NS + "800001";
		String task = Namespaces.NOTES_NS + "20251023-soilify";
		
		check(has(statements, jar, Namespaces.RDF_TYPE,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "Terrarium").toString()),
				"terrarium typed");
		check(has(statements, task, Namespaces.RDF_TYPE,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "Task").toString()),
				"dated slug task lands in notes: typed workshop:Task");
		check(has(statements, task, net.nuke24.togetl.rdf.IRI.of(Namespaces.FOAF_NS + "primaryTopic"), jar),
				"task subject -> foaf:primaryTopic");
		// quarter precision
		String qObs = Identifiers.observationIri(jar, Namespaces.GENERAL_STATUS.toString(), "2024Q2", "thriving");
		check(has(statements, qObs, Namespaces.SOSA_RESULT_TIME,
				Literal.of("2024Q2", Namespaces.TOGETL_QUARTER).toString()),
				"quarter qualifier types as togetl:quarter");
		// plural family asWritten nudge
		check(reportHas(report, "as-written-field", "terrarium", "statuses/2022-09-25"),
				"statuses family nudged");
		// parent= dual-emission retired: only the specific predicate remains
		check(!has(statements, jar, Namespaces.DCTERMS_IDENTIFIER,
				Literal.of("985123456789012").toString()),
				"microchip no longer dual-emits dcterms:identifier");
		check(has(statements, jar, net.nuke24.togetl.rdf.IRI.of(Namespaces.DCTERMS_NS + "hasPart"), Namespaces.WSITEM_NS + "800002"),
				"component -> dcterms:hasPart");
	}
	
	private static void testStaineditemsMapping() throws Exception {
		String text =
				"=item WSITEM-900001\n"
				+ "short-description: 1.5in cube, test\n"
				+ "coat: Minwax Cherrywood gel stain (2 coats, wiped)\n"
				+ "sanded: 220 grit with palm sander (2018-11-28)\n"
				+ "created: 2018-11-28\n"
				+ "\n"
				+ "=coat-application WSEVENT-300010\n"
				+ "substance-ref: WSTYPE-7001\n"
				+ "applied: 2023-06-07\n"
				+ "applied-using: foam brush\n"
				+ "applied-to: WSITEM-900001\n"
				+ "\n"
				+ "=itwm WSITEM-900002\n"
				+ "title: typo probe\n";
		MappingTEFDialect dialect = new MappingTEFDialect(
				"Staineditems", MappingTable.load("StainedItems"));
		DocumentImport source = DocumentImport.of(BlobInfo.of(text.getBytes(StandardCharsets.UTF_8)).withUri("https://example.com/stained.tef"), "tef", "test/1", "vocab/1");
		ImportReport report = new ImportReport();
		List<Statement> statements = collect(dialect,
				text.getBytes(StandardCharsets.UTF_8), source, report);
		String item = Namespaces.WSITEM_NS + "900001";
		String event = Namespaces.WSITEM_NS + "300010";
		
		check(has(statements, item, Namespaces.RDF_TYPE,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "StainedItem").toString()),
				"item typed workshop:StainedItem");
		// structured coat-application -> PROV activity
		check(has(statements, event, Namespaces.RDF_TYPE,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "CoatApplication").toString()),
				"coat-application typed");
		check(has(statements, event, Namespaces.PROV_USED, Namespaces.WSITEM_NS + "7001"),
				"substance-ref -> prov:used");
		check(has(statements, event, Namespaces.PROV_AT_TIME,
				Literal.of("2023-06-07", Namespaces.XSD_DATE).toString()),
				"applied -> prov:atTime");
		check(has(statements, event,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "appliedTo"), item),
				"applied-to links the event to the item");
		// legacy coat: -> synthetic activity, literal substance, asWritten
		String synthetic = Identifiers.mint("activities", Identifiers.shortSha256(
				(item + "\n" + "Minwax Cherrywood gel stain (2 coats, wiped)")
						.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
		check(has(statements, synthetic, Namespaces.RDF_TYPE,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "CoatApplication").toString()),
				"legacy coat mints a synthetic activity");
		check(has(statements, synthetic,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "substanceName"),
				Literal.of("Minwax Cherrywood gel stain").toString()),
				"substance extracted as literal, never a guessed OID");
		check(has(statements, synthetic, Namespaces.TOGETL_AS_WRITTEN,
				Literal.of("Minwax Cherrywood gel stain (2 coats, wiped)").toString()),
				"raw coat string preserved");
		// lifecycle verb reified like coat: item ->operation-> activity
		String sandedAct = Identifiers.mint("activities", Identifiers.shortSha256(
				(item + "\n" + Namespaces.WORKSHOP_NS + "SandingOperation\n"
						+ "220 grit with palm sander (2018-11-28)")
						.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
		check(has(statements, item,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "sanded"), sandedAct),
				"sanded links item to reified operation");
		check(has(statements, sandedAct, Namespaces.RDF_TYPE,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "SandingOperation").toString()),
				"sanding activity typed");
		check(has(statements, sandedAct, Namespaces.PROV_AT_TIME,
				Literal.of("2018-11-28", Namespaces.XSD_DATE).toString()),
				"sanding date extracted to prov:atTime");
		check(has(statements, sandedAct, Namespaces.TOGETL_AS_WRITTEN,
				Literal.of("220 grit with palm sander (2018-11-28)").toString()),
				"sanding raw preserved on the activity");
		// entry-type typo
		check(has(statements, Namespaces.WSITEM_NS + "900002", Namespaces.TOGETL_AS_WRITTEN,
				Literal.of("itwm").toString()),
				"=itwm typo recorded");
		check(reportHas(report, "as-written-entry", "itwm", ""),
				"=itwm reported");
	}
	
	private static void testOrdersMapping() throws Exception {
		String text =
				"=order WSORDER-200908\n"
				+ "short-description: demel cutting wheels\n"
				+ "placed: 2023-06-27T15:33\n"
				+ "cost: 102.00 USD\n"
				+ "amazon-order-id: 111-1111111-1111111\n"
				+ "amazon-order-id: 112-2222222-2222222\n"
				+ "ebay-order-numbre: 21-0000-1111\n"
				+ "pi-hut-oder-id: PH-9\n"
				+ "ship-to: farmhouse\n"
				+ "shipped-to: Farmhouse\n"
				+ "received: 2023-07-05T18ish\n"
				+ "suborder-of: WSORDER-200909\n"
				+ "note/2025-11-26T13: arrived wet\n"
				+ "\n";
		MappingTEFDialect dialect = new MappingTEFDialect(
				"Orders", MappingTable.load("Orders"));
		DocumentImport source = DocumentImport.of(BlobInfo.of(text.getBytes(StandardCharsets.UTF_8)).withUri("https://example.com/orders.tef"), "tef", "test/1", "vocab/1");
		ImportReport report = new ImportReport();
		List<Statement> statements = collect(dialect,
				text.getBytes(StandardCharsets.UTF_8), source, report);
		String order = Namespaces.WSITEM_NS + "200908";
		
		check(has(statements, order, Namespaces.RDF_TYPE,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "Order").toString()),
				"order typed");
		// multiple amazon ids coexist without conflict; no broader
		// dual-emission since parent= was retired
		check(countObject(statements, Namespaces.DCTERMS_IDENTIFIER,
				Literal.of("111-1111111-1111111").toString()) == 0
				&& countObject(statements, Namespaces.DCTERMS_IDENTIFIER,
						Literal.of("112-2222222-2222222").toString()) == 0,
				"amazon ids stay on their workshop: predicate only");
		check(reportHas(report, "as-written-field", "order", "ebay-order-numbre"),
				"id typo nudged");
		check(reportHas(report, "as-written-field", "order", "pi-hut-oder-id"),
				"single-use vendor id keeps its spelling via asWritten");
		check(has(statements, order,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "cost"),
				Literal.of("102.00 USD", Namespaces.TOGETL_QUANTITY).toString()),
				"cost is a quantity literal with currency as written");
		check(has(statements, order,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "shipTo"),
				Literal.of("Farmhouse").toString()),
				"shipped-to synonym folds into workshop:shipTo");
		check(has(statements, order,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "received"),
				Literal.of("2023-07-05T18", Namespaces.TOGETL_HOUR_DATE_TIME).toString()),
				"hedge trimmed: 18ish -> T18 at its own precision (was lying xsd:dateTime)");
		check(!has(statements, order, Namespaces.DCTERMS_IS_PART_OF,
				Namespaces.WSITEM_NS + "200909"),
				"suborder-of no longer dual-emits isPartOf");
		String noteObs = Identifiers.observationIri(order, Namespaces.GENERAL_NOTE.toString(),
				"2025-11-26T13", "arrived wet");
		check(has(statements, noteObs, Namespaces.SOSA_RESULT_TIME,
				Literal.of("2025-11-26T13", Namespaces.TOGETL_HOUR_DATE_TIME).toString()),
				"note/DATE reifies with hour-precision resultTime");
		check(!reportHas(report, "conflict", "order", "amazon-order-id"),
				"multi ids are legit, not conflicts");
	}
	
	private static void testProjectsMapping() throws Exception {
		String text =
				"=project WSPROJECT-100550\n"
				+ "title: frame for king mattress in Madison\n"
				+ "created: 2022-03-19\n"
				+ "status: done\n"
				+ "status/2024-10-05: done\n"
				+ "status: done (2024-10-05)\n"
				+ "status: done (<2024-10-05>)\n"
				+ "status: done (2024-10-05 Sat)\n"
				+ "status: tabled (2023-11-15; parent project is already \u2018done\u2019) ; reconsider later\n"
				+ "status/2022-01-01: in-progress (2022-05-05)\n"
				+ "status: blocked (needs glue)\n"
				+ "satus/2023-11: in-progress\n"
				+ "result: WSITEM-100874\n"
				+ "result/2024-10-06: WSPROJECT-100550 (leftovers)\n"
				+ "result/2024-10-07: WSITEM-3424 p180\n"
				+ "ideated: 2022-06-03 (work on parts started sooner)\n"
				+ "context: Marvin House\n"
				+ "todo: link to photos\n"
				+ "related-to: WSPROJECT-200365\n"
				+ "tags: bed, madison\n"
				+ "\n"
				+ "=task WSTASK-200251\n"
				+ "subtask-of: WSPROJECT-100550\n"
				+ "\n"
				+ "=project WSPROJECT-100551 - Inline Title Thing\n"
				+ "\nbody after headers\n"
				+ "\n"
				+ "=available-ids\n"
				+ "oid-prefix: urn:oid:1.3.6.1.4.1.44868.260.\n"
				+ "reserved-for: extra board\n"
				+ "\n";
		MappingTEFDialect dialect = new MappingTEFDialect(
				"Projects", MappingTable.load("Projects"));
		DocumentImport source = DocumentImport.of(BlobInfo.of(text.getBytes(StandardCharsets.UTF_8)).withUri("https://example.com/projects.tef"), "tef", "test/1", "vocab/1");
		ImportReport report = new ImportReport();
		List<Statement> statements = collect(dialect,
				text.getBytes(StandardCharsets.UTF_8), source, report);
		String proj = Namespaces.WSITEM_NS + "100550";
		String task = Namespaces.WSITEM_NS + "200251";
		
		check(has(statements, proj, Namespaces.RDF_TYPE,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "Project").toString()),
				"project typed");
		check(has(statements, proj,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.DCTERMS_NS + "created"),
				Literal.of("2022-03-19", Namespaces.XSD_DATE).toString()),
				"created -> dcterms:created typed");
		check(has(statements, proj,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.GENERAL_STATUS.toString()),
				Literal.of("done").toString()),
				"bare status is a direct assertion");
		// status/2024-10-05 -> dated observation
		String obs = Identifiers.observationIri(proj, Namespaces.GENERAL_STATUS.toString(),
				"2024-10-05", "done");
		check(has(statements, proj,
						net.nuke24.togetl.rdf.IRI.of(Namespaces.GENERAL_STATUS.toString()), obs),
				"subject links to its dated observation (no orphan nodes)");
		check(has(statements, obs, Namespaces.SOSA_RESULT_TIME,
				Literal.of("2024-10-05", Namespaces.XSD_DATE).toString()),
				"status/DATE mints observation with resultTime");
		check(has(statements, obs, Namespaces.SOSA_OBSERVED_PROPERTY,
				Namespaces.GENERAL_STATUS.toString()), "status observable");
		// typo base warns but still observes
		String typoObs = Identifiers.observationIri(proj, Namespaces.GENERAL_STATUS.toString(),
				"2023-11", "in-progress");
		check(has(statements, typoObs, Namespaces.RDF_TYPE,
				Namespaces.SOSA_OBSERVATION.toString()),
				"satus/ typo still mints observation");
		check(has(statements, typoObs, Namespaces.SOSA_RESULT_TIME,
				Literal.of("2023-11", Namespaces.XSD_GYEAR_MONTH).toString()),
				"year-month qualifier types as gYearMonth, not date");
		check(!has(statements, typoObs, Namespaces.SOSA_USED_PROCEDURE,
				Namespaces.THINGIES_NS + "procedure:2023-11"),
				"pure-numeric qualifier is never a procedure");
		check(reportHas(report, "as-written-field", "project", "satus/2023-11"),
				"satus typo reported");
		// Value decorations parse into claim structure.
		net.nuke24.togetl.rdf.IRI statusPred =
				net.nuke24.togetl.rdf.IRI.of(Namespaces.GENERAL_STATUS.toString());
		String eqObs = Identifiers.observationIri(proj, Namespaces.GENERAL_STATUS.toString(),
				"2024-10-05", "done");
		check(countObject(statements, statusPred, eqObs) == 1,
				"status: done (DATE) merges into the status/DATE: node across bracket/weekday spellings");
		check(reportHas(report, "as-written-field", "project", "status"),
				"weekday date aside reports non-canonical spelling");
		String tabledObs = Identifiers.observationIri(proj, Namespaces.GENERAL_STATUS.toString(),
				"2023-11-15", "tabled");
		check(has(statements, tabledObs, Namespaces.SOSA_RESULT_TIME,
					Literal.of("2023-11-15", Namespaces.XSD_DATE).toString())
				&& has(statements, tabledObs, Namespaces.RDFS_COMMENT,
						Literal.of("parent project is already \u2018done\u2019").toString())
				&& has(statements, tabledObs, Namespaces.RDFS_COMMENT,
						Literal.of("reconsider later").toString()),
				"date+comment in one paren, plus trailing semicolon comment");
		String conflictObs = Identifiers.observationIri(proj, Namespaces.GENERAL_STATUS.toString(),
				"2022-01-01", "in-progress");
		check(has(statements, conflictObs, Namespaces.SOSA_RESULT_TIME,
					Literal.of("2022-01-01", Namespaces.XSD_DATE).toString())
				&& has(statements, conflictObs, Namespaces.SOSA_RESULT_TIME,
						Literal.of("2022-05-05", Namespaces.XSD_DATE).toString())
				&& countObject(statements, statusPred, conflictObs) == 1,
				"dates both ways: one record, both accepted, merged node");
		check(reportHas(report, "aside-date-conflict", "project", "status/*"),
				"double date warns in the report");
		String blockedObs = Identifiers.observationIri(proj, Namespaces.GENERAL_STATUS.toString(),
				"", "blocked");
		check(has(statements, proj, statusPred, blockedObs)
				&& has(statements, blockedObs, Namespaces.RDFS_COMMENT,
						Literal.of("needs glue").toString()),
				"comment-only aside promotes to observation (bare status stays direct)");
		// result: refOrPlain resolves a short name to an IRI quietly
		check(has(statements, proj,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "result"),
				Namespaces.WSITEM_NS + "100874"),
				"refOrPlain resolved WSITEM result");
		check(!reportHas(report, "unparsed-value", "project", "result"),
				"prose-shaped result would NOT be a defect either (no report here)");
		String resultPred = Namespaces.WORKSHOP_NS + "result";
		String resultObs = Identifiers.observationIri(proj, resultPred,
				"2024-10-06", "WSPROJECT-100550");
		check(has(statements, proj,
				net.nuke24.togetl.rdf.IRI.of(resultPred), resultObs),
				"result/DATE reifies like status/DATE");
		check(has(statements, resultObs, Namespaces.SOSA_HAS_SIMPLE_RESULT,
				Namespaces.WSITEM_NS + "100550"),
				"result=refOrPlain resolves the observation's core through the pipeline");
		check(has(statements, resultObs, Namespaces.RDFS_COMMENT,
				Literal.of("leftovers").toString()),
				"aside on a refOrPlain result stays a comment");
		String pageObs = Identifiers.observationIri(proj, resultPred,
				"2024-10-07", "WSITEM-3424 p180");
		check(has(statements, pageObs, Namespaces.SOSA_HAS_SIMPLE_RESULT,
				Namespaces.WSITEM_NS + "3424#p180"),
				"page shorthand splats onto the result edge, same grammar as see-also");
		// parent= retired: related-to keeps only its own predicate
		check(!has(statements, proj, Namespaces.GENERAL_SEE_ALSO, Namespaces.WSITEM_NS + "200365"),
				"related-to no longer dual-emits seeAlso");
		check(has(statements, proj,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "relatedTo"),
				Namespaces.WSITEM_NS + "200365"),
				"related-to keeps its own predicate");
		check(has(statements, proj,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.SCHEMA_NS + "keywords"),
				Literal.of("bed").toString()),
				"tags -> schema:keywords");
		// subtask-of: own predicate only since parent= was retired
		check(!has(statements, task, Namespaces.DCTERMS_IS_PART_OF, proj),
				"subtask child no longer dual-emits isPartOf");
		// inline-title idiom: subject derives from leading id, tail becomes title
		String inline = Namespaces.WSITEM_NS + "100551";
		check(has(statements, inline, Namespaces.RDF_TYPE,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "Project").toString()),
				"inline-title project got its subject via id split");
		check(has(statements, inline,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.DCTERMS_NS + "title"),
				Literal.of("Inline Title Thing").toString()),
				"inline title emitted as dcterms:title");
		// available-ids skipped silently
		check(!reportHas(report, "unmapped-entry-type", "available-ids", ""),
				"available-ids not reported as unmapped");
		check(!reportHas(report, "unmapped-field", "available-ids", "oid-prefix"),
				"available-ids fields not reported");
		// owner field calls: ideated == status/DATE:conceived; context literal;
		// todo silently ignored (no statements, no report rows)
		String ideatedObs = Identifiers.observationIri(proj, Namespaces.GENERAL_STATUS.toString(),
				"", "2022-06-03");
		check(has(statements, ideatedObs, Namespaces.SOSA_HAS_SIMPLE_RESULT,
				Literal.of("conceived").toString()),
				"ideated becomes status observation with value=conceived");
		check(has(statements, ideatedObs, Namespaces.RDFS_COMMENT,
				Literal.of("work on parts started sooner").toString()),
				"ideated aside becomes rdfs:comment on the observation");
		check(has(statements, ideatedObs, Namespaces.SOSA_RESULT_TIME,
				Literal.of("2022-06-03", Namespaces.XSD_DATE).toString()),
				"ideated date-from-value becomes resultTime");
		check(has(statements, proj,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "context"),
				Literal.of("Marvin House").toString()),
				"context is a free-form literal field");
		check(!reportHas(report, "unmapped-field", "project", "todo"),
				"todo ignored silently");
		for (Statement statement : statements) {
			check(!statement.getPredicate().equals(Namespaces.togetl("ignored")),
					"togetl:ignored never appears in output");
		}
	}
	
	private static void testBintypesMapping() throws Exception {
		String text =
				"=type WSTYPE-4001\n"
				+ "title: Large Menards Bin / Tough Box\n"
				+ "volume: 27 gallon\n"
				+ "listed-volume: 28 gallon\n"
				+ "photo-ref: urn:bitprint:MMA4EFYA7552TAH76Y2G5SVZ2OBB63AA"
				+ ".2S6PADZROMSPHCE5DZLORQX7XQ4WAW52J6DQJPY\n"
				+ "upc: 0 73140 64268 4\n"
				+ "similar-to: WSTYPE-4016\n"
				+ "stacks-on: WSTYPE-4007 lid\n"
				+ "height/without-lid: 13 in\n"
				+ "note/2025-11-13: cement lid seen at Depot\n"
				+ "\n"
				+ "=type WSTYPE-40221\n"
				+ "family: WSTYPE-4022\n"
				+ "lid: WSTYPE-40222\n"
				+ "\nInset is 15+1/2 wide.\n";
		byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
		DocumentImport source = DocumentImport.of(BlobInfo.of(bytes).withUri("https://example.com/bins.tef"), "tef", "test/1", "vocab/1");
		ImportReport report = new ImportReport();
		MappingTEFDialect dialect = new MappingTEFDialect(
				"Bintypes", MappingTable.load("BinTypes"));
		List<Statement> statements = collect(dialect, bytes, source, report);
		String bin = Namespaces.WSITEM_NS + "4001";
		String photo = "urn:bitprint:MMA4EFYA7552TAH76Y2G5SVZ2OBB63AA"
				+ ".2S6PADZROMSPHCE5DZLORQX7XQ4WAW52J6DQJPY";
		
		check(has(statements, bin, Namespaces.RDF_TYPE,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "BinType").toString()),
				"bin typed workshop:BinType");
		check(has(statements, bin,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.DCTERMS_NS + "title"),
				Literal.of("Large Menards Bin / Tough Box").toString()),
				"title via borrowed dcterms:title");
		check(has(statements, bin,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "volume"),
				Literal.of("27 gallon", Namespaces.TOGETL_QUANTITY).toString()),
				"volume is a compact quantity literal");
		// parent= retired: workshop:volume is no longer auto-mirrored; the
		// subproperty-of header in domain.tef carries the relation.
		check(has(statements, bin,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "advertisedVolume"),
				Literal.of("28 gallon", Namespaces.TOGETL_QUANTITY).toString()),
				"listed-volume canonicalized to workshop:advertisedVolume");
		check(!has(statements, bin,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "volume"),
				Literal.of("28 gallon", Namespaces.TOGETL_QUANTITY).toString()),
				"advertised-volume no longer dual-emits workshop:volume");
		check(reportHas(report, "as-written-field", "type", "listed-volume"),
				"listed-volume nudged (advertised-volume is canonical)");
		check(!has(statements, bin,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.DCTERMS_NS + "alternative"),
				Literal.of("Large Menards Bin / Tough Box").toString()),
				"dcterms:alternative not reused for title");
		check(!has(statements, bin,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.FOAF_NS + "depiction"), photo),
				"photo-ref no longer dual-emits foaf:depiction");
		check(has(statements, bin, Namespaces.GENERAL_PHOTO, photo),
				"photo-ref maps to general:photo like everywhere else");
		check(!has(statements, bin, Namespaces.DCTERMS_IDENTIFIER,
				Literal.of("0 73140 64268 4").toString()),
				"upc no longer dual-emits dcterms:identifier");
		check(!has(statements, bin, Namespaces.GENERAL_SEE_ALSO, Namespaces.WSITEM_NS + "4016"),
				"similar-to no longer dual-emits general:seeAlso");
		check(has(statements, bin,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "similarTo"),
				Namespaces.WSITEM_NS + "4016"),
				"similar-to keeps its own predicate");
		// No whitespace salvage: "WSTYPE-4007 lid" is a miss now — the
		// structural channels are "(lid)" and "; lid".
		check(has(statements, bin,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "stacksOnLidOf"),
				Literal.of("WSTYPE-4007 lid").toString()),
				"stacks-on claims the whole phrase as literal");
		check(!has(statements, bin,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "stacksOnLidOf"),
				Namespaces.WSITEM_NS + "4007"),
				"and not the salvaged leading token");
		check(reportHas(report, "unparsed-value", "type", "stacks-on"),
				"the miss is a defect, on the fix list");

		// photo-ref is now a parent= synonym, not an asWritten merge.
		check(!reportHas(report, "as-written-field", "type", "photo-ref"),
				"photo-ref no longer flagged as a spelling variant");
		
		// slice 2: qualified measurement header -> reified sosa:Observation
		String obs = Identifiers.observationIri(bin, Namespaces.WORKSHOP_NS + "height",
				"without-lid", "13 in");
		check(has(statements, obs, Namespaces.RDF_TYPE, Namespaces.SOSA_OBSERVATION.toString()),
				"qualified header mints an observation node");
		check(has(statements, obs, Namespaces.SOSA_HAS_FEATURE_OF_INTEREST, bin),
				"observation links to the bin");
		check(has(statements, obs, Namespaces.SOSA_OBSERVED_PROPERTY,
				Namespaces.WORKSHOP_NS + "height"),
				"observedProperty is the (pun) property IRI");
		check(has(statements, obs, Namespaces.SOSA_HAS_SIMPLE_RESULT,
				Literal.of("13 in", Namespaces.TOGETL_QUANTITY).toString()),
				"result keeps the quantity datatype");
		check(has(statements, obs, Namespaces.SOSA_USED_PROCEDURE,
				Namespaces.THINGIES_NS + "procedure:without-lid"),
				"state qualifier -> reusable procedure individual");
		check(has(statements, Namespaces.THINGIES_NS + "procedure:without-lid",
				Namespaces.RDF_TYPE, Namespaces.SOSA_PROCEDURE.toString()),
				"procedure individual is typed");
		// dated note header -> observation with resultTime
		String noteObs = Identifiers.observationIri(bin, Namespaces.GENERAL_NOTE.toString(),
				"2025-11-13", "cement lid seen at Depot");
		check(has(statements, noteObs, Namespaces.SOSA_RESULT_TIME,
				Literal.of("2025-11-13", Namespaces.XSD_DATE).toString()),
				"date qualifier -> sosa:resultTime");
		String box = Namespaces.WSITEM_NS + "40221";
		check(has(statements, box,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "variantOf"),
				Namespaces.WSITEM_NS + "4022"),
				"child box links back to family (flat-entry model)");
		check(has(statements, box,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "hasLid"),
				Namespaces.WSITEM_NS + "40222"),
				"box links forward to its lid id");
		check(!reportHas(report, "unmapped-field", "type", "height/without-lid"),
				"qualified dimension header no longer unmapped");
	}
	
	private static void testBintypesSimilarToNoInherit() throws Exception {
		// similar-to means "pretend this entry has ~the same headers as that
		// one" (author shorthand). We record the POINTER but must NOT copy the
		// target's headers onto the referrer (owner decision 2026-12-02).
		String text =
				"=type WSTYPE-4016\n"
				+ "title: Target Bin\n"
				+ "volume: 27 gallon\n"
				+ "\n"
				+ "=type WSTYPE-4017\n"
				+ "similar-to: WSTYPE-4016\n"
				+ "\n";
		MappingTEFDialect dialect = new MappingTEFDialect(
				"Bintypes", MappingTable.load("BinTypes"));
		DocumentImport source = DocumentImport.of(BlobInfo.of(text.getBytes(StandardCharsets.UTF_8)).withUri("https://example.com/bins.tef"), "tef", "test/1", "vocab/1");
		List<Statement> statements = collect(dialect,
				text.getBytes(StandardCharsets.UTF_8), source, new ImportReport());
		String referrer = Namespaces.WSITEM_NS + "4017";
		String target = Namespaces.WSITEM_NS + "4016";
		
		check(has(statements, referrer,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "similarTo"), target),
				"similar-to recorded as a pointer");
		check(!has(statements, referrer,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.DCTERMS_NS + "title"),
				Literal.of("Target Bin").toString()),
				"referrer does NOT inherit target title");
		check(!has(statements, referrer,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.WORKSHOP_NS + "volume"),
				Literal.of("27 gallon", Namespaces.TOGETL_QUANTITY).toString()),
				"referrer does NOT inherit target volume");
	}
	
	private static void testPartsMapping() throws Exception {
		String text =
				"=part p2700\n"
				+ "short-description: Widget\n"
				+ "tags: a, b\n"
				+ "member-of: p2\n"
				+ "see-also: tag:nuke24.net,2026-11:notes:20261103-large-terrarium-with-large-water-pot\n"
				+ "stl-file: p2700.stl\turn:bitprint:ABC\n"
				+ "stl-file:\n"
				+ "csg-file: p2700.csg\turn:bitprint:ABC\n"
				+ "csg-file: legacy.csg\turn:sha1:SHA1DIGEST\n"
				+ "openscad-rendering-ref: http://example.com/p2700.png\n"
				+ "openscad-rendering-ref: p2700-render.png\turn:bitprint:DEF\n"
				+ "mystery: value\n"
				+ "tef:content-type: text/org\n"
				+ "\n"
				+ "A part.\n";
		byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
		String sourceUri = "https://example.com/data.tef";
		DocumentImport source = DocumentImport.of(BlobInfo.of(bytes).withUri(sourceUri), "tef", "test/1", "vocab/1");
		ImportReport report = new ImportReport();
		MappingTEFDialect dialect = new MappingTEFDialect(
				"Parts", MappingTable.load("Parts"));
		
		List<Statement> statements = collect(dialect, bytes, source, report);
		String part = Namespaces.PARTS3D_PARTS_NS + "2700";
		
		check(has(statements, part, Namespaces.RDF_TYPE, Namespaces.PARTS3D_PART.toString()),
				"part type");
		check(has(statements, part, Namespaces.GENERAL_SHORT_DESCRIPTION,
				Literal.of("Widget").toString()), "short description");
		check(has(statements, part, Namespaces.GENERAL_TAG, Literal.of("a").toString()),
				"first tag");
		check(has(statements, part, Namespaces.GENERAL_TAG, Literal.of("b").toString()),
				"second tag");
		check(has(statements, part, Namespaces.GENERAL_IS_MEMBER_OF,
				Identifiers.shortNameToUri("p2")), "member-of resolves to a part IRI");
		check(has(statements, part, Namespaces.GENERAL_SEE_ALSO,
			"tag:nuke24.net,2026-11:notes:20261103-large-terrarium-with-large-water-pot"),
			"csvPartRef passes a comma'd tag URI through whole (the see-also bug)");
		check(!reportHas(report, "unparsed-value", "part", "see-also"),
			"and the tag-URI see-also is not reported as a miss");
		check(!has(statements, part, Namespaces.TOGETL_DOCUMENT_LINK, source.getDocumentIri()),
				"mapped part should not be linked to source TEF document");
		String stlResource = "http://3dp-files.nuke24.net/uri-res/raw/urn:bitprint:ABC/p2700.stl";
		check(has(statements, part, Namespaces.PARTS3D_STL_FILE, stlResource),
				"stl file resource URL");
		check(reportHas(report, "empty-value", "part", "stl-file"), "empty fileRef is reported");
		int stlStatements = 0;
		for (Statement s : statements) {
			if (s.getPredicate().equals(Namespaces.PARTS3D_STL_FILE)) {
				stlStatements++;
			}
		}
		assertEquals(1, stlStatements, "empty fileRef emits no dangling node");
		check(has(statements, part, Namespaces.PARTS3D_CSG_FILE,
				"http://wherever-files.nuke24.net/uri-res/raw/urn:bitprint:ABC/p2700.csg"),
				"non-STL file resource URL stays on wherever-files");
		check(has(statements, part, Namespaces.PARTS3D_CSG_FILE,
				"http://wherever-files.nuke24.net/uri-res/raw/urn:sha1:SHA1DIGEST/legacy.csg"),
				"urn:sha1 refs canonicalize to the gateway URL too (AGENTS.md)");
		check(!has(statements, stlResource, Namespaces.GENERAL_FILENAME,
				Literal.of("p2700.stl").toString()), "canonical file URL does not duplicate filename");
		check(!has(statements, stlResource, Namespaces.RDF_TYPE,
				Namespaces.TOGETL_FILE.toString()), "canonical file URL does not duplicate file type");
		check(has(statements, part, Namespaces.PARTS3D_OPENSCAD_RENDERING,
				"http://example.com/p2700.png"), "rendering reference");
		check(has(statements, part, Namespaces.PARTS3D_OPENSCAD_RENDERING,
				"http://picture-files.nuke24.net/uri-res/raw/urn:bitprint:DEF/p2700-render.png"),
				"image fileRef URL goes to picture-files");
		check(has(statements, part,
				net.nuke24.togetl.rdf.IRI.of(Namespaces.DCTERMS_NS + "description"),
				Literal.of("A part.\n", null, "text/org").toString()),
				"object entry content becomes a description carrying the media type");
		check(!has(statements, part, Namespaces.GENERAL_CONTENT_TYPE, "data:,text/org"),
				"mapped subject gets no separate togetl:contentType statement");
		check(!reportHas(report, "unmapped-field", "part", "tef:content-type"),
				"content-type header is consumed, not reported unmapped");
		check(reportHas(report, "unmapped-field", "part", "mystery"),
				"unknown field is reported");
		assertEquals(0, countObject(statements, Namespaces.TEF_KEY, Literal.of("mystery").toString()),
				"unknown field is not emitted as TEF structure in mapped dialect");
		check(!has(statements, part, Namespaces.TEF_ENTRY_TYPE, Literal.of("part").toString()),
				"mapped subject does not get TEF entry metadata");
	}
	
	private static void testEntryContentTypes() throws Exception {
		String text =
				"=part p2701\n"
				+ "tef:content-type: text org\n"
				+ "\n"
				+ "No type for this.\n"
				+ "\n"
				+ "=part p2702\n"
				+ "tef:content-type: text/markdown\n"
				+ "tef:content-type: application/json\n"
				+ "\n"
				+ "Conflicting types; first wins.\n"
				+ "\n"
				+ "=part p2703\n"
				+ "tef:content-type: text/plain;charset=utf-8\n"
				+ "\n"
				+ "Parameters ride along.\n";
		byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
		DocumentImport source = DocumentImport.of(BlobInfo.of(bytes).withUri("https://example.com/types.tef"), "tef", "test/1", "vocab/1");
		ImportReport report = new ImportReport();
		MappingTEFDialect dialect = new MappingTEFDialect(
				"Parts", MappingTable.load("Parts"));
		List<Statement> statements = collect(dialect, bytes, source, report);
		
		check(has(statements, Namespaces.PARTS3D_PARTS_NS + "2701",
					net.nuke24.togetl.rdf.IRI.of(Namespaces.DCTERMS_NS + "description"),
				Literal.of("No type for this.\n").toString()),
				"invalid media type is dropped from the literal");
		check(reportHas(report, "unparsed-value", "part", "tef:content-type"),
				"invalid media type is reported");
		check(has(statements, Namespaces.PARTS3D_PARTS_NS + "2702",
					net.nuke24.togetl.rdf.IRI.of(Namespaces.DCTERMS_NS + "description"),
				Literal.of("Conflicting types; first wins.\n", null, "text/markdown").toString()),
				"first valid media type wins on conflict");
		check(reportHas(report, "conflict", "part", "tef:content-type"),
				"differing media types are reported as a conflict");
		check(has(statements, Namespaces.PARTS3D_PARTS_NS + "2703",
				net.nuke24.togetl.rdf.IRI.of(Namespaces.DCTERMS_NS + "description"),
				Literal.of("Parameters ride along.\n", null, "text/plain;charset=utf-8").toString()),
				"media type parameters are preserved");
	}
	
	private static void testPartsReferenceAnnotations() throws Exception {
		String text =
				"=part p2700\n"
				+ "short-description: cap for cans; 3-inch OD\n"
				+ "see-also: p2326 ; shorter and slimmer\n"
				+ "see-also: WSITEM-3424 p180\n"
				+ "member-of: p2 ;\n"
				+ "obsoleted-by: p2199 ; unless you like the asymmetry\n"
				+ "stl-file: p2700.stl\turn:bitprint:ABC ; printed in PETG\n"
				+ "image-ref: http://example.com/p2700.png ; back view\n"
				+ "\n";
		byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
		DocumentImport source = DocumentImport.of(BlobInfo.of(bytes).withUri("https://example.com/annotations.tef"), "tef", "test/1", "vocab/1");
		ImportReport report = new ImportReport();
		MappingTEFDialect dialect = new MappingTEFDialect(
				"Parts", MappingTable.load("Parts"));

		List<Statement> statements = collect(dialect, bytes, source, report);
		String part = Namespaces.PARTS3D_PARTS_NS + "2700";

		check(has(statements, part, Namespaces.GENERAL_SHORT_DESCRIPTION,
				Literal.of("cap for cans; 3-inch OD").toString()),
				"plain field keeps its semicolon");
		check(has(statements, part, Namespaces.GENERAL_SEE_ALSO,
				Identifiers.shortNameToUri("p2326")), "see-also annotation is not part of the reference");
		check(has(statements, part, Namespaces.GENERAL_SEE_ALSO,
				Namespaces.WSITEM_NS + "3424#p180"), "see-also WSITEM page reference resolves to fragment IRI");
		check(has(statements, part, Namespaces.GENERAL_IS_MEMBER_OF,
				Identifiers.shortNameToUri("p2")), "member-of with empty annotation");
		check(has(statements, part, Namespaces.GENERAL_OBSOLETED_BY,
				Identifiers.shortNameToUri("p2199")), "obsoleted-by annotation is not part of the reference");
		check(has(statements, part, Namespaces.PARTS3D_STL_FILE,
				"http://3dp-files.nuke24.net/uri-res/raw/urn:bitprint:ABC/p2700.stl"),
				"file annotation is not part of the file reference");
		check(has(statements, part, Namespaces.GENERAL_IMAGE,
				"http://example.com/p2700.png"), "iri annotation is not part of the IRI");
	}
	
	private static void testPartsConflicts() throws Exception {
		String text =
				"=part p1\n"
				+ "short-description: first\n"
				+ "tags: a\n"
				+ "\n"
				+ "=part p1\n"
				+ "short-description: second\n"
				+ "tags: b\n"
				+ "\n"
				+ "=part p2\n"
				+ "short-description: same\n"
				+ "\n"
				+ "=part p2\n"
				+ "short-description: same\n";
		byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
		String sourceUri = "https://example.com/conflicts.tef";
		DocumentImport source = DocumentImport.of(BlobInfo.of(bytes).withUri(sourceUri), "tef", "test/1", "vocab/1");
		ImportReport report = new ImportReport();
		MappingTEFDialect dialect = new MappingTEFDialect(
				"Parts", MappingTable.load("Parts"));
				
		List<Statement> statements = collect(dialect, bytes, source, report);
		
		assertEquals(1, countObject(statements, Namespaces.GENERAL_SHORT_DESCRIPTION,
				Literal.of("first").toString()), "first value kept");
		assertEquals(1, countObject(statements, Namespaces.GENERAL_SHORT_DESCRIPTION,
				Literal.of("second").toString()), "conflicting value kept");
		check(reportHas(report, "conflict", "part", "short-description"),
				"functional conflict is reported");
		assertEquals(1, countObject(statements, Namespaces.GENERAL_TAG, Literal.of("a").toString()),
				"multi-valued field keeps a");
		assertEquals(1, countObject(statements, Namespaces.GENERAL_TAG, Literal.of("b").toString()),
				"multi-valued field keeps b");
		assertEquals(1, countObject(statements, Namespaces.GENERAL_SHORT_DESCRIPTION,
				Literal.of("same").toString()), "identical duplicate is deduplicated");
	}
	
	private static void testImportReportTsv() throws Exception {
		ImportReport report = new ImportReport();
		report.record(ImportReport.UNMAPPED_FIELD, "part", "mystery", SourcePosition.atOffset(1, 2));
		report.record(ImportReport.UNMAPPED_FIELD, "part", "mystery", SourcePosition.atOffset(8, 0));
		report.record(ImportReport.CONFLICT, "part", "name", SourcePosition.spanOffsets(2, 0, 2, 4));
		report.record(ImportReport.UNMAPPED_DIRECTIVE, "", "custom", null);
		assertEquals(4, report.getOccurrenceCount(), "aggregated occurrence count");
		
		int mysteryCount = 0;
		for (ImportReport.Row row : report.getRows()) {
			if (ImportReport.UNMAPPED_FIELD.equals(row.getKind())
					&& "mystery".equals(row.getField())) {
				mysteryCount = row.getCount();
			}
		}
		assertEquals(2, mysteryCount, "duplicate rows are aggregated");
		
		StringWriter out = new StringWriter();
		report.writeTsv(out);
		
		// Sections: a sourced report must round-trip its source attribution.
		ImportReport sourced = new ImportReport();
		sourced.setActiveSource("tag:nuke24.net,2026-11:togetl:document-imports:cafe0000");
		sourced.record(ImportReport.UNMAPPED_FIELD, "part", "zeta", SourcePosition.atOffset(3, 0));
		StringWriter sourcedOut = new StringWriter();
		sourced.writeTsv(sourcedOut);
		check(sourcedOut.toString().contains(ImportReport.SECTION_PREFIX
					+ "tag:nuke24.net,2026-11:togetl:document-imports:cafe0000"),
				"sourced report writes a section marker");
		List<ImportReport.Row> sourcedBack = ImportReport.readTsv(
				new StringReader(sourcedOut.toString()), "sourced.tsv");
		assertEquals(1, sourcedBack.size(), "sourced row count");
		assertEquals("tag:nuke24.net,2026-11:togetl:document-imports:cafe0000",
				sourcedBack.get(0).getSource(), "section marker round-trips onto the row");
		List<ImportReport.Row> expected = report.getRows();
		List<ImportReport.Row> actual = ImportReport.readTsv(
				new StringReader(out.toString()), "report.tsv");
		assertEquals("", report.getRows().get(0).getSource().equals(
					actual.get(0).getSource()) ? "" : "mismatch",
				"unsourced report keeps empty sources through the round trip");

		assertEquals(expected.size(), actual.size(), "round-trip row count");
		for (int i = 0; i < expected.size(); i++) {
			ImportReport.Row expectedRow = expected.get(i);
			ImportReport.Row actualRow = actual.get(i);
			assertEquals(expectedRow.getKind(), actualRow.getKind(), "round-trip kind");
			assertEquals(expectedRow.getEntryType(), actualRow.getEntryType(),
					"round-trip entry type");
			assertEquals(expectedRow.getField(), actualRow.getField(), "round-trip field");
			assertEquals(expectedRow.getCount(), actualRow.getCount(), "round-trip count");
			assertEquals(expectedRow.getFirstPosition(), actualRow.getFirstPosition(),
					"round-trip first position");
		}
		
		List<ImportReport.Row> kindRows = ImportReport.readTsv(new StringReader(
				ImportReport.TSV_HEADER + "\n"
				+ "kind\tpart\tfoo\t1\tL1C1\n"
				+ "conflict\tpart\tname\t2\tL2C1...L2C5\n"), "report.tsv");
		assertEquals(2, kindRows.size(), "header is recognized structurally");
		assertEquals("kind", kindRows.get(0).getKind(),
				"a data row whose kind is 'kind' is not treated as a header");
		assertEquals(SourcePosition.atOffset(0, 0), kindRows.get(0).getFirstPosition(),
				"single position parsed");
		assertEquals(SourcePosition.spanOffsets(1, 0, 1, 4), kindRows.get(1).getFirstPosition(),
				"span position parsed");
		
		checkReportParseError(
				ImportReport.TSV_HEADER + "\n"
				+ "conflict\tpart\tname\t1\n",
				2, "expected 5 report columns");
		checkReportParseError(
				ImportReport.TSV_HEADER + "\n"
				+ "conflict\tpart\tname\tx\tL1C1\n",
				2, "invalid report count");
		checkReportParseError(
				ImportReport.TSV_HEADER + "\n"
				+ "conflict\tpart\tname\t0\tL1C1\n",
				2, "count must be >= 1");
		checkReportParseError(
				ImportReport.TSV_HEADER + "\n"
				+ "conflict\tpart\tname\t1\t\n",
				2, "invalid report position");
	}
	
	private static void checkReportParseError(String text, int line, String fragment)
			throws Exception {
		try {
			ImportReport.readTsv(new StringReader(text), "report.tsv");
			check(false, "report should be rejected: " + fragment);
		} catch (ReportParseException expected) {
			assertEquals(line, expected.getLineNumber(), "report error line");
			assertEquals("report.tsv", expected.getSourceName(), "report error source");
			check(expected.getMessage().contains(fragment),
					"report error should mention '" + fragment + "': " + expected.getMessage());
		}
	}
	
	private static void testNamespacesMapping() throws Exception {
		String text =
				"=namespace http://example.com/ns/ \n"
				+ "project-homepage-url: https://example.com/\n"
				+ "short-description: Example namespace\n"
				+ "\n"
				+ "=type http://example.com/ns/Thing\n"
				+ "short-description: A thing.\n"
				+ "\n"
				+ "=attribute http://example.com/ns/prop\n"
				+ "=datatype http://example.com/ns/Type\n"
				+ "=format http://example.com/ns/Format\n"
				+ "=projbase urn:oid:1.2.3\n"
				+ "title: Project\n";
		byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
		String sourceUri = "https://example.com/namespaces.tef";
		DocumentImport source = DocumentImport.of(BlobInfo.of(bytes).withUri(sourceUri), "tef", "test/1", "vocab/1");
		ImportReport report = new ImportReport();
		MappingTEFDialect dialect = new MappingTEFDialect(
				"Namespaces", MappingTable.load("Namespaces"));
				
		List<Statement> statements = collect(dialect, bytes, source, report);
		
		check(has(statements, "http://example.com/ns/", Namespaces.RDF_TYPE,
				Namespaces.TOGETL_NAMESPACE.toString()), "namespace type and trimmed subject");
		check(has(statements, "http://example.com/ns/", Namespaces.GENERAL_PROJECT_HOMEPAGE,
				"https://example.com/"), "project homepage");
		check(has(statements, "http://example.com/ns/Thing", Namespaces.RDF_TYPE,
				Namespaces.RDFS_CLASS.toString()), "type is a class");
		check(has(statements, "http://example.com/ns/prop", Namespaces.RDF_TYPE,
				Namespaces.RDF_PROPERTY.toString()), "attribute is a property");
		check(has(statements, "http://example.com/ns/Type", Namespaces.RDF_TYPE,
				Namespaces.RDFS_DATATYPE.toString()), "datatype is a datatype");
		check(has(statements, "http://example.com/ns/Format", Namespaces.RDF_TYPE,
				Namespaces.GENERAL_FORMAT_CLASS.toString()), "format is a format");
		check(has(statements, "urn:oid:1.2.3", Namespaces.RDF_TYPE,
				Namespaces.PROJBASE_PROJBASE.toString()), "project base");
		check(has(statements, "urn:oid:1.2.3", Namespaces.GENERAL_TITLE,
				Literal.of("Project").toString()), "project title");
	}
	
	private static void testVocabularyReport() throws Exception {
		Vocabulary vocabulary = VocabularyLoader.loadDefaults();
		List<MappingTable> tables = new ArrayList<MappingTable>();
		for (Path path : MappingTable.defaultFiles()) {
			tables.add(MappingTable.load(path.toString()));
		}
		VocabularyReport report = VocabularyReport.analyze(vocabulary, tables);
		
		check(vocabulary.size() > 0, "vocabulary definitions were loaded");
		check(!report.hasUndefined(), "all mapping terms are defined");
		assertEquals(0, report.count(VocabularyReport.UNDEFINED), "no undefined terms");
		assertEquals(0, report.count(VocabularyReport.PROPOSED), "no proposed terms");
		assertEquals(0, report.count(VocabularyReport.DUPLICATE), "no duplicate terms");
		
		boolean found = false;
		for (VocabularyReport.Row row : report.getRows()) {
			if (row.getTerm().equals(Namespaces.GENERAL_SHORT_DESCRIPTION.toString())) {
				found = true;
				assertEquals(VocabularyReport.OK, row.getStatus(), "shortDescription status");
			}
		}
		check(found, "shortDescription appears in the report");
	}
	
	private static void testNamespaceCatalog() throws Exception {
		Vocabulary vocabulary = VocabularyLoader.loadDefaults();
		check(vocabulary.size() > 0, "vocabulary definitions were loaded");
		for (Field field : Namespaces.class.getFields()) {
			String term;
			if (field.getType() == IRI.class) {
				term = field.get(null).toString();
			} else if (field.getType() == String.class && field.getName().endsWith("_NS")) {
				term = (String) field.get(null);
			} else {
				continue;
			}
			if (!term.startsWith("tag:nuke24.net,2026-11:")) {
				continue;
			}
			check(
					vocabulary.isDefined(term),
					field.getName() + " (" + term + ") is defined in vocab/*.tef");
		}
	}
	
	private static void testVocabCommand() throws Exception {
		Path dir = Files.createTempDirectory("togetl-vocab-test");
		Path report = dir.resolve("vocab-report.tsv");
		dir.toFile().deleteOnExit();
		report.toFile().deleteOnExit();
		
		assertEquals(0, VocabCommand.run(new String[] {
				"--report", report.toString()
		}), "vocab command exit code");
		
		List<String> lines = Files.readAllLines(report, StandardCharsets.UTF_8);
		assertEquals("term\tstatus\tusedBy\tdefinedBy\tnote", lines.get(0), "vocab report header");
		check(lines.size() > 1, "vocab report has rows");
	}
	
	private static void testOrgParser() throws Exception {
		String org = ""
				+ "* TODO [#A] Root heading :root:test:\n"
				+ ":PROPERTIES:\n"
				+ ":CUSTOM_ID: root-id\n"
				+ ":slicer_xy_compensation: -0.15\n"
				+ ":END:\n"
				+ "SCHEDULED: <2026-11-12 Thu>\n"
				+ "[2026-11-13 Fri] body note\n"
				+ "- [X] done item\n"
				+ "See [[https://example.com/][Example]]\n"
				+ "#+begin_src org\n"
				+ "* Not a heading\n"
				+ "[[https://example.com/fake][Fake]]\n"
				+ "- [ ] not a checkbox\n"
				+ "#+end_src\n"
				+ "** Child heading\n"
				+ "- [ ] open item\n";
		OrgDocument document = orgRead(org.getBytes(StandardCharsets.UTF_8));
		assertEquals(2, document.getHeadings().size(), "heading count");
		
		OrgHeading root = document.getHeadings().get(0);
		assertEquals(1, root.getLevel(), "root level");
		assertEquals("Root heading", root.getTitle(), "root title");
		assertEquals("TODO", root.getTodoKeyword(), "root TODO keyword");
		assertEquals("A", root.getPriority(), "root priority");
		assertEquals(2, root.getTags().size(), "root tag count");
		assertEquals("root", root.getTags().get(0), "first root tag");
		assertEquals("test", root.getTags().get(1), "second root tag");
		assertEquals("root-id", root.getCustomId(), "CUSTOM_ID parsed");
		assertEquals(2, root.getProperties().size(), "property count");
		assertEquals("-0.15", root.getProperty("slicer_xy_compensation"), "custom property");
		assertEquals(1, root.getPlanning().size(), "planning count");
		assertEquals("SCHEDULED", root.getPlanning().get(0).getKeyword(), "planning keyword");
		assertEquals("2026-11-12 Thu", root.getPlanning().get(0).getTimestamp().getText(),
				"planning timestamp (wrapper stripped by the model)");
		check(root.getPlanning().get(0).getTimestamp().isActive(),
				"angle wrapper records active-ness");
		assertEquals(1, root.getTimestamps().size(), "body timestamp count");
		assertEquals("2026-11-13 Fri", root.getTimestamps().get(0).getText(), "body timestamp text");
		check(!root.getTimestamps().get(0).isActive(), "square wrapper is inactive");
		assertEquals(1, root.getCheckboxes().size(), "root checkbox count");
		assertEquals("checked", root.getCheckboxes().get(0).getState(), "root checkbox state");
		assertEquals(1, root.getLinks().size(), "root link count");
		assertEquals("https://example.com/", root.getLinks().get(0).getTarget(), "link target");
		
		OrgHeading child = document.getHeadings().get(1);
		assertEquals(2, child.getLevel(), "child level");
		assertEquals(1, child.getCheckboxes().size(), "child checkbox count");
		assertEquals("unchecked", child.getCheckboxes().get(0).getState(), "child checkbox state");
	}
	
	private static void testOrgHeadingMetadata() {
		String org = ""
				+ "#+TODO: TODO STARTED | DONE CANCELLED\n"
				+ "* STARTED [#B] Configured keyword :project:\n"
				+ "DEADLINE: <2026-12-01 Tue> CLOSED: [2026-11-30 Mon]\n"
				+ "* LEGO-compatible bricks\n"
				+ "* [2026-11-14 Sat] Date heading\n";
		OrgDocument document = orgRead(org.getBytes(StandardCharsets.UTF_8));
		assertEquals(3, document.getHeadings().size(), "heading count");
		
		OrgHeading configured = document.getHeadings().get(0);
		assertEquals("STARTED", configured.getTodoKeyword(), "configured TODO keyword");
		assertEquals("B", configured.getPriority(), "configured priority");
		assertEquals("Configured keyword", configured.getTitle(), "configured title");
		assertEquals(1, configured.getTags().size(), "configured tag count");
		assertEquals("project", configured.getTags().get(0), "configured tag");
		assertEquals(2, configured.getPlanning().size(), "planning entry count");
		assertEquals("DEADLINE", configured.getPlanning().get(0).getKeyword(), "deadline keyword");
		assertEquals("CLOSED", configured.getPlanning().get(1).getKeyword(), "closed keyword");
		
		OrgHeading plain = document.getHeadings().get(1);
		assertEquals("LEGO-compatible bricks", plain.getTitle(), "uppercase title is not a TODO keyword");
		assertEquals(null, plain.getTodoKeyword(), "plain heading has no TODO keyword");
		
		OrgHeading dated = document.getHeadings().get(2);
		assertEquals("[2026-11-14 Sat] Date heading", dated.getTitle(), "date remains in heading title");
		assertEquals(1, dated.getTimestamps().size(), "heading-line timestamp parsed");
	}
	
	private static void testOrgDirectivesAndTables() {
		String org = ""
				+ "#+TITLE: Example\n"
				+ "#+NAME: item_0\n"
				+ "#+CAPTION: Items\n"
				+ "| Desc          | STL |\n"
				+ "|---------------+-----|\n"
				+ "| cup           | p1  |\n"
				+ "| [[#custom-id]] |     |\n"
				+ "\n"
				+ "* Heading\n"
				+ "#+NAME: printer_1\n"
				+ "| Printer | Item       |\n"
				+ "|---------+------------|\n"
				+ "| KM      | WSITEM-6013 |\n"
				+ "#+TBLFM: $2=upper($1)\n";
		OrgDocument document = orgRead(org.getBytes(StandardCharsets.UTF_8));
		assertEquals(1, document.getHeadings().size(), "heading count");
		assertEquals(5, document.getDirectives().size(), "directive count");
		assertEquals(2, document.getTables().size(), "table count");
		
		OrgTable first = document.getTables().get(0);
		assertEquals("item_0", first.getName(), "first table name");
		assertEquals("Items", first.getCaption(), "first table caption");
		assertEquals(-1, first.getHeadingIndex(), "document-level table");
		assertEquals(4, first.getRows().size(), "first table row count");
		assertEquals(2, first.getWidth(), "first table width");
		OrgTableRow header = first.getRows().get(0);
		assertEquals(false, header.isSeparator(), "header is not a separator");
		assertEquals("Desc", header.getCell(0), "first header cell");
		assertEquals("STL", header.getCell(1), "second header cell");
		check(first.getRows().get(1).isSeparator(), "separator row detected");
		assertEquals("cup", first.getRows().get(2).getCell(0), "data cell");
		assertEquals("[[#custom-id]]", first.getRows().get(3).getCell(0), "link cell preserved");
		assertEquals("", first.getRows().get(3).getCell(1), "empty cell preserved");
		
		OrgTable second = document.getTables().get(1);
		assertEquals("printer_1", second.getName(), "second table name");
		assertEquals(0, second.getHeadingIndex(), "heading-level table");
		assertEquals("WSITEM-6013", second.getRows().get(2).getCell(1), "second table data cell");
		
		assertEquals("Example", document.getDirectives().get(0).getValue(), "first directive value");
		assertEquals("TBLFM", document.getDirectives().get(4).getName(), "last directive name");
		assertEquals(0, document.getDirectives().get(4).getHeadingIndex(), "directive heading index");
	}
	
	private static void checkOrgError(OrgDocument document, int lineIndex, String fragment) {
		boolean found = false;
		for (OrgDiagnostic diagnostic : document.getDiagnostics()) {
			if (diagnostic.getLineIndex() == lineIndex
					&& diagnostic.getSeverity() == OrgDiagnostic.Severity.ERROR
					&& diagnostic.getMessage().contains(fragment)) {
				found = true;
			}
		}
		check(found, "org error diagnostic expected: " + fragment);
	}
	
	private static void testOrgRecovery() {
		OrgDocument bom = orgRead("\uFEFF* A\n".getBytes(StandardCharsets.UTF_8));
		check(bom.hasBom(), "byte order mark detected");
		
		// Unclosed constructs are recorded as ERROR diagnostics; parsing does
		// not give up on the document (error and give-up are
		// orthogonal, and one run should list every problem).
		OrgDocument unclosedBlock = orgRead(
				"* A\n#+begin_src\n* B\n* C\n".getBytes(StandardCharsets.UTF_8));
		checkOrgError(unclosedBlock, 1, "unclosed block");
		assertEquals(1, unclosedBlock.getHeadings().size(), "block swallows heading-looking lines");
		
		OrgDocument drawerAtHeading = orgRead(
				"* A\n:PROPERTIES:\n:CUSTOM_ID: a\n* B\n".getBytes(StandardCharsets.UTF_8));
		checkOrgError(drawerAtHeading, 1, "unclosed drawer");
		assertEquals(2, drawerAtHeading.getHeadings().size(), "a heading still opens its section");
		assertEquals("a", drawerAtHeading.getHeadings().get(0).getCustomId(),
				"properties parsed before the abort survive");
		
		OrgDocument drawerAtEof = orgRead(
				"* A\n:notes:\nno end here\n".getBytes(StandardCharsets.UTF_8));
		checkOrgError(drawerAtEof, 1, "unclosed drawer");
		
		OrgDocument tables = orgRead(
				"* T\n|-|-|\n| a | b |\n|---+---|\n".getBytes(StandardCharsets.UTF_8));
		OrgTable table = tables.getTables().get(0);
		assertEquals(3, table.getRows().size(), "table row count");
		check(table.getRows().get(0).isSeparator(), "|-|-| is a separator");
		check(!table.getRows().get(1).isSeparator(), "data row is not a separator");
		check(table.getRows().get(2).isSeparator(), "|---+---| is a separator");
		assertEquals(0, tables.getDiagnostics().size(), "well-formed document has no diagnostics");
	}
	
	private static void testOrgAffiliatedKeywords() {
		// Adjacency rules proven in Scratchier46-C15005.
		OrgDocument blankBreaks = orgRead((
				"* H\n"
				+ "#+NAME: t\n"
				+ "\n"
				+ "| a |\n").getBytes(StandardCharsets.UTF_8));
		assertEquals(null, blankBreaks.getTables().get(0).getName(),
				"a blank line breaks affiliation");
		
		OrgDocument run = orgRead((
				"#+TBLNAME: legacy\n"
				+ "#+CAPTION: Items\n"
				+ "#+LABEL: lbl\n"
				+ "#+ATTR_HTML: :width 100\n"
				+ "| a |\n"
				+ "#+TBLFM: $1=1\n"
				+ "#+TBLFM: $2=2\n"
				+ "| b |\n").getBytes(StandardCharsets.UTF_8));
		assertEquals(2, run.getTables().size(), "a row after TBLFM starts a new table");
		OrgTable affiliated = run.getTables().get(0);
		assertEquals("legacy", affiliated.getName(), "TBLNAME is a synonym of NAME");
		assertEquals("Items", affiliated.getCaption(), "caption attached");
		assertEquals("lbl", affiliated.getLabel(), "label attached");
		assertEquals(1, affiliated.getAttributes().size(), "attribute count");
		check(affiliated.getAttributes().get(0).startsWith("ATTR_HTML"),
				"attribute keeps its keyword");
		assertEquals(2, affiliated.getFormulas().size(), "consecutive TBLFM lines chain");
		assertEquals("$1=1", affiliated.getFormulas().get(0), "first formula value");
		assertEquals("$2=2", affiliated.getFormulas().get(1), "second formula value");
		assertEquals(null, run.getTables().get(1).getName(), "second table has no affiliation");
		assertEquals(6, run.getDirectives().size(), "every #+ line stays in the directive list");
		assertEquals(0, run.getDiagnostics().size(), "no diagnostics for affiliated runs");
		
		OrgDocument detachedFormula = orgRead((
				"| a |\n"
				+ "\n"
				+ "#+TBLFM: $1=1\n").getBytes(StandardCharsets.UTF_8));
		assertEquals(0, detachedFormula.getTables().get(0).getFormulas().size(),
				"a blank line also breaks TBLFM back-attachment");
		assertEquals(1, detachedFormula.getDirectives().size(), "dangling TBLFM is still a directive");
	}
	
	private static void testOrgPropertyDrawers() {
		OrgDocument mixedCase = orgRead((
				"* A\n"
				+ ":PROPERTIES:\n"
				+ ":ID: x\n"
				+ ":eND:\n"
				+ "* B\n").getBytes(StandardCharsets.UTF_8));
		assertEquals(0, mixedCase.getDiagnostics().size(), ":eND: closes the drawer");
		assertEquals(1, mixedCase.getHeadings().get(0).getProperties().size(), "property parsed");
		
		OrgDocument bogus = orgRead((
				"* A\n"
				+ ":PROPERTIES:\n"
				+ ":ID: x\n"
				+ "Z_OFFSET 5\n"
				+ ":END:\n"
				+ "* B\n").getBytes(StandardCharsets.UTF_8));
		assertEquals(1, bogus.getDiagnostics().size(), "one bogus-line diagnostic");
		OrgDiagnostic diagnostic = bogus.getDiagnostics().get(0);
		assertEquals(3, diagnostic.getLineIndex(), "diagnostic line index is the bogus line");
		assertEquals(OrgDiagnostic.Severity.ERROR, diagnostic.getSeverity(),
				"a line in :PROPERTIES: that is not ':key: value' is an error");
		check(diagnostic.getMessage().contains("Z_OFFSET 5"), "diagnostic quotes the line");
		assertEquals(2, bogus.getHeadings().size(), "structure resumes; * B still opens");
		check(bogus.getHeadings().get(0).getProperties().size() >= 1,
				"properties before the bogus line survive");
	}
	
	private static void testOrgLineEndingsAndCells() {
		OrgDocument crlf = orgRead(
				"* A\r\n:PROPERTIES:\r\n:CUSTOM_ID: a\r\n:END:\r\n* B\r\n".getBytes(StandardCharsets.UTF_8));
		assertEquals(2, crlf.getHeadings().size(), "CRLF heading count");
		assertEquals("a", crlf.getHeadings().get(0).getProperty("CUSTOM_ID"), "CRLF property value");
		assertEquals(4, crlf.getHeadings().get(1).getLineIndex(), "CRLF heading line index");
		assertEquals("B", crlf.getHeadings().get(1).getTitle(), "CRLF heading title has no CR");
		
		OrgDocument loneCr = orgRead("* A\rstill A\n* B\n".getBytes(StandardCharsets.UTF_8));
		assertEquals(2, loneCr.getHeadings().size(), "lone CR does not end a line");
		assertEquals(1, loneCr.getHeadings().get(1).getLineIndex(), "lone CR does not add a line");
		
		OrgDocument cells = orgRead(
				"* T\n| a \\| b | c |\n|-foo|\n".getBytes(StandardCharsets.UTF_8));
		OrgTable table = cells.getTables().get(0);
		assertEquals(2, table.getRows().size(), "table row count");
		OrgTableRow row = table.getRows().get(0);
		assertEquals(3, row.getCellCount(), "a bare pipe always separates cells, as in Org");
		assertEquals("a \\", row.getCell(0), "cell before the pipe keeps its backslash");
		assertEquals("b", row.getCell(1), "cell after the pipe");
		check(table.getRows().get(1).isSeparator(), "line starting with |- is a horizontal rule");
		
		OrgDocument notes = orgRead(
				"* T\n| a | b | free note\n| c | d | e |\n".getBytes(StandardCharsets.UTF_8));
		OrgTable noteTable = notes.getTables().get(0);
		assertEquals(2, noteTable.getRows().size(), "row without trailing pipe is still a row");
		OrgTableRow noteRow = noteTable.getRows().get(0);
		assertEquals(3, noteRow.getCellCount(), "unterminated last cell is a cell");
		assertEquals("free note", noteRow.getCell(2), "free-form last cell text");
		assertEquals(3, noteTable.getRows().get(1).getCellCount(), "terminated row unchanged");
		
		OrgDocument unterminated = orgRead("* A\n* B".getBytes(StandardCharsets.UTF_8));
		assertEquals(2, unterminated.getHeadings().size(), "unterminated last line is parsed");
		
		try {
			new OrgParser().document();
			check(false, "document() before end of input must fail");
		} catch (IllegalStateException expected) {
			check(true, "document() before end of input fails");
		}
	}
	
	private static void testOrgChunkedInput() throws Exception {
		byte[] raw = "\uFEFF* A\r\n:PROPERTIES:\r\n:CUSTOM_ID: a\r\n:END:\r\n* B\r\n"
				.getBytes(StandardCharsets.UTF_8);
		OrgParser parser = new OrgParser();
		LineChunker chunker = new LineChunker("chunked.org", parser);
		for (int i = 0; i < raw.length; i++) {
			// One byte per block: every boundary lands inside a CRLF,
			// the BOM, or a multi-byte character.
			chunker.accept(Optional.of(new byte[] { raw[i] }));
		}
		chunker.accept(Optional.<byte[]>empty());
		OrgDocument document = parser.document();
		check(document.hasBom(), "chunked input detects byte order mark");
		assertEquals(2, document.getHeadings().size(), "chunked heading count");
		assertEquals("a", document.getHeadings().get(0).getProperty("CUSTOM_ID"),
				"chunked property value");
		assertEquals(4, document.getHeadings().get(1).getLineIndex(), "chunked line index");
	}
	
	private static void testOrgKeywordsAndDuplicates() throws Exception {
		OrgDocument bare = orgRead("* TODO\n* WAIT thing\n".getBytes(StandardCharsets.UTF_8));
		OrgHeading bareTodo = bare.getHeadings().get(0);
		assertEquals("TODO", bareTodo.getTodoKeyword(), "bare keyword is a keyword");
		assertEquals("", bareTodo.getTitle(), "bare keyword has an empty title");
		assertEquals("WAIT", bare.getHeadings().get(1).getTodoKeyword(),
				"default keywords apply when no directive is present");
				
		OrgDocument custom = orgRead((
				"* SHIP it\n"
				+ "* WAIT thing\n"
				+ "#+TODO: SHIP | DONE\n"
				+ "* SHIP [#A] task\n"
				+ "* TODO task\n").getBytes(StandardCharsets.UTF_8));
		assertEquals("SHIP", custom.getHeadings().get(0).getTodoKeyword(),
				"directive keywords apply to headings before it");
		assertEquals(null, custom.getHeadings().get(1).getTodoKeyword(),
				"defaults are replaced when a directive is present");
		assertEquals("WAIT thing", custom.getHeadings().get(1).getTitle(),
				"non-keyword word stays in the title");
		assertEquals("SHIP", custom.getHeadings().get(2).getTodoKeyword(), "keyword before priority");
		assertEquals("A", custom.getHeadings().get(2).getPriority(), "priority after keyword");
		assertEquals("task", custom.getHeadings().get(2).getTitle(), "title after priority");
		assertEquals(null, custom.getHeadings().get(3).getTodoKeyword(),
				"TODO is not a keyword once a directive replaces the defaults");
		assertEquals("TODO task", custom.getHeadings().get(3).getTitle(),
				"TODO stays in the title");
				
		OrgDocument duplicates = orgRead((
				"* A\n:PROPERTIES:\n:CUSTOM_ID: x\n:END:\n"
				+ "* B\n:PROPERTIES:\n:CUSTOM_ID: x\n:END:\n").getBytes(StandardCharsets.UTF_8));
		assertEquals(1, duplicates.getDiagnostics().size(), "duplicate CUSTOM_ID diagnostic count");
		assertEquals(6, duplicates.getDiagnostics().get(0).getLineIndex(), "duplicate CUSTOM_ID line index");
	}
	
	private static void testOrgTableSeparatorAndInputRules() throws Exception {
		OrgDocument degrees = orgRead("* T\n|-5 degrees|\n".getBytes(StandardCharsets.UTF_8));
		OrgTable table = degrees.getTables().get(0);
		assertEquals(1, table.getRows().size(), "|-5 degrees| is one row");
		check(table.getRows().get(0).isSeparator(),
				"any line starting with |- is a horizontal rule, even with text in it");
				
		try {
			new OrgParser().accept(
					Optional.of(net.nuke24.togetl.ValueWithLocation.of(
							"embedded\nnewline")));
			check(false, "a line containing LF must be rejected");
		} catch (IllegalArgumentException expected) {
			check(true, "a line containing LF is rejected");
		}
	}
	
	private static void testImportCommand() throws Exception {
		Path dir = Files.createTempDirectory("togetl-test");
		Path input = dir.resolve("data.tef");
		Path first = dir.resolve("first.togetltsv");
		Path second = dir.resolve("second.togetltsv");
		Path report = dir.resolve("report.tsv");
		dir.toFile().deleteOnExit();
		input.toFile().deleteOnExit();
		first.toFile().deleteOnExit();
		second.toFile().deleteOnExit();
		report.toFile().deleteOnExit();
		
		String text = "=part p1\nname: Widget\nmystery: x\n\ncontent\n";
		Files.write(input, text.getBytes(StandardCharsets.UTF_8));
		
		assertEquals(0, ImportCommand.run(new String[] {
				"--input", input.toString(),
				"--output", first.toString(),
				"--dialect", "Parts",
				"--report", report.toString(),
				"--source-uri", "file:///data.tef"
		}), "first import exit code");
		
		assertEquals(0, ImportCommand.run(new String[] {
				"--input", input.toString(),
				"--output", second.toString(),
				"--dialect", "Parts",
				"--source-uri", "file:///data.tef"
		}), "second import exit code");
		
		byte[] firstBytes = Files.readAllBytes(first);
		byte[] secondBytes = Files.readAllBytes(second);
		check(java.util.Arrays.equals(firstBytes, secondBytes), "import output is deterministic");
		
		List<Statement> read = TOGETLTSVReader.readAll(
				new StringReader(new String(firstBytes, StandardCharsets.UTF_8)));
		check(read.size() > 0, "import produced statements");
		
		List<String> reportLines = Files.readAllLines(report, StandardCharsets.UTF_8);
		assertEquals(ImportReport.TSV_HEADER, reportLines.get(0), "report header");
		check(reportLines.size() > 1, "report has rows");
	}
	
	private static void testImportSourceIdentity() throws Exception {
		Path dir = tempDir();
		
		// Declared alias plus header-declared dialect, no --dialect flag.
		Path aliasFile = dir.resolve("anything.tef");
		Path aliasOut = dir.resolve("alias.togetltsv");
		Files.write(aliasFile, ("togetl:file-id: tag:nuke24.net,2026-11:togetl:sources:3DPrintingData.tef\n"
				+ "togetl:source-dialect: tag:nuke24.net,2026-11:togetl:dialects:Parts\n"
				+ "\n"
				+ "=part p1\n"
				+ "name: Alias\n").getBytes(StandardCharsets.UTF_8));
		assertEquals(0, ImportCommand.run(new String[] {
				"--derive-source-uri=bitprint", "--output", aliasOut.toString(), aliasFile.toString()
		}), "file-header dialect selection needs no flag");
		String aliasText = new String(Files.readAllBytes(aliasOut), StandardCharsets.UTF_8);
		check(aliasText.contains("togetl:sourceFile togetl:sources:3DPrintingData\n"),
				"alias canonicalized in the sourceFile edge");
		check(aliasText.contains("togetl:sourceFilename data:,anything.tef"),
				"source filename recorded as identity evidence");
		check(aliasText.contains("general:name"), "header-selected dialect mapped the entry");
		check(!aliasText.contains("tef:entryType"), "the mapped, not generic, dialect ran");
		
		// Unknown declared identity: warning, and the declaration still used.
		Path unknown = dir.resolve("unknown.tef");
		Path unknownOut = dir.resolve("unknown.togetltsv");
		Path unknownReport = dir.resolve("unknown.report.tsv");
		Files.write(unknown, ("togetl:file-id: tag:nuke24.net,2026-11:togetl:sources:NoSuchThing\n"
				+ "weird-file-header: x\n"
				+ "\n"
				+ "=part p1\n"
				+ "name: U\n").getBytes(StandardCharsets.UTF_8));
		assertEquals(0, ImportCommand.run(new String[] {
				"--dialect", "Parts", "--derive-source-uri=bitprint",
				"--output", unknownOut.toString(), "--report", unknownReport.toString(),
				unknown.toString()
		}), "unknown identity is a warning, not a failure");
		String unknownText = new String(Files.readAllBytes(unknownOut), StandardCharsets.UTF_8);
		check(unknownText.contains("togetl:sourceFile togetl:sources:NoSuchThing\n"),
				"unregistered URI used as declared");
		String unknownReportText = new String(Files.readAllBytes(unknownReport), StandardCharsets.UTF_8);
		check(unknownReportText.contains("unknown-source-file")
						&& unknownReportText.contains("NoSuchThing"),
				"unknown source identity reported");
		check(unknownReportText.contains("unmapped-field")
						&& unknownReportText.contains("weird-file-header"),
				"non-togetl file-level header reported unmapped by mapped dialects");
		
		// No declaration: identity derived from the extension-stripped filename.
		Path plain = dir.resolve("xyzzy7.tef");
		Path plainOut = dir.resolve("plain.togetltsv");
		Files.write(plain, "=part p1\nname: P\n".getBytes(StandardCharsets.UTF_8));
		assertEquals(0, ImportCommand.run(new String[] {
				"--dialect", "Parts", "--derive-source-uri=bitprint",
				"--output", plainOut.toString(), plain.toString()
		}), "plain import exit code");
		check(new String(Files.readAllBytes(plainOut), StandardCharsets.UTF_8)
						.contains("togetl:sourceFile togetl:sources:xyzzy7\n"),
				"identity derived from filename with extension stripped");
		
		// The --source-file-id flag outranks the file's own declaration...
		Path flagFile = dir.resolve("flagged.tef");
		Path flagOut = dir.resolve("flagged.togetltsv");
		Files.write(flagFile, ("togetl:file-id: tag:nuke24.net,2026-11:togetl:sources:3DPrintingData\n"
				+ "\n"
				+ "=part p1\n"
				+ "name: F\n").getBytes(StandardCharsets.UTF_8));
		assertEquals(0, ImportCommand.run(new String[] {
				"--dialect", "Parts", "--derive-source-uri=bitprint",
				"--source-file-id", "tag:nuke24.net,2026-11:togetl:sources:Namespaces",
				"--output", flagOut.toString(), flagFile.toString()
		}), "flag override import exit code");
		check(new String(Files.readAllBytes(flagOut), StandardCharsets.UTF_8)
						.contains("togetl:sourceFile togetl:sources:Namespaces\n"),
				"--source-file-id outranks the header declaration");
		// ...and names one document, so multiple inputs are refused.
		assertEquals(1, ImportCommand.run(new String[] {
				"--derive-source-uri=bitprint",
				"--source-file-id", "tag:nuke24.net,2026-11:togetl:sources:Anything",
				"--output", dir.resolve("never.togetltsv").toString(),
				flagFile.toString(), aliasFile.toString()
		}), "--source-file-id with multiple inputs is a usage error");
		check(!Files.exists(dir.resolve("never.togetltsv")), "refused run writes nothing");
		
		// Registered file-host overrides the suffix heuristics outright.
		Path music = dir.resolve("musicy.tef");
		Path musicOut = dir.resolve("music.togetltsv");
		Files.write(music, ("togetl:file-id: tag:nuke24.net,2026-11:togetl:sources:TOGoSMusicMetadata\n"
				+ "\n"
				+ "=part p1\n"
				+ "stl-file: cover.stl\turn:bitprint:ABC\n"
				+ "csg-file: cover.csg\turn:bitprint:DEF\n").getBytes(StandardCharsets.UTF_8));
		assertEquals(0, ImportCommand.run(new String[] {
				"--dialect", "Parts", "--derive-source-uri=bitprint",
				"--output", musicOut.toString(), music.toString()
		}), "music-context import exit code");
		String musicText = new String(Files.readAllBytes(musicOut), StandardCharsets.UTF_8);
		check(musicText.contains("http://music-files.nuke24.net/uri-res/raw/urn:bitprint:ABC/cover.stl"),
				"registry file-host overrides the .stl suffix rule");
		check(musicText.contains("http://music-files.nuke24.net/uri-res/raw/urn:bitprint:DEF/cover.csg"),
				"registry file-host covers non-image suffixes too");
		check(!musicText.contains("wherever-files") && !musicText.contains("3dp-files"),
				"no fallback hosts when file-host is registered");
	}
	
	/** Drops the identity-evidence line, which differs between file and stdin imports by design. */
	private static byte[] withoutSourceFilename(byte[] stream) {
		StringBuilder out = new StringBuilder();
		for (String line : new String(stream, StandardCharsets.UTF_8).split("\n", -1)) {
			if (line.contains("togetl:sourceFilename")) {
				continue;
			}
			out.append(line).append('\n');
		}
		return out.toString().getBytes(StandardCharsets.UTF_8);
	}
	
	private static void testImportDerivesSha1() throws Exception {
		Path dir = tempDir();
		Path input = dir.resolve("s1.tef");
		Path out = dir.resolve("s1.togetltsv");
		byte[] bytes = "=part p1\nname: One\n".getBytes(StandardCharsets.UTF_8);
		Files.write(input, bytes);
		String expected = SHA1Scheme.instance.hashToUri(
				digest(SHA1Scheme.instance.newDigest(), bytes));
		
		assertEquals(0, ImportCommand.run(new String[] {
					"--dialect", "Parts", "--derive-source-uri=sha1",
					"--output", out.toString(), input.toString()
		}), "sha1 derivation exit code");
		String text = new String(Files.readAllBytes(out), StandardCharsets.UTF_8);
		check(text.contains("togetl:sourceUri data:," + expected),
				"derived document URI is the urn:sha1 form");
		check(text.contains("general:sha256"), "remaining provenance unaffected");
		
		// An explicit, correct urn:sha1 --source-uri passes validation...
		Path out2 = dir.resolve("s2.togetltsv");
		assertEquals(0, ImportCommand.run(new String[] {
					"--dialect", "Parts", "--source-uri", expected,
					"--output", out2.toString(), input.toString()
		}), "matching explicit sha1 URI accepted");
		// ...and a wrong one is refused like a wrong bitprint.
		Path out3 = dir.resolve("s3.togetltsv");
		assertEquals(1, ImportCommand.run(new String[] {
					"--dialect", "Parts", "--source-uri", "urn:sha1:AAAACAAAAAAA",
					"--output", out3.toString(), input.toString()
		}), "mismatched explicit sha1 URI refused");
		check(!Files.exists(out3), "refused run leaves no output");
	}
	
	private static Path tempDir() throws IOException {
		Path dir = Files.createTempDirectory("togetl-test");
		dir.toFile().deleteOnExit();
		return dir;
	}
	
	private static void testImportNoOutputOnError() throws Exception {
		Path dir = tempDir();
		Path input = dir.resolve("broken.tef");
		Path output = dir.resolve("broken.togetltsv");
		Files.write(input, "=part p1\nname: Bob\nno colon here\n".getBytes(StandardCharsets.UTF_8));
		
		assertEquals(1, ImportCommand.run(new String[] {
				"--input", input.toString(), "--output", output.toString()
		}), "syntax error exit code");
		check(!Files.exists(output), "partial output should be removed after a syntax error");
	}
	
	private static void testImportSyntaxErrorExitCode2() throws Exception {
		// The TEF parses fine, so output is written, but a field value is
		// syntactically bad (INVALID_IRI). Give-up and error are orthogonal:
		// here we complete the parse yet still signal a nonzero code.
		Path dir = tempDir();
		Path input = dir.resolve("bad-value.tef");
		Path output = dir.resolve("bad-value.togetltsv");
		Path report = dir.resolve("bad-value.report.tsv");
		Files.write(input, ("=part p1\n"
				+ "short-description: Widget\n"
				+ "project-homepage-url: not a uri\n").getBytes(StandardCharsets.UTF_8));
		
		assertEquals(2, ImportCommand.run(new String[] {
				"--dialect", "Parts",
				"--input", input.toString(),
				"--output", output.toString(),
				"--report", report.toString(),
				"--source-uri", "file:///bad-value.tef"
		}), "field-level syntax error exit code");
		check(Files.exists(output), "output is written despite the field error");
		List<Statement> read = TOGETLTSVReader.readAll(
				new StringReader(new String(Files.readAllBytes(output), StandardCharsets.UTF_8)));
		check(has(read, Namespaces.PARTS3D_PARTS_NS + "1", Namespaces.GENERAL_PROJECT_HOMEPAGE,
				"data:,not%20a%20uri"), "bad value emitted as a literal and reported");
	}
	
	private static void testImportWarningDoesNotChangeExitCode() throws Exception {
		// An unmapped field is a soft warning, not a syntax error: exit stays 0.
		Path dir = tempDir();
		Path input = dir.resolve("unmapped.tef");
		Path output = dir.resolve("unmapped.togetltsv");
		Files.write(input, ("=part p1\n"
				+ "short-description: Widget\n"
				+ "totally-unknown-field: value\n").getBytes(StandardCharsets.UTF_8));
		assertEquals(0, ImportCommand.run(new String[] {
				"--dialect", "Parts",
				"--input", input.toString(),
				"--output", output.toString(),
				"--source-uri", "file:///unmapped.tef"
		}), "unmapped-field warning must not change the exit code");
	}
	
	private static void testImportPositionalInputs() throws Exception {
		Path dir = tempDir();
		Path first = dir.resolve("first.tef");
		Path second = dir.resolve("second.tef");
		Path out = dir.resolve("two.togetltsv");
		Path report = dir.resolve("two.report.tsv");
		Files.write(first, "=part p1\nname: First\nmystery: a\n".getBytes(StandardCharsets.UTF_8));
		Files.write(second, "=part p2\nname: Second\nmystery: b\n".getBytes(StandardCharsets.UTF_8));
		
		assertEquals(0, ImportCommand.run(new String[] {
				"--dialect", "Parts",
				"--derive-source-uri=bitprint",
				"--output", out.toString(),
				"--report", report.toString(),
				first.toString(),
				second.toString()
		}), "bare positional inputs accepted");
		
		List<Statement> read = TOGETLTSVReader.readAll(new StringReader(
				new String(Files.readAllBytes(out), StandardCharsets.UTF_8)));
		check(has(read, Namespaces.PARTS3D_PARTS_NS + "1", Namespaces.GENERAL_NAME, "data:,First"),
				"first document imported");
		check(has(read, Namespaces.PARTS3D_PARTS_NS + "2", Namespaces.GENERAL_NAME, "data:,Second"),
				"second document imported");
		
		String reportText = new String(Files.readAllBytes(report), StandardCharsets.UTF_8);
		List<ImportReport.Row> rows = ImportReport.readTsv(new StringReader(reportText), "two.report.tsv");
		int mysteryRows = 0;
		for (ImportReport.Row row : rows) {
			if ("mystery".equals(row.getField())) {
				mysteryRows++;
			}
			check(!row.getSource().isEmpty(), "sourced row carries its document-import IRI");
		}
		assertEquals(2, mysteryRows, "the same unmapped field stays one row per source");
		check(reportText.contains(ImportReport.SECTION_PREFIX), "multi-source reports carry #source section markers");
	}
	
	private static void testImportSourceUriSingleInputOnly() throws Exception {
		Path dir = tempDir();
		Path a = dir.resolve("a.tef");
		Path b = dir.resolve("b.tef");
		Path out = dir.resolve("pair.togetltsv");
		Files.write(a, "=part p1\nname: A\n".getBytes(StandardCharsets.UTF_8));
		Files.write(b, "=part p2\nname: B\n".getBytes(StandardCharsets.UTF_8));
		assertEquals(1, ImportCommand.run(new String[] {
				"--source-uri", "https://example.com/x.tef",
				"--output", out.toString(),
				a.toString(), b.toString()
		}), "--source-uri with multiple inputs is a usage error");
		check(!Files.exists(out), "usage error writes no output");
	}
	
	private static void testImportContinuesPastFatalFile() throws Exception {
		Path dir = tempDir();
		Path broken = dir.resolve("broken.tef");
		Path good = dir.resolve("good.tef");
		Path out = dir.resolve("mix.togetltsv");
		Files.write(broken, "=part p1\nname: Bob\nno colon here\n".getBytes(StandardCharsets.UTF_8));
		Files.write(good, "=part p2\nname: Fine\n".getBytes(StandardCharsets.UTF_8));
		assertEquals(1, ImportCommand.run(new String[] {
				"--dialect", "Parts",
				"--derive-source-uri=bitprint",
				"--output", out.toString(),
				broken.toString(), good.toString()
		}), "run exits 1 when one input is given up on");
		check(!Files.exists(out), "output is all-or-nothing across inputs");
	}
	
	private static void testImportRejectsTolerance() throws Exception {
		Path dir = tempDir();
		Path input = dir.resolve("data.tef");
		Path output = dir.resolve("data.togetltsv");
		Files.write(input, "=part p1\nname: Bob\n".getBytes(StandardCharsets.UTF_8));
		
		assertEquals(1, ImportCommand.run(new String[] {
				"--input", input.toString(), "--output", output.toString(), "--tolerance", "warn"
		}), "--tolerance exit code");
		check(!Files.exists(output), "no output should be written for a rejected option");
	}
	
	private static void testImportWritesProvenance() throws Exception {
		Path dir = tempDir();
		Path input = dir.resolve("data.tef");
		Path output = dir.resolve("data.togetltsv");
		byte[] bytes = "=part p1\nname: Widget\n".getBytes(StandardCharsets.UTF_8);
		Files.write(input, bytes);
		
		assertEquals(0, ImportCommand.run(new String[] {
				"--input", input.toString(), "--output", output.toString(),
				"--dialect", "Parts",
				"--source-uri", "file:///data.tef",
				"--source-file-id", "tag:nuke24.net,2026-11:togetl:sources:TestData"
		}), "import exit code");
		String written = new String(Files.readAllBytes(output), StandardCharsets.UTF_8);
		check(written.contains(Identifiers.sha256(bytes)), "output should record the input's SHA-256");
		check(written.contains("data:," + bytes.length + "|"), "output should record the input's byte length");
		boolean importToEntity = false;
		for (String line : written.split("\n")) {
			// TOGETLTSV columns are single-space separated (values are
			// space-free tokens by construction); the REPORT files are the
			// tab-delimited ones.
			String[] cols = line.split(" +");
			if (cols.length >= 5 && cols[0].startsWith("togetl:document-imports:")
					&& cols[2].equals(cols[0])
					&& cols[3].equals("togetl:sourceEntity")
					&& cols[4].endsWith("sources:TestData")) {
				importToEntity = true;
			}
		}
		check(importToEntity, "document import links straight to the source-file entity (phase 1)");
	}
	
	private static void testImportFromStdin() throws Exception {
		Path dir = tempDir();
		Path input = dir.resolve("data.tef");
		Path fromFile = dir.resolve("file.togetltsv");
		Path fromStdin = dir.resolve("stdin.togetltsv");
		byte[] bytes = "=part p1\nname: Widget\n".getBytes(StandardCharsets.UTF_8);
		Files.write(input, bytes);
		
		assertEquals(0, ImportCommand.run(new String[] {
				"--input", input.toString(), "--output", fromFile.toString(),
				"--dialect", "Parts",
				"--source-uri", "file:///data.tef"
		}), "file import exit code");
		
		InputStream originalIn = System.in;
		System.setIn(new ByteArrayInputStream(bytes));
		try {
			assertEquals(0, ImportCommand.run(new String[] {
					"--input", "-", "--output", fromStdin.toString(),
					"--dialect", "Parts",
					"--source-uri", "file:///data.tef"
			}), "stdin import exit code");
		} finally {
			System.setIn(originalIn);
		}
		check(Arrays.equals(withoutSourceFilename(Files.readAllBytes(fromFile)),
						withoutSourceFilename(Files.readAllBytes(fromStdin))),
				"stdin import should match the file import (stdin is read once, in full)");
				
		assertEquals(1, ImportCommand.run(new String[] {"--input", "-", "--output", fromStdin.toString()}),
				"stdin without a source option should be refused");
	}
	
	private static void testImportDerivesBitprint() throws Exception {
		Path dir = tempDir();
		Path input = dir.resolve("data.tef");
		Path output = dir.resolve("data.togetltsv");
		byte[] bytes = "=part p1\nname: Widget\n".getBytes(StandardCharsets.UTF_8);
		Files.write(input, bytes);
		String expected = BitprintScheme.instance.hashToUri(digest(new BitprintDigest(), bytes));
		
		assertEquals(0, ImportCommand.run(new String[] {
				"--input", input.toString(), "--output", output.toString(),
				"--dialect", "Parts",
				"--derive-source-uri", "bitprint"
		}), "derived import exit code");
		String written = new String(Files.readAllBytes(output), StandardCharsets.UTF_8);
		check(written.contains(expected), "output should use the derived bitprint as source: " + expected);
	}
	
	private static void testImportRejectsMismatchedBitprint() throws Exception {
		Path dir = tempDir();
		Path input = dir.resolve("data.tef");
		Path output = dir.resolve("data.togetltsv");
		Files.write(input, "=part p1\nname: Widget\n".getBytes(StandardCharsets.UTF_8));
		
		assertEquals(1, ImportCommand.run(new String[] {
				"--input", input.toString(), "--output", output.toString(),
				"--source-uri", "urn:bitprint:AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA.BBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBBB"
		}), "mismatched bitprint exit code");
		check(!Files.exists(output), "no output should be written for a mismatched bitprint");
	}
	
	private static void testImportRejectsBadSourceOptions() throws Exception {
		Path dir = tempDir();
		Path input = dir.resolve("data.tef");
		Path output = dir.resolve("data.togetltsv");
		Files.write(input, "=part p1\nname: Widget\n".getBytes(StandardCharsets.UTF_8));
		
		assertEquals(1, ImportCommand.run(new String[] {
				"--input", input.toString(), "--output", output.toString(),
				"--derive-source-uri", "sha512"
		}), "unknown derive kind exit code");
		// sha1 is supported as of this batch: a valid method must not reject.
		assertEquals(0, ImportCommand.run(new String[] {
				"--input", input.toString(), "--output", dir.resolve("sha1-ok.togetltsv").toString(),
				"--dialect", "Parts",
				"--derive-source-uri", "sha1"
		}), "sha1 derive kind is accepted");
		assertEquals(1, ImportCommand.run(new String[] {
				"--input", input.toString(), "--output", output.toString(),
				"--source-uri", "file:///data.tef", "--derive-source-uri", "bitprint"
		}), "both source options exit code");
		assertEquals(1, ImportCommand.run(new String[] {
				"--input", input.toString(), "--output", output.toString()
		}), "no source option exit code");
		check(!Files.exists(output), "no output should be written for rejected options");
	}
	
	/**
	 * Imports a generated document of about 20 MB in a child JVM with a 48 MB
	 * heap. Holding the whole input or the whole document in memory fails here.
	 */
	private static void testImportStreamsInSmallHeap() throws Exception {
		Path dir = tempDir();
		Path input = dir.resolve("large.tef");
		try (java.io.Writer out = Files.newBufferedWriter(input, StandardCharsets.UTF_8)) {
			out.write("#format http://ns.nuke24.net/TEF/Formats/SyntaxV0.3\n\n");
			for (int i = 0; i < 140000; i++) {
				out.write("=part p" + i + "\nname: Part number " + i + "\ntags: a, b\n\n");
				out.write("Some description of part " + i + ".\nIt has two lines.\n\n");
			}
		}
		
		String java = System.getProperty("java.home") + File.separator + "bin" + File.separator + "java";
		Process process = new ProcessBuilder(
				java, "-Xmx48m",
				"-cp", System.getProperty("java.class.path"),
				"net.nuke24.togetl.cli.Main", "import",
				// Namespaces.tsv has no rule for the =part entries, so the run
				// streams reader -> aggregated report with O(1) statements;
				// a mapped dialect holds a per-document dedup set, which is O
				// (statements) by the set-semantics design, not a streaming bug.
				"--dialect", "Namespaces",
				"--source-uri", "file:///large.tef",
				"--input", input.toString(),
				"--output", "-")
				.redirectError(dir.resolve("stderr.txt").toFile())
				.start();
		long discarded = 0;
		byte[] buffer = new byte[65536];
		try (InputStream stdout = process.getInputStream()) {
			int n;
			while ((n = stdout.read(buffer)) >= 0) {
				discarded += n;
			}
		}
		int exit = process.waitFor();
		String stderr = new String(Files.readAllBytes(dir.resolve("stderr.txt")), StandardCharsets.UTF_8);
		assertEquals(0, exit, "import exit code under -Xmx48m; stderr: " + stderr);
		check(discarded > 0, "import should write statements");
	}
	
	private static List<Statement> collect(
			TEFDialect dialect,
			byte[] bytes,
			DocumentImport source,
			ImportReport report
	) throws Exception {
		final List<Statement> statements = new ArrayList<Statement>();
		StatementConsumer consumer = new StatementConsumer() {
			@Override
			public void accept(Statement statement) {
				statements.add(statement);
			}
		};
		TEFDocumentSink sink = dialect.begin(source, consumer, report);
		TEFReader.read(source.getSourceIri(), new ByteArrayInputStream(bytes), sink);
		sink.finish();
		return statements;
	}
	
	
	/** Maybe canonicalize date/time slug; return null if it's not a valid date/time slug at all */
	private static String mcdtSlug(String raw) {
		Identifiers.DatedSlug parsed = Identifiers.parseDatedSlug(raw);
		return parsed == null ? null : parsed.toCanonicalSlug();
	}
	
	private static boolean has(List<Statement> statements, String subject, IRI predicate, String object) {
		for (Statement statement : statements) {
			if (statement.getSubject().toString().equals(subject)
					&& statement.getPredicate().equals(predicate)
					&& statement.getObject().toString().equals(object)) {
				return true;
			}
		}
		return false;
	}
	
	private static int countObject(List<Statement> statements, IRI predicate, String object) {
		int count = 0;
		for (Statement statement : statements) {
			if (statement.getPredicate().equals(predicate)
					&& statement.getObject().toString().equals(object)) {
				count++;
			}
		}
		return count;
	}
	
	private static int countSource(List<Statement> statements, String source) {
		int count = 0;
		for (Statement statement : statements) {
			if (statement.getSource().equals(source)) {
				count++;
			}
		}
		return count;
	}
	
	private static boolean reportHas(
			ImportReport report,
			String kind,
			String entryType,
			String field
	) {
		for (ImportReport.Row row : report.getRows()) {
			if (row.getKind().equals(kind)
					&& row.getEntryType().equals(entryType)
					&& row.getField().equals(field)) {
				return true;
			}
		}
		return false;
	}
	
	private static TEFDocument readTef(String text) throws Exception {
		return readTef(text.getBytes(StandardCharsets.UTF_8));
	}
	
	private static TEFDocument readTef(byte[] bytes) throws Exception {
		return TEFReader.read(DOC, bytes);
	}
	
	private static void checkTefError(String text, String fragment) throws Exception {
		checkTefError(text.getBytes(StandardCharsets.UTF_8), fragment);
	}
	
	private static void checkTefError(byte[] bytes, String fragment) throws Exception {
		boolean threw = false;
		try {
			readTef(bytes);
		} catch (TEFReadException expected) {
			threw = true;
			check(
					expected.getMessage().contains(fragment),
					"error should mention '" + fragment + "': " + expected.getMessage());
		}
		check(threw, "syntax error should be fatal: " + fragment);
	}
	
	private static String write(Statement... statements) throws Exception {
		StringWriter out = new StringWriter();
		TOGETLTSVWriter writer = new TOGETLTSVWriter(out, Namespaces.newAliasTable());
		try {
			for (Statement statement : statements) {
				writer.write(statement);
			}
		} finally {
			writer.close();
		}
		return out.toString();
	}
	
	private static void check(boolean condition, String message) {
		if (!condition) {
			throw new AssertionError(message);
		}
	}
	
	private static void assertEquals(Object expected, Object actual, String message) {
		if (!Objects.equals(expected, actual)) {
			throw new AssertionError(
					message + ": expected <" + expected + "> but was <" + actual + ">");
		}
	}
}
