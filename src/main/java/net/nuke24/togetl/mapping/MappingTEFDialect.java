package net.nuke24.togetl.mapping;

import java.io.IOException;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import net.nuke24.togetl.Namespaces;
import net.nuke24.togetl.dialect.DialectSupport;
import net.nuke24.togetl.dialect.Dialects;
import net.nuke24.togetl.dialect.TEFDocumentSink;
import net.nuke24.togetl.dialect.TEFDialect;
import net.nuke24.togetl.etl.ImportReport;
import net.nuke24.togetl.etl.DocumentImport;
import net.nuke24.togetl.ident.Identifiers;
import net.nuke24.togetl.rdf.IRI;
import net.nuke24.togetl.rdf.Statement;
import net.nuke24.togetl.rdf.Literal;
import net.nuke24.togetl.SourcePosition;
import net.nuke24.togetl.rdf.Node;
import net.nuke24.togetl.rdf.StatementConsumer;
import net.nuke24.togetl.tef.TEFEntry;
import net.nuke24.togetl.tef.TEFHeader;

/**
 * Maps TEF entries through a declarative mapping table.
 *
 * <p>This dialect emits mapped domain statements plus provenance metadata.
 * Unmapped entry types and fields contribute report rows, never statements:
 * structural TEF capture has no dialect (the mapped interpretation is the
 * point; the report names whatever it skips).</p>
 */
public final class MappingTEFDialect implements TEFDialect {
	// A TEF entry's `tef:content-type` header declares the MIME type of
	// the entry's lexical content (the body after the headers). Mapped dialects
	// translate it into the media type of the content literal's data: URI (which
	// natively carries one), instead of stating anything about the domain subject.
	// The header is consumed here; mapping tables should not map it.
	static final String CONTENT_TYPE_HEADER = "tef:content-type";
	
	private final String name;
	private final MappingTable table;
	
	public MappingTEFDialect(String name, MappingTable table) {
		if (name == null || name.isEmpty()) {
			throw new IllegalArgumentException("Dialect name must not be empty");
		}
		if (table == null) {
			throw new IllegalArgumentException("Mapping table must not be null");
		}
		this.name = name;
		this.table = table;
	}
	
	public MappingTable getTable() {
		return table;
	}
	
	@Override
	public String getName() {
		return name;
	}
	
	@Override
	public TEFDocumentSink begin(
		DocumentImport source,
		StatementConsumer out,
		ImportReport report
	) throws IOException {
		// Mapped dialects describe the document's claims as a SET: an
		// identical triple emitted twice by one document (e.g. the same
		// slicer profile listed in both the Print-conf and Filmt-conf
		// columns of one config row) is one statement. Positions of every
		// occurrence is not kept; cardinality reporting is upstream of this
		// filter and unaffected.
		final java.util.Set<String> seen = new java.util.HashSet<String>();
		StatementConsumer dedup = new StatementConsumer() {
			@Override
			public void accept(Statement statement) throws IOException {
				String key = statement.getSubject() + "\0"
						+ statement.getPredicate() + "\0"
						+ statement.getObject();
				if (seen.add(key)) {
					out.accept(statement);
				}
			}
		};
		return new Session(source, dedup, report);
	}
	
	private final class Session extends DialectSupport.DocumentSession {
		private final String documentIri;
		private final String documentHash;
		private final ConflictTracker conflicts = new ConflictTracker();
		private final CardinalityEmitter emitter = new CardinalityEmitter(out, report, conflicts);
		
		Session(DocumentImport source, StatementConsumer out, ImportReport report) {
			super(source, out, report);
			this.documentIri = source.getDocumentIri();
			this.documentHash = Identifiers.documentHash(documentIri);
		}
		
		@Override
		protected String dialectName() {
			return name;
		}
		
		@Override
		protected void onDocumentHeader(TEFHeader header, int index) throws IOException {
			// The two config keys are consumed by the import command's
			// pre-scan (keys homed in Dialects). Anything else
			// starting with "togetl:" is likely a typo of one of them and
			// must not vanish silently.
			String key = header.getKey();
			if (Dialects.FILE_ID_TEF_HEADER.equals(key) || Dialects.SOURCE_DIALECT_TEF_HEADER.equals(key)) {
				return;
			}
			report.record(
					ImportReport.UNMAPPED_FIELD,
					"",
					key,
					DialectSupport.positionOf(header.getSpan()));
		}
		
