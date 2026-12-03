package net.nuke24.togetl.cli;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

import net.nuke24.togetl.Namespaces;
import net.nuke24.togetl.rdf.Statement;
import net.nuke24.togetl.togetltsv.RDFExporter;
import net.nuke24.togetl.togetltsv.TOGETLTSVReader;

/**
 * {@code togetl export}: re-serialize one or more TOGETLTSV streams as
 * standard RDF (N-Triples, N-Quads, or Turtle) for loading into existing
 * tooling (S36CR-36). The source column becomes the named graph.
 */
public final class ExportCommand {
	private final List<String> inputs = new ArrayList<String>();
	private String output = "-";
	private final java.util.List<String[]> iriProxies = new java.util.ArrayList<String[]>();
	private String format = RDFExporter.NQ;
	private boolean flatten;
	
	private ExportCommand() {
	}
	
	public static int run(String[] args) {
		for (String arg : args) {
			if ("--help".equals(arg) || "-h".equals(arg)) {
				usage(System.out);
				return 0;
			}
		}
		ExportCommand command = new ExportCommand();
		try {
			command.parse(args);
			return command.execute();
		} catch (UsageException e) {
			System.err.println("togetl export: " + e.getMessage());
			usage(System.err);
			return 1;
		} catch (IOException e) {
			System.err.println("togetl export: " + e.getMessage());
			return 1;
		} catch (TOGETLTSVParseFailure e) {
			System.err.println("togetl export: " + e.getMessage());
			return 1;
		}
	}
	
	private static final class UsageException extends Exception {
		private static final long serialVersionUID = 1L;
		
		UsageException(String message) {
			super(message);
		}
	}
	
	/** Keeps stream parse errors separate from I/O problems in messages. */
	private static final class TOGETLTSVParseFailure extends Exception {
		private static final long serialVersionUID = 1L;
		
		TOGETLTSVParseFailure(String message) {
			super(message);
		}
	}
	
	private void parse(String[] args) throws UsageException {
		for (int i = 0; i < args.length; i++) {
			String arg = args[i];
			String key = arg;
			String value = null;
			int eq = arg.indexOf('=');
			if (arg.startsWith("--") && eq > 0) {
				key = arg.substring(0, eq);
				value = arg.substring(eq + 1);
			}
			if ("--input".equals(key) || "-i".equals(key)) {
				inputs.add(value != null ? value : next(args, ++i, key));
			} else if ("--output".equals(key) || "-o".equals(key)) {
				output = value != null ? value : next(args, ++i, key);
			} else if ("--flatten".equals(key)) {
				flatten = true;
			} else if ("--proxy-iri".equals(key)) {
				if (value == null) value = next(args, ++i, key);
				int sep = value.indexOf('=');
				if (sep <= 0) {
					throw new UsageException("--proxy-iri wants from=to, got: " + value);
				}
				iriProxies.add(new String[] { value.substring(0, sep), value.substring(sep + 1) });
			} else if ("--format".equals(key)) {
				format = value != null ? value : next(args, ++i, key);
			} else if ("-".equals(arg)) {
				inputs.add(arg);
			} else if (arg.startsWith("-")) {
				throw new UsageException("Unknown option: " + arg);
			} else {
				inputs.add(arg);
			}
		}
		if (inputs.isEmpty()) {
			throw new UsageException("no input; give TOGETLTSV files as arguments or use --input");
		}
		if (!RDFExporter.NT.equals(format) && !RDFExporter.NQ.equals(format)
				&& !RDFExporter.TTL.equals(format) && !RDFExporter.OWL.equals(format)) {
			throw new UsageException("unknown --format: " + format + " (expected nt, nq, ttl, owl)");
		}
	}
	
	private static String next(String[] args, int index, String option) throws UsageException {
		if (index >= args.length) {
			throw new UsageException("Missing value for " + option);
		}
		return args[index];
	}
	
	private int execute() throws IOException, TOGETLTSVParseFailure {
		ByteArrayOutputStream buffer = new ByteArrayOutputStream();
		Writer writer = new OutputStreamWriter(buffer, StandardCharsets.UTF_8);
		RDFExporter exporter = new RDFExporter(writer, format, Namespaces.newAliasTable(), flatten, iriProxies);
		for (String spec : inputs) {
			String text = "-".equals(spec)
					? readAll(System.in)
					: new String(Files.readAllBytes(Paths.get(spec)), StandardCharsets.UTF_8);
			List<Statement> statements;
			try {
				statements = TOGETLTSVReader.readAll(new java.io.StringReader(text));
			} catch (net.nuke24.togetl.togetltsv.TOGETLTSVParseException e) {
				throw new TOGETLTSVParseFailure(spec + ": " + e.getMessage());
			}
			for (Statement statement : statements) {
				exporter.write(statement);
			}
		}
		exporter.finish();
		byte[] bytes = buffer.toByteArray();
		if ("-".equals(output)) {
			System.out.write(bytes);
			System.out.flush();
		} else {
			Path target = Paths.get(output);
			Path parent = target.toAbsolutePath().getParent();
			if (parent != null) {
				Files.createDirectories(parent);
			}
			Files.write(target, bytes);
		}
		System.err.println("Exported " + inputs.size() + " stream(s) as " + format
				+ " -> " + output);
		return 0;
	}
	
	private static String readAll(InputStream in) throws IOException {
		ByteArrayOutputStream buf = new ByteArrayOutputStream();
		byte[] block = new byte[8192];
		int n;
		while ((n = in.read(block)) >= 0) {
			buf.write(block, 0, n);
		}
		return new String(buf.toByteArray(), StandardCharsets.UTF_8);
	}
	
	public static void usage(java.io.PrintStream err) {
		err.println("Usage: togetl export [options] <stream.togetltsv|->...");
		err.println();
		err.println("  -i, --input=<file|->   TOGETLTSV stream (repeatable; - = stdin)");
		err.println("  -o, --output=<file|->  output (default: -)");
		err.println("  --format=<nt|nq|ttl>   serialization (default: nq); ttl uses");
		err.println("                         TriG named-graph syntax when needed");
		err.println();
		err.println("  --flatten            merge all named graphs into the default graph");
		err.println("  --proxy-iri=<from>=<to>  rewrite IRI prefixes (repeatable); e.g.");
		err.println("                       tag:nuke24.net,2026-11:=http://example/prox/");
		err.println("                       for tools that reject non-http schemes");
		err.println("                       (deduplicated) - for strict Turtle/OWL-API");
		err.println("                       consumers like WebVOWL");
		err.println("The source column becomes the named graph (unless --flatten);");
		err.println("locations are dropped");
		err.println("(not representable in RDF 1.1).");
	}
}
