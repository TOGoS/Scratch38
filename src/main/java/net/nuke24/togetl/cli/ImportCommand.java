package net.nuke24.togetl.cli;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.nuke24.togetl.Namespaces;
import net.nuke24.togetl.SourceLocation;
import net.nuke24.togetl.ValueWithLocation;
import net.nuke24.togetl.Version;
import net.nuke24.togetl.dialect.Dialect;
import net.nuke24.togetl.dialect.Dialects;
import net.nuke24.togetl.dialect.Format;
import net.nuke24.togetl.dialect.FormatAndDialect;
import net.nuke24.togetl.dialect.OrgDialect;
import net.nuke24.togetl.dialect.TEFDocumentSink;
import net.nuke24.togetl.manifest.ManifestReader;
import net.nuke24.togetl.org.OrgParser;
import net.nuke24.togetl.etl.ImportReport;
import net.nuke24.togetl.etl.DocumentImport;
import net.nuke24.togetl.hash.BitprintScheme;
import net.nuke24.togetl.hash.SHA1Scheme;
import net.nuke24.togetl.etl.BlobInfo;
import net.nuke24.togetl.ident.Identifiers;
import net.nuke24.togetl.ident.SourceRegistry;
import net.nuke24.togetl.rdf.Location;
import net.nuke24.togetl.rdf.Statement;
import net.nuke24.togetl.rdf.StatementConsumer;
import net.nuke24.togetl.tef.TEFComment;
import net.nuke24.togetl.tef.TEFDirective;
import net.nuke24.togetl.tef.TEFEntry;
import net.nuke24.togetl.tef.TEFHeader;
import net.nuke24.togetl.tef.TEFReadException;
import net.nuke24.togetl.tef.TEFReader;
import net.nuke24.togetl.tef.TEFSink;
import net.nuke24.togetl.togetltsv.TOGETLTSVWriter;
import net.nuke24.togetl.util.LineChunker;
import net.nuke24.togetl.util.Sink;
import net.nuke24.togetl.util.ThrowingFunction;

/**
 * {@code togetl import}: read one or more source documents and write a
 * TOGETLTSV stream. Inputs may be given as bare arguments (or {@code --input});
 * {@code -} means standard input, spooled once to a temp file when needed.
 */
public final class ImportCommand {
	enum SourceURIDerivationMethod {
		BITPRINT, SHA1;
		
		public static SourceURIDerivationMethod named(String name) {
			if( "bitprint".equals(name) ) return BITPRINT;
			if( "sha1".equals(name) ) return SHA1;
			throw new IllegalArgumentException("No such source URI derivation method: '"+name+"'");
		}
	};
	
	/** Name of command for error-reporting purposes */
	static final String SELF_NAME = "togetl import";
	
	private final List<String> inputs;
	private final String output;
	private final String sourceUri;
	private final String sourceFileId;
	private final SourceURIDerivationMethod sourceUriDm;
	/** Explicit dialect; null to derive from stream */
	private final Dialect sourceDialect;
	private final String reportPath;
	
	private ImportCommand(
		List<String> inputNames,
		String outputNames,
		String sourceUri,
		String sourceFileId,
		// TODO: sourceUri and sourceUriDm are mutually exclusive;
		// we could have the explicit source URI be a field in
		// SourceURIDerivationMethod (requiring it to not be an enum, but what
		// is currently SourceURIDerivationMethod could just be a HashURIScheme)
		SourceURIDerivationMethod sourceUriDm,
		Dialect sourceDialect,
		String reportPath
	) {
		this.inputs = inputNames;
		this.output = outputNames;
		this.sourceUri = sourceUri;
		this.sourceFileId = sourceFileId;
		this.sourceUriDm = sourceUriDm;
		this.sourceDialect = sourceDialect;
		this.reportPath = reportPath;
	}
	
	public static int run(String[] args) {
		for (String arg : args) {
			if ("--help".equals(arg) || "-h".equals(arg)) {
				usage(System.out);
				return 0;
			}
		}
		try {
			ImportCommand command = parse(args);
			return command.execute();
		} catch (UsageException e) {
			System.err.println(SELF_NAME + ": " + e.getMessage());
			usage(System.err);
			return 1;
		} catch (TEFReadException e) {
			System.err.println(SELF_NAME + ": " + e.getMessage());
			return 1;
		} catch (IOException e) {
			System.err.println(SELF_NAME + ": " + e.getMessage());
			return 1;
		} catch (IllegalArgumentException e) {
			System.err.println(SELF_NAME + ": " + e.getMessage());
			return 1;
		}
	}
	