		/** Last URI segment of the stable source-file entity, for
		 * file-local staging names (anchor:...); null when unresolved. */
		private String sourceFileScopeName() {
			String iri = source.getSourceFileIri();
			if (iri == null || iri.isEmpty()) {
				return null;
			}
			int colon = iri.lastIndexOf(':');
			return colon >= 0 && colon + 1 < iri.length() ? iri.substring(colon + 1) : iri;
		}
		
		@Override
		protected void mapEntry(TEFEntry entry, int entryIndex) throws IOException {
			EntryRule entryRule = table.entryRule(entry.getType());
			if (entryRule != null && entryRule.isSkip()) {
				// Deliberately-ignored editing scaffolding (e.g. =available-ids):
				// emit nothing, report nothing.
				return;
			}
			String subjectText =
				entryRule == null ? null :
				entryRule.buildSubject(
					entry, documentIri, documentHash, entryIndex,
					sourceFileScopeName()
			        );
					
			if (subjectText == null) {
				SourcePosition position = DialectSupport.positionOf(entry.getSpan());
				if (!entry.getType().isEmpty()) {
					report.unmappedEntryType(entry.getType(), position);
				}
				for (int headerIndex = 0; headerIndex < entry.getHeaders().size(); headerIndex++) {
					TEFHeader header = entry.getHeaders().get(headerIndex);
					report.unmappedField(
							entry.getType(), header.getKey(), DialectSupport.positionOf(header.getSpan()));
				}
				return;
			}
			
			IRI subject = IRI.of(subjectText);
			SourcePosition entryPosition = DialectSupport.positionOf(entry.getSpan());
			
			if (entry.getDeclaredSubjectType() != null) {
				// Declared by the producing bridge (validated there); the
				// entry row's type is a guess, and declared beats guessed.
				DialectSupport.emit(source, out, entryPosition, subject,
						Namespaces.RDF_TYPE, IRI.of(entry.getDeclaredSubjectType()));
			} else if (entryRule.getTypeIri() != null) {
				DialectSupport.emit(source, out, entryPosition, subject,
						Namespaces.RDF_TYPE, IRI.of(entryRule.getTypeIri()));
			}
			if (entryRule.getAsWritten() != null) {
				report.record(ImportReport.AS_WRITTEN_ENTRY, entry.getType(), "", entryPosition);
				DialectSupport.emit(source, out, entryPosition, subject,
						Namespaces.TOGETL_AS_WRITTEN, Literal.of(entryRule.getAsWritten()));
			}
			
			// Inline-title idiom (EntryRule.splitInlineTitle): only when the
			// id actually needed the split, the rule used ${fullUri}, and no
			// explicit title: header exists.
			String rawValue = entry.getValue() == null ? "" : entry.getValue().trim();
			if (entryRule.getSubjectTemplate().contains("${fullUri}") && !rawValue.isEmpty()) {
				String[] inline = EntryRule.splitInlineTitle(rawValue);
				if (inline != null && !resolvesAsReference(rawValue) && resolvesAsReference(inline[0])
						&& !hasHeader(entry, "title")) {
					DialectSupport.emit(source, out, entryPosition, subject,
							IRI.of(Namespaces.DCTERMS_NS + "title"), Literal.of(inline[1]));
				}
			}
			
			if (!entry.getContent().isEmpty()) {
				// object-ish entries describe; text artifacts comment
				IRI contentPredicate = entryRule != null && entryRule.getContentPredicate() != null
						? IRI.of(entryRule.getContentPredicate())
						: Namespaces.RDFS_COMMENT;
				conflicts.emit(source, out, report, subject, contentPredicate,
						Literal.of(entry.getContent(), null, bodyContentType(entry, report)), "1",
						entry.getType(), "content", entryPosition);
			}
			
			for (int headerIndex = 0; headerIndex < entry.getHeaders().size(); headerIndex++) {
				TEFHeader header = entry.getHeaders().get(headerIndex);
				if (CONTENT_TYPE_HEADER.equals(header.getKey())) {
					// Consumed as the body's data: URI media type.
					continue;
				}
				FieldRule fieldRule = table.fieldRule(entry.getType(), header.getKey());
				SourcePosition position = DialectSupport.positionOf(header.getSpan());
				if (fieldRule == null) {
					report.unmappedField(entry.getType(), header.getKey(), position);
					continue;
				}
				if (fieldRule.getAsWritten() != null) {
					report.record(ImportReport.AS_WRITTEN_FIELD, entry.getType(), header.getKey(), position);
					DialectSupport.emit(source, out, position, subject,
							Namespaces.TOGETL_AS_WRITTEN, Literal.of(fieldRule.getAsWritten()));
				}
				ValueParser parser = ValueParsers.byName(fieldRule.getValueParser());
				ValueParserContext context = new ValueParserContext(
						source,
						entry.getType(),
						entryIndex,
						subject,
						fieldRule,
						header,
						headerIndex,
						out,
						report,
						emitter);
				parser.parse(context);
			}
		}
		
