package net.nuke24.togetl.mapping;

import java.io.IOException;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.nuke24.togetl.Namespaces;
import net.nuke24.togetl.dialect.DialectSupport;
import net.nuke24.togetl.etl.DocumentImport;
import net.nuke24.togetl.etl.ImportReport;
import net.nuke24.togetl.ident.Identifiers;
import net.nuke24.togetl.rdf.IRI;
import net.nuke24.togetl.rdf.Literal;
import net.nuke24.togetl.rdf.Node;
import net.nuke24.togetl.rdf.Statement;
import net.nuke24.togetl.rdf.StatementConsumer;
import net.nuke24.togetl.SourcePosition;

/**
 * The shared interpretation of a mapping table: turns {@link MappedEntry}
 * records into statements through the table's entry and field rules. Format
 * dialects sit in front of it - {@link MappingTEFDialect} converts parsed TEF
 * entries, org and manifest bridges build mapped entries from their own
 * structures - so mapping semantics live once, independent of any source
 * syntax.
 */
public final class MappingEngine {
	private final String name;
	private final MappingTable table;
	
	public MappingEngine(String name, MappingTable table) {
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
	
	/**
	 * Opens one document's mapping. The returned Document owns the dedup
	 * filter mapped output passes through; front ends emitting their own
	 * document-level statements should route them through
	 * {@link Document#statements()} to share it.
	 */
	public Document start(DocumentImport source, StatementConsumer out, ImportReport report) {
		// Mapped dialects describe the document's claims as a SET: an
		// identical triple emitted twice by one document (e.g. the same
		// slicer profile listed in both the Print-conf and Filmt-conf
		// columns of one config row) is one statement. Positions of every
		// occurrence is not kept; cardinality reporting is upstream of this
		// filter and unaffected.
		final Set<String> seen = new java.util.HashSet<String>();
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
		return new Document(source, dedup, report);
	}
	
	public final class Document {
		private final DocumentImport source;
		private final StatementConsumer out;
		private final ImportReport report;
		private final String documentIri;
		private final String documentHash;
		private final ConflictTracker conflicts;
		private final CardinalityEmitter emitter;
		private int entryCount;
		
		private Document(DocumentImport source, StatementConsumer out, ImportReport report) {
			this.source = source;
			this.out = out;
			this.report = report;
			this.documentIri = source.getDocumentIri();
			this.documentHash = Identifiers.documentHash(documentIri);
			this.conflicts = new ConflictTracker();
			this.emitter = new CardinalityEmitter(out, report, conflicts);
		}
		
		public StatementConsumer statements() {
			return out;
		}
		
		public void mappedEntry(MappedEntry entry) throws IOException {
			mapEntry(entry, entryCount++);
		}
		
		/** Writes the import's document metadata edges; front ends that own
		 *  their document lifecycle (TEF's session) must not call it twice. */
		public void finish() throws IOException {
			DialectSupport.emitDocumentMetadata(source, out, name);
		}
		
		private void mapEntry(MappedEntry entry, int entryIndex) throws IOException {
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
				SourcePosition position = entry.getPosition();
				if (!entry.getType().isEmpty()) {
					report.unmappedEntryType(entry.getType(), position);
				}
				for (MappedField field : entry.getFields()) {
					report.unmappedField(entry.getType(), field.getKey(), field.getPosition());
				}
				return;
			}
			
			IRI subject = IRI.of(subjectText);
			SourcePosition entryPosition = entry.getPosition();
			
			if (entry.getDeclaredSubjectType() != null) {
				// Declared by the producing dialect (validated there); the
				// entry rule's type is a guess, and declared beats guessed.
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
			// explicit title field exists.
			String rawValue = entry.getValue() == null ? "" : entry.getValue().trim();
			if (entryRule.getSubjectTemplate().contains("${fullUri}") && !rawValue.isEmpty()) {
				String[] inline = EntryRule.splitInlineTitle(rawValue);
				if (inline != null && !resolvesAsReference(rawValue) && resolvesAsReference(inline[0])
					&& !hasField(entry, "title")) {
					DialectSupport.emit(source, out, entryPosition, subject,
						IRI.of(Namespaces.DCTERMS_NS + "title"), Literal.of(inline[1]));
				}
			}
			
			if (!entry.getContent().isEmpty()) {
				// object-ish entries describe; text artifacts comment
				IRI contentPredicate = entryRule.getContentPredicate() != null
					? IRI.of(entryRule.getContentPredicate())
					: Namespaces.RDFS_COMMENT;
				conflicts.emit(source, out, report, subject, contentPredicate,
					Literal.of(entry.getContent(), null, entry.getContentMediaType()), "1",
					entry.getType(), "content", entryPosition);
			}
			
			List<MappedField> fields = entry.getFields();
			for (int fieldIndex = 0; fieldIndex < fields.size(); fieldIndex++) {
				MappedField field = fields.get(fieldIndex);
				FieldRule fieldRule = table.fieldRule(entry.getType(), field.getKey());
				SourcePosition position = field.getPosition();
				if (fieldRule == null) {
					report.unmappedField(entry.getType(), field.getKey(), position);
					continue;
				}
				if (fieldRule.getAsWritten() != null) {
					report.record(ImportReport.AS_WRITTEN_FIELD, entry.getType(), field.getKey(), position);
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
					field,
					fieldIndex,
					out,
					report,
					emitter);
				parser.parse(context);
			}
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
	
	private static boolean hasField(MappedEntry entry, String key) {
		for (MappedField field : entry.getFields()) {
			if (key.equals(field.getKey())) {
				return true;
			}
		}
		return false;
	}
}