	private static ImportCommand parse(String[] args) throws UsageException {
		List<String> inputs = new ArrayList<String>();
		String output = "-";
		String sourceUri = null;
		String sourceFileId = null;
		SourceURIDerivationMethod sourceUriDm = null;
		String dialect = null;
		String reportPath = null;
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
				inputs.add(value != null ? value : argAt(args, ++i, key));
			} else if ("--output".equals(key) || "-o".equals(key)) {
				output = value != null ? value : argAt(args, ++i, key);
			} else if ("--source-uri".equals(key)) {
				sourceUri = value != null ? value : argAt(args, ++i, key);
			} else if ("--derive-source-uri".equals(key)) {
				String sourceUriDmName = value != null ? value : argAt(args, ++i, key);
				sourceUriDm = SourceURIDerivationMethod.named(sourceUriDmName);
			} else if ("--dialect".equals(key)) {
				dialect = value != null ? value : argAt(args, ++i, key);
			} else if ("--source-file-id".equals(key)) {
				sourceFileId = value != null ? value : argAt(args, ++i, key);
			} else if ("--report".equals(key)) {
				reportPath = value != null ? value : argAt(args, ++i, key);
			} else if ("-".equals(arg)) {
				inputs.add(arg);
			} else if (arg.startsWith("-")) {
				throw new UsageException("Unknown option: " + arg);
			} else {
				inputs.add(arg);
			}
		}
		if (inputs.isEmpty()) {
			throw new UsageException("no input; give source files as arguments or use --input");
		}
		for (String spec : inputs) {
			if (spec.isEmpty()) {
				throw new UsageException("empty input argument");
			}
		}
		if (output == null || output.isEmpty()) {
			throw new UsageException("--output must not be empty");
		}
		if (sourceUri != null && inputs.size() > 1) {
			throw new UsageException("--source-uri names one document; use it with a single input");
		}
		if (sourceFileId != null && inputs.size() > 1) {
			throw new UsageException("--source-file-id names one document; use it with a single input");
		}
		Dialect sourceDialect = null;
		if (dialect != null) {
			if (dialect.isEmpty()) {
				throw new UsageException("--dialect must not be empty");
			}
			try {
				// Validated once, here: every holder downstream gets the
				// enum, so nothing after this point resolves or rechecks.
				sourceDialect = Dialects.resolve(dialect);
			} catch (IllegalArgumentException e) {
				throw new UsageException(e.getMessage());
			}
		}
		if (sourceUri == null && sourceUriDm == null) {
			throw new UsageException("--source-uri or --derive-source-uri is required");
		}
		if (sourceUri != null && sourceUriDm != null) {
			throw new UsageException("--source-uri and --derive-source-uri are mutually exclusive");
		}
		return new ImportCommand(
			new ArrayList<String>(inputs),
			output,
			sourceUri,
			sourceFileId,
			sourceUriDm,
			sourceDialect,

			reportPath
		);
	}
	
	private static String argAt(String[] args, int index, String option) throws UsageException {
		if (index >= args.length) {
			throw new UsageException("Missing value for " + option);
		}
		return args[index];
	}
	
	private int execute() throws IOException {
		SourceRegistry registry = SourceRegistry.loadDefault();
		boolean stdout = "-".equals(output);
		OutputStream finalOut = stdout ? System.out : openOutputBytes(Paths.get(output));
		Path stdinSpool = null;
		ImportReport report = new ImportReport();
		int status = 0;
		boolean fatal = false;
		boolean ok = false;
		try {
			for (String spec : inputs) {
				Path file;
				if ("-".equals(spec)) {
					if (stdinSpool == null) {
						// Spool stdin once; a repeated "-" reads the same content.
						stdinSpool = spoolStdin();
					}
					file = stdinSpool;
				} else {
					file = Paths.get(spec);
				}
				int result;
				try {
					result = importStaged(file, "-".equals(spec), report, finalOut, registry);
				} catch (IllegalArgumentException refusal) {
					// A file whose interpretation cannot be resolved (no
					// dialect, declaration conflict, unidentifiable org
					// document) is refused on its own: sibling files and
					// already-streamed output stand, the exit status
					// records the refusal. Only reader give-ups wipe.
					System.err.println("togetl import: " + file + ": " + refusal.getMessage());
					if (status == 0) {
						status = 1;
					}
					continue;
				}
				if (result < 0) {
					fatal = true;
				} else if (result > status) {
					status = result;
				}
			}
			if (reportPath != null) {
				writeReport(reportPath, report);
			}
			ok = true;
		} finally {
			if (stdout) {
				finalOut.flush();
			} else {
				finalOut.close();
			}
			if (stdinSpool != null) {
				Files.deleteIfExists(stdinSpool);
			}
			// The output is all-or-nothing with respect to give-up failures:
			// streams from files that parsed fine stay out if any file failed
			// (the pre-positional-args single-file behavior, generalized).
			if (!stdout && (fatal || !ok)) {
				Files.deleteIfExists(Paths.get(output));
			}
		}
		return fatal ? 1 : status;
	}
	
	private static OutputStream openOutputBytes(Path target) throws IOException {
		Path parent = target.toAbsolutePath().getParent();
		if (parent != null) {
			Files.createDirectories(parent);
		}
		return Files.newOutputStream(target);
	}
	
	/**
	 * Parses one file into a staged temp stream and appends it to the run's
	 * output only on success, so a document the reader gives up on
	 * contributes no partial bytes. Returns 0/2 for success (clean/with
	 * source syntax errors) or -1 when this file was given up on.
	 */
	private int importStaged(
		Path file,
		boolean stdinSpec,
		ImportReport report,
		OutputStream finalOut,
		SourceRegistry registry
	) throws IOException {
		BlobInfo blob = digest(file);
		String effectiveSourceUri = resolveSourceUri(blob);
		final ImportOutcome outcome = new ImportOutcome();
		final SourceFDI commandLineSfdi = new SourceFDI(
			null,
			sourceDialect == null ? null : ValueWithLocation.of(
				sourceDialect, "indicated on command-line"
			),
			sourceFileId == null ? null : ValueWithLocation.of(
				sourceFileId, "indicated on command-line"
			)
		);
		FormatGuesser guesser = new FormatGuesser(
			fromHeaders -> {
				ImportPlan plan = buildImportPlan(
					commandLineSfdi, fromHeaders, file, stdinSpec, blob, effectiveSourceUri, registry
				);
				return openParser(plan, file, report, outcome);
			}
		);
		InputStream in = Files.newInputStream(file);
		try {
			byte[] block = new byte[FormatGuesser.HEAD_BYTES];
			int n;
			while ((n = in.read(block)) >= 0) {
				if (n > 0) {
					guesser.accept(Optional.of(Arrays.copyOf(block, n)));
				}
			}
			guesser.accept(Optional.<byte[]>empty());
			outcome.stageWriter.close();
			outcome.stageWriter = null;
			InputStream staged = Files.newInputStream(outcome.stage);
			try {
				byte[] chunk = new byte[65536];
				int m;
				while ((m = staged.read(chunk)) >= 0) {
					if (m > 0) {
						finalOut.write(chunk, 0, m);
					}
				}
			} finally {
				staged.close();
			}
			say("Imported " + effectiveSourceUri + " from " + file);
			say("  document " + outcome.source.getDocumentIri());
			if (outcome.sourceFileIri != null) {
				say("  source-file " + outcome.sourceFileIri);
			}
			say("  document-import " + outcome.source.getDocumentImportIri());
			say("  entries " + outcome.entryCount + ", statements " + outcome.counter.count);
			say("  unmapped " + (report.getOccurrenceCount() - outcome.occurrencesBefore)
					+ " occurrence(s) in " + (report.getRowCount() - outcome.rowsBefore) + " row(s)");
			int fileSyntaxErrors = report.getSyntaxErrorCount() - outcome.syntaxBefore;
			if (fileSyntaxErrors > 0) {
				say("  source syntax errors: " + fileSyntaxErrors
						+ " (exit code 2; the output was still written)");
				return 2;
			}
			return 0;
		} catch (TEFReadException e) {
			say("togetl import: " + e.getMessage());
			say("togetl import: giving up on " + file + "; continuing with remaining inputs");
			return -1;
		} finally {
			in.close();
			if (outcome.stageWriter != null) {
				try {
					outcome.stageWriter.close();
				} catch (IOException e) {
					// The stage is deleted regardless.
				}
			}
			if (outcome.stage != null) {
				Files.deleteIfExists(outcome.stage);
			}
		}
	}
	
	/**
	 * Builds the real parser chain, called by the guesser's factory
	 * stage as its first block arrives: the head bytes are the complete
	 * Opens the staging writer and parser chain from a precomputed import
	 * plan. Planning (merging header/CLI metadata and choosing identities)
	 * happens separately in {@link #buildImportPlan}.
	 *
	 * <p>Also records report context and per-file counters in the shared
	 * outcome object before any parser output flows.</p>
	 *
	 * returns the sink the stage forwards every block into.
	 */
	private ImportPlan buildImportPlan(
		SourceFDI fromCommandLine,
		SourceFDI fromHeaders,
		Path file,
		boolean stdinSpec,
		BlobInfo blob,
		String effectiveSourceUri,
		SourceRegistry registry
	) {
		SourceFDI combined = SourceFDI.combine(fromCommandLine, fromHeaders);
		if (combined.dialect == null) {
			// Empty-valued declarations resolve to nothing at discovery;
			// this is the "declared nothing" refusal after CLI+file merge.
			throw new IllegalArgumentException("no dialect: pass --dialect=<name|uri> "
					+ "or declare " + Dialects.SOURCE_DIALECT_TEF_HEADER + " in the file");
		}
		ValueWithLocation<Format> effectiveFormat = combined.format;
		if (effectiveFormat == null) {
			throw new IllegalArgumentException("cannot determine the format from "
					+ "the first " + FormatGuesser.HEAD_BYTES + " bytes (no #format line, Org "
					+ "keyword, or TEF header/entry line)");
		}
		FormatAndDialect interpretation = new SourceFDI(
			effectiveFormat,
			combined.dialect,
			combined.sourceFileId
		).interpretation();
		
		String declaredId = ValueWithLocation.valueOf(combined.sourceFileId);
		String sourceFileIri = null;
		boolean identityUnknown = false;
		if (declaredId != null && !declaredId.isEmpty()) {
			sourceFileIri = registry.canonicalize(declaredId);
			identityUnknown = sourceFileIri == null;
			if (identityUnknown) {
				sourceFileIri = declaredId;
			}
		} else if (sourceUri != null) {
			String canonical = registry.canonicalize(sourceUri);
			sourceFileIri = canonical != null ? canonical : sourceUri;
		} else if (!stdinSpec) {
			String minted = Identifiers.mint("sources", stripExtension(file.getFileName().toString()));
			String canonical = registry.canonicalize(minted);
			sourceFileIri = canonical != null ? canonical : minted;
		}
		String sourceFilename = stdinSpec ? null : file.getFileName().toString();
		String fileHost = sourceFileIri == null ? null : registry.getFileHost(sourceFileIri);
		DocumentImport source = DocumentImport.of(
				blob.withUri(effectiveSourceUri),
				interpretation.format().tag(),
				interpretation.format().parserVersion(),
				Version.VOCAB_VERSION,
				interpretation.dialectName(),
				sourceFileIri,
				sourceFilename,
				fileHost
		);
		return new ImportPlan(
				combined,
				interpretation,
				declaredId,
				identityUnknown && !registry.isEmpty(),
				sourceFileIri,
				source
		);
	}
	
	private Sink<byte[]> openParser(
		ImportPlan plan,
		Path file,
		ImportReport report,
		ImportOutcome outcome
	) throws IOException {
		report.setActiveSource(plan.source.getDocumentImportIri());
		if (plan.identityUnknown) {
			report.record(
				ImportReport.UNKNOWN_SOURCE_FILE, "", plan.declaredId,
				locationOf(plan.sourceFdi.sourceFileId)
			);
			System.err.println(
					"togetl import: warning: " + plan.declaredId +
					" is not a registered source file (vocab/sources.tef)");
		}
		outcome.source = plan.source;
		outcome.sourceFileIri = plan.sourceFileIri;
		outcome.rowsBefore = report.getRowCount();
		outcome.occurrencesBefore = report.getOccurrenceCount();
		outcome.syntaxBefore = report.getSyntaxErrorCount();
		outcome.stage = Files.createTempFile("togetl-stage-", ".togetltsv");
		Writer stageWriter = new OutputStreamWriter(
				Files.newOutputStream(outcome.stage), StandardCharsets.UTF_8);
		outcome.stageWriter = stageWriter;
		outcome.counter = new CountingConsumer();
		final TOGETLTSVWriter tsv = new TOGETLTSVWriter(stageWriter, Namespaces.newAliasTable());
		StatementConsumer consumer = new StatementConsumer() {
			@Override
			public void accept(Statement statement) throws IOException {
				tsv.write(statement);
				outcome.counter.accept(statement);
			}
		};
		FormatAndDialect interpretation = plan.interpretation;
		if (interpretation.format() == Format.MANIFEST) {
			return manifestParser(interpretation, plan.source, tsv, consumer, report, outcome);
		}
		if (interpretation.format() == Format.ORG) {
			return makeOrgParser(interpretation, plan.source, file.getFileName().toString(),
					tsv, consumer, report, outcome);
		}
		return tefParser(interpretation, plan.source, tsv, consumer, report, outcome);
	}
	
	private Sink<byte[]> tefParser(
			FormatAndDialect interpretation,
			final DocumentImport source,
			final TOGETLTSVWriter tsv,
			final StatementConsumer consumer,
			final ImportReport report,
			final ImportOutcome outcome
	) throws IOException {
		final TEFDocumentSink document = Dialects.tef(interpretation.dialect())
				.begin(source, consumer, report);
		final CountingSink entries = new CountingSink(document);
		Sink<byte[]> parser = TEFReader.parser(source.getSourceIri(), entries);
		return onEnd(parser, new OnEnd() {
			@Override
			public void run() throws IOException {
				document.finish();
				outcome.entryCount = entries.entryCount;
				tsv.flush();
			}
		});
	}
	
	private Sink<byte[]> makeOrgParser(
		FormatAndDialect interpretation,
		final DocumentImport source,
		String filename,
		final TOGETLTSVWriter tsv,
		final StatementConsumer consumer,
		final ImportReport report,
		final ImportOutcome outcome
	) {
		final OrgParser parser = new OrgParser();
		final Sink<byte[]> chunkSink = new LineChunker(filename, 0, parser);
		final OrgDialect dialect = Dialects.org(interpretation.dialect());
		return onEnd(chunkSink, new OnEnd() {
			@Override
			public void run() throws IOException {
				net.nuke24.togetl.org.OrgDocument document = parser.document();
				// Dialect owns metadata emission via its inner TEFDialect.begin().
				outcome.entryCount = dialect.map(document, source, consumer, report);
				for (net.nuke24.togetl.org.OrgDiagnostic diagnostic : document.getDiagnostics()) {
					report.record(ImportReport.ORG_DIAGNOSTIC, "", diagnostic.getMessage(),
							Location.at(diagnostic.getLine(), 1));
				}
				tsv.flush();
			}
		});
	}
	
	private Sink<byte[]> manifestParser(
		FormatAndDialect interpretation,
		final DocumentImport source,
		final TOGETLTSVWriter tsv,
		final StatementConsumer consumer,
		final ImportReport report,
		final ImportOutcome outcome
	) {
		final ManifestReader.Buffered buffered = new ManifestReader.Buffered();
		final net.nuke24.togetl.dialect.ManifestDialect dialect =
				Dialects.manifest(interpretation.dialect());
		return onEnd(buffered, new OnEnd() {
			@Override
			public void run() throws IOException {
				// Dialect owns metadata emission (explicitly, or via an inner
				// MappingTEFDialect), same contract as the org dialects.
				outcome.entryCount = dialect.map(buffered.document(), source, consumer, report);
				tsv.flush();
			}
		});
	}
	
	/** Action run when end-of-input passes through a parser sink. */
	private interface OnEnd {
		void run() throws IOException;
	}
	
	private static Sink<byte[]> onEnd(final Sink<byte[]> parser, final OnEnd action) {
		return new Sink<byte[]>() {
			@Override
			public void accept(Optional<byte[]> item) throws IOException {
				parser.accept(item);
				if (!item.isPresent()) {
					action.run();
				}
			}
		};
	}
	
	/** What the mid-stream callback hands back for the summary print:
	 *  the identity it decided, where the staged output went, and how
	 *  much came out. */
	private static final class ImportOutcome {
		DocumentImport source;
		String sourceFileIri;
		CountingConsumer counter;
		Writer stageWriter;
		Path stage;
		long entryCount;
		int rowsBefore;
		int occurrencesBefore;
		int syntaxBefore;
	}
	
	private static final class ImportPlan {
		final SourceFDI sourceFdi;
		final FormatAndDialect interpretation;
		final String declaredId;
		final boolean identityUnknown;
		final String sourceFileIri;
		final DocumentImport source;
		
		ImportPlan(
			SourceFDI sourceFdi,
			FormatAndDialect interpretation,
			String declaredId,
			boolean identityUnknown,
			String sourceFileIri,
			DocumentImport source
		) {
			this.sourceFdi = sourceFdi;
			this.interpretation = interpretation;
			this.declaredId = declaredId;
			this.identityUnknown = identityUnknown;
			this.sourceFileIri = sourceFileIri;
			this.source = source;
		}
	}
	
	/**
	 * Push stage over the whole document stream. Its state is three
	 * nullable slots and the buffer they need: the format, the dialect,
	 * and once both are settled at the end of the file-level header
	 * region, the parser. Values arrive from either half of the same
	 * slot: handed in by the constructor (--dialect), or set here when
	 * the head lines reveal them.
	 *
	 * <p>While unresolved it buffers blocks, watching the lines they
	 * make: Format.signal for the format slot, a header key or Org
	 * keyword for the dialect slot, and the header region's end - the
	 * last line a declaration can live on, which also keeps the
	 * replayed head covering the file-id the callback reads for
	 * identity. When settled it instantiates the parser through
	 * the callback, replays the buffered head to it, and every later
	 * block passes straight through. Nobody queries it: its only
	 * output is the sink it feeds.</p>
	 *
	 * <p>Fail-fast: a format no signal line names within the first
	 * HEAD_BYTES refuses the file rather than defaulting - every input
	 * is expected to name itself, and a silent default would import
	 * it under an interpretation nobody chose. A dialect nobody names
	 * is refused outright, with the established message; refusals speak
	 * on stderr, not in report rows.</p>
	 */
	private static final class FormatGuesser implements Sink<byte[]> {
		/** Bytes within which the format signal must appear. */
		static final int HEAD_BYTES = 4096;
		
		/**
		 * Builds the parser chain given source interpretation information
		 * gleaned from the command-line and/or the stream's header
		 * (already read by the FormatGuesser, but buffered and passed into
		 * the resulting sink along with everything else in the stream)
		 */
		private final ThrowingFunction<SourceFDI,Sink<byte[]>,IOException> parserFactory;
		private final ByteArrayOutputStream head = new ByteArrayOutputStream();
		private Sink<byte[]> parser;
		
		FormatGuesser(
			ThrowingFunction<SourceFDI,Sink<byte[]>,IOException> parserFactory
		) {
			this.parserFactory = parserFactory;
		}
		
		public @Override void accept(Optional<byte[]> item) throws IOException {
			if( parser != null ) {
				parser.accept(item);
				return;
			} else {
				if( item.isPresent() ) {
					byte[] chunk = item.get();
					head.write(chunk, 0, chunk.length);
				}
				
				boolean atEof = !item.isPresent();
				if( atEof || head.size() >= HEAD_BYTES ) {
					fire(atEof);
				}
			}
		}
		
		static final Pattern ORG_FILE_HEADER_PAT = Pattern.compile("^#\\+([^:]+):\\s*(.*)$");
		static final Pattern TEF_FILE_HEADER_PAT = Pattern.compile("^([^#\\s].*?):(?:\\s+(.*))?$");
		static final Pattern TEF_HEADER_CONTINUATION_PAT = Pattern.compile("^\\s+");
		
		private static void observe(LineChunker.Line line, GleanState state) {
			// TODO: Pass the source URI into FormatGuesser so this can be right;
			// I think we can just replace LineChunker.Line entirely with ValueWithLocation!
			SourceLocation sLoc = SourceLocation.of("source headers TODO FIXME", Location.at(line.number + 1, 1));

			if( state.headerEnded ) return; // Nothing more to read!
			
			String text = line.text;
			if( text.startsWith("\uFEFF") ) text = text.substring(1);
			// TODO: Trim right whitespace, but not left whitespace
			
			// Format handled separately, since it has a different...format
			Format lineIndicatedFormat = Format.signal(text);
			boolean explicitFormatLine = text.trim().startsWith("#format ");
			if( lineIndicatedFormat != null && (
				state.format == null || explicitFormatLine || lineIndicatedFormat != Format.TEF
			) ) {
				// SharpFormat convention sort of allows for multiple formats
				// to be indicated, with the last one being the most specific.
				// So we'll just keep overwriting whatever we have.
				state.format = ValueWithLocation.of(lineIndicatedFormat, sLoc);
			}
			
			// Other headers get a somewhat uniform treatment
			
			String lineIndicatedDialectName = null;
			String lineIndicatedFileId = null;
			
			Matcher m;
			if( (m = ORG_FILE_HEADER_PAT.matcher(text)).matches() ) {
				String k = m.group(1).toUpperCase();
				String v = m.group(2);
				while( k.startsWith("+") ) k = k.substring(1);
				switch( k ) {
				case "TOGETL-SOURCE-DIALECT": lineIndicatedDialectName = v; break;
				case "TOGETL-FILE-ID": lineIndicatedFileId = v; break;
				}
			} else if( (m = TEF_FILE_HEADER_PAT.matcher(text)).matches() ) {
				String k = m.group(1).toLowerCase();
				String v = declaredValue(m.group(2));
				switch( k ) {
				case Dialects.SOURCE_DIALECT_TEF_HEADER: lineIndicatedDialectName = v; break;
				case Dialects.FILE_ID_TEF_HEADER       : lineIndicatedFileId      = v; break;
				}
			} else if( (m = TEF_HEADER_CONTINUATION_PAT.matcher(text)).matches() ) {
				// Don't try to continue continuation lines, but
				// don't call this end of region, either.
			} else if( text.startsWith("#") ) {
				// TEF or Org comment.  Ignore.  Still in header.
			} else {
				state.headerEnded = true;
			}
			
			if( lineIndicatedDialectName != null ) {
				if( state.dialect != null ) {
					// TODO: Maybe emit a warning
				}
				state.dialect = ValueWithLocation.of(Dialects.resolve(lineIndicatedDialectName), sLoc);
			}
			if( lineIndicatedFileId != null ) {
				if( state.fileId != null ) {
					// TODO: Maybe emit a warning
				}
				state.fileId = ValueWithLocation.of(lineIndicatedFileId, sLoc);
			}
		}
		
		/**
		 * Either file-level spelling of the dialect declaration, valued
		 * as written: the TEF header key (unindented - an indented line
		 * is a continuation, and the region already ended is checked by
		 * the caller) or the Org keyword, case-insensitive like the Org
		 * scanner treats them.
		 */
		private static String declarationIn(String raw, String trimmed) {
			return valueIn(raw, trimmed, Dialects.SOURCE_DIALECT_TEF_HEADER, "TOGETL-SOURCE-DIALECT");
		}
		
		private static String fileIdIn(String raw, String trimmed) {
			return valueIn(raw, trimmed, Dialects.FILE_ID_TEF_HEADER, "TOGETL-FILE-ID");
		}
		
		private static String valueIn(String raw, String trimmed, String tefHeaderName, String orgKeywordName) {
			if (raw.startsWith(" ") || raw.startsWith("\t")) {
				return null; // an indented line is a header continuation
			}
			if (trimmed.startsWith(tefHeaderName + ":")) {
				int after = tefHeaderName.length() + 1;
				// A value hugging the colon isn't a header line at all
				// (FileHeaders.headerKey requires ": " or end-of-line) -
				// it would end the parser's header scan instead.
				if (after < trimmed.length() && trimmed.charAt(after) != ' '
						&& trimmed.charAt(after) != '\t') {
					return null;
				}
				return declaredValue(trimmed.substring(after).trim());
			}
			if (trimmed.startsWith("#+")) {
				int colon = trimmed.indexOf(':');
				if (colon > 2 && orgKeywordName.equals(trimmed.substring(2, colon)
						.trim().toUpperCase(java.util.Locale.ROOT))) {
					return declaredValue(trimmed.substring(colon + 1).trim());
				}
			}
			return null;
		}
		
		/** An empty value declares nothing: no candidate to resolve. */
		private static String declaredValue(String value) {
			return value.isEmpty() ? null : value;
		}
		
		private static SourceFDI gleanFromHead(byte[] bytes) throws IOException {
			final GleanState state = new GleanState();
			LineChunker chunker = new LineChunker(null, 0, new Sink<LineChunker.Line>() {
				@Override
				public void accept(Optional<LineChunker.Line> line) {
					if (line.isPresent()) {
						observe(line.get(), state);
					}
				}
			});
			chunker.accept(Optional.of(bytes));
			chunker.accept(Optional.<byte[]>empty());
			return new SourceFDI(
				state.format,
				state.dialect,
				state.fileId
			);
		}
		
		private static final class GleanState {
			ValueWithLocation<Format> format;
			ValueWithLocation<Dialect> dialect;
			ValueWithLocation<String> fileId;
			boolean headerEnded;
		}
		
		private void fire(boolean atEndOfInput) throws IOException {
			byte[] bytes = head.toByteArray();
			head.reset();
			SourceFDI fromHeaders = gleanFromHead(bytes);
			parser = parserFactory.apply(fromHeaders);
			parser.accept(Optional.of(bytes));
			if (atEndOfInput) {
				parser.accept(Optional.<byte[]>empty());
			}
		}
	}
	
	private static final class SourceFDI {
		final ValueWithLocation<Format> format;
		final ValueWithLocation<Dialect> dialect;
		final ValueWithLocation<String> sourceFileId;
		
		SourceFDI(
			ValueWithLocation<Format> format,
			ValueWithLocation<Dialect> dialect,
			ValueWithLocation<String> sourceFileId
		) {
			this.format = format;
			this.dialect = dialect;
			this.sourceFileId = sourceFileId;
		}
		
		FormatAndDialect interpretation() {
			return FormatAndDialect.resolve(
				ValueWithLocation.valueOf(format),
				ValueWithLocation.valueOf(dialect)
			);
		}
		
		static SourceFDI combine(SourceFDI preferred, SourceFDI fallback) {
			return new SourceFDI(
				first(preferred == null ? null : preferred.format, fallback == null ? null : fallback.format),
				first(preferred == null ? null : preferred.dialect, fallback == null ? null : fallback.dialect),
				first(preferred == null ? null : preferred.sourceFileId, fallback == null ? null : fallback.sourceFileId)
			);
		}
		
		private static <T> ValueWithLocation<T> first(ValueWithLocation<T> a, ValueWithLocation<T> b) {
			return a != null ? a : b;
		}
	}
	
	private static Location locationOf(ValueWithLocation<?> valueWithLocation) {
		if (valueWithLocation == null || valueWithLocation.location == null || valueWithLocation.location.position == null) {
			return Location.none();
		}
		return valueWithLocation.location.position;
	}
	
	private static String stripExtension(String filename) {
		int dot = filename.lastIndexOf('.');
		return dot > 0 ? filename.substring(0, dot) : filename;
	}
	
	private String resolveSourceUri(BlobInfo blob) throws IOException {
		if (sourceUriDm != null) {
			// Dispatch on the method: adding an enum member must land here
			// and be implemented, not silently reuse the bitprint URI.
			switch (sourceUriDm) {
				case BITPRINT:
					return blob.getBitprintUri();
				case SHA1:
					return blob.getSha1Uri();
			}
			throw new IOException("unimplemented --derive-source-uri method: " + sourceUriDm);
		}
		if (sourceUri.startsWith(BitprintScheme.BITPRINTURNPREFIX)) {
			if (!sourceUri.equals(blob.getBitprintUri())) {
				throw new IOException("source URI does not match the input's bitprint: expected "
						+ blob.getBitprintUri() + " but got " + sourceUri);
			}
		} else if (sourceUri.startsWith(SHA1Scheme.SHA1URNPREFIX)) {
			if (!sourceUri.equals(blob.getSha1Uri())) {
				throw new IOException("source URI does not match the input's SHA-1: expected "
						+ blob.getSha1Uri() + " but got " + sourceUri);
			}
		} else {
			say("togetl import: warning: source URI is not a recognized "
					+ "content-hash URN (urn:bitprint:/urn:sha1:) ("
					+ sourceUri + "); this may cause problems downstream");
		}
		return sourceUri;
	}
	
	private static Path spoolStdin() throws IOException {
		// Suffix is cosmetic: format resolution reads the stream, never
		// the (temp) filename.
		Path spool = Files.createTempFile("togetl-import-", ".input");
		try {
			Files.copy(System.in, spool, StandardCopyOption.REPLACE_EXISTING);
		} catch (IOException e) {
			Files.deleteIfExists(spool);
			throw e;
		}
		return spool;
	}
	
	private static BlobInfo digest(Path file) throws IOException {
		BlobInfo.Digester digester = new BlobInfo.Digester();
		InputStream in = Files.newInputStream(file);
		try {
			byte[] block = new byte[65536];
			int n;
			while ((n = in.read(block)) >= 0) {
				if (n > 0) {
					digester.accept(Optional.of(Arrays.copyOf(block, n)));
				}
			}
		} finally {
			in.close();
		}
		digester.accept(Optional.<byte[]>empty());
		return digester.result();
	}
	
	private void say(String message) {
		System.err.println("# " + message);
	}
	
	private static void writeReport(String path, ImportReport report) throws IOException {
		Writer out;
		boolean toErr = "-".equals(path);
		if (toErr) {
			// FilterOutputStream on System.err whose close() only flushes;
			// stderr must survive the report (and is read late, so tests can
			// capture it via System.setErr).
			java.io.OutputStream sink = new java.io.FilterOutputStream(System.err) {
				@Override
				public void close() throws IOException {
					flush();
				}
			};
			out = new OutputStreamWriter(sink, StandardCharsets.UTF_8);
		} else {
			Path target = Paths.get(path);
			Path parent = target.toAbsolutePath().getParent();
			if (parent != null) {
				Files.createDirectories(parent);
			}
			out = new OutputStreamWriter(Files.newOutputStream(target), StandardCharsets.UTF_8);
		}
		try {
			report.writeTsv(out);
		} finally {
			out.close();
		}
	}
	
	public static void usage(java.io.PrintStream err) {
		err.println("Usage: togetl import [options] <file|->...");
		err.println();
		err.println("  <file|->...            Source documents (or use --input; - = stdin)");
		err.println("  -i, --input=<file|->   Source document (repeatable; legacy form)");
		err.println("  -o, --output=<file|->  TOGETLTSV output (default: -)");
		err.println("  --source-uri=<uri>     Source URI of the document");
		err.println("  --derive-source-uri=<method>  Derive the source URI from the content (bitprint, sha1)");
		err.println("  --dialect=<name|uri>  " + Dialects.names() + " (no default;");
		err.println("                       without it each file must declare togetl:source-dialect)");
		err.println("  format: sniffed from leading lines (#format URI names it; #+");
		err.println("                       keyword lines mean Org; else TEF); never from filenames");
		err.println("  --source-file-id=<uri> Override the source-file entity (single input only)");
		err.println("  --report=<file|->      Write the unmapped-construct report as TSV");
		err.println("                       (- = stderr)");
		err.println();
		err.println("Exit codes: 0 = clean (warnings allowed), 1 = failed (usage, I/O,");
		err.println("or a document the reader could not parse; for file outputs a");
		err.println("failed input means no output at all; a - output keeps whatever");
		err.println("was streamed before the failure), 2 = output written, but the");
		err.println("source material had syntax errors worth fixing.");
	}
	
	private static final class CountingSink implements TEFSink {
		private final TEFDocumentSink delegate;
		long entryCount;
		
		CountingSink(TEFDocumentSink delegate) {
			this.delegate = delegate;
		}
		
		@Override
		public void documentComment(TEFComment comment) throws IOException {
			delegate.documentComment(comment);
		}
		
		@Override
		public void documentDirective(TEFDirective directive) throws IOException {
			delegate.documentDirective(directive);
		}
		
		@Override
		public void documentHeader(TEFHeader header) throws IOException {
			delegate.documentHeader(header);
		}
		
		@Override
		public void entry(TEFEntry entry) throws IOException {
			entryCount++;
			delegate.entry(entry);
		}
	}
	
	private static final class CountingConsumer implements StatementConsumer {
		int count;
		
		@Override
		public void accept(Statement statement) {
			count++;
		}
	}
	
	private static final class UsageException extends Exception {
		private static final long serialVersionUID = 1L;
		
		UsageException(String message) {
			super(message);
		}
	}
}