		/**
		 * The declared MIME type of this entry's body content, or
		 * null when the entry has no valid {@code tef:content-type} header.
		 * Invalid values are reported; differing values are a conflict, with the
		 * first valid value winning rather than the last.
		 */
		private String bodyContentType(TEFEntry entry, ImportReport report) {
			String found = null;
			for (TEFHeader header : entry.getHeaders()) {
				if (!CONTENT_TYPE_HEADER.equals(header.getKey())) {
					continue;
				}
				SourcePosition position = DialectSupport.positionOf(header.getSpan());
				String candidate = Literal.normalizeMediaType(header.getValue());
				if (candidate == null) {
					report.record(
							ImportReport.UNPARSED_VALUE, entry.getType(), CONTENT_TYPE_HEADER, position);
					continue;
				}
				if (found == null) {
					found = candidate;
				} else if (!found.equals(candidate)) {
					report.conflict(entry.getType(), CONTENT_TYPE_HEADER, position);
				}
			}
			return found;
		}
	}
	
	/**
	 * Tracks which values have already been emitted for a subject/predicate
	 * pair so that functional fields can report conflicts without losing data.
	 */
	private static final class ConflictTracker {
		private final Map<String, Set<String>> seen = new HashMap<String, Set<String>>();
		
		void emit(
				DocumentImport source,
				StatementConsumer out,
				ImportReport report,
				IRI subject,
				IRI predicate,
				Node object,
				String cardinality,
				String entryType,
				String field,
				SourcePosition position
		) throws IOException {
			if ("*".equals(cardinality)) {
				DialectSupport.emit(source, out, position, subject, predicate, object);
				return;
			}
			String key = subject.toString() + '\u0000' + predicate.toString();
			Set<String> objects = seen.get(key);
			if (objects == null) {
				objects = new LinkedHashSet<String>();
				seen.put(key, objects);
			}
			String canonical = object.toString();
			if (objects.contains(canonical)) {
				return;
			}
			if (!objects.isEmpty()) {
				report.conflict(entryType, field, position);
			}
			objects.add(canonical);
			DialectSupport.emit(source, out, position, subject, predicate, object);
		}
	}
	
	private static final class CardinalityEmitter implements ValueEmitter {
		private final StatementConsumer out;
		private final ImportReport report;
		private final ConflictTracker conflicts;
		
		CardinalityEmitter(StatementConsumer out, ImportReport report, ConflictTracker conflicts) {
			this.out = out;
			this.report = report;
			this.conflicts = conflicts;
		}
		
		@Override
		public void emit(ValueParserContext context, Node object) throws IOException {
			conflicts.emit(
					context.getSource(),
					out,
					report,
					context.getSubject(),
					IRI.of(context.getRule().getPredicate()),
					object,
					context.getRule().getCardinality(),
					context.getEntryType(),
					context.getRule().getHeader(),
					context.getPosition());
			// (parent= dual-emission retired 2026-12-10: broader predicates
			// live only as rdfs:subPropertyOf headers in vocab/domain.tef.)
		}
	}
	private static boolean resolvesAsReference(String value) {
		if (ValueParsers.isAcceptableIri(value)) {
			return true;
		}
		try {
			Identifiers.shortNameToUri(value);
			return true;
		} catch (IllegalArgumentException notAReference) {
			return false;
		}
	}
	
	private static boolean hasHeader(TEFEntry entry, String key) {
		for (TEFHeader header : entry.getHeaders()) {
			if (key.equals(header.getKey())) {
				return true;
			}
		}
		return false;
	}
	
}
