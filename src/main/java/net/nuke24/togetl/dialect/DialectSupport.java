package net.nuke24.togetl.dialect;

import java.io.IOException;

import net.nuke24.togetl.Namespaces;
import net.nuke24.togetl.etl.ImportReport;
import net.nuke24.togetl.etl.SourceDocument;
import net.nuke24.togetl.etl.SourceProvenance;
import net.nuke24.togetl.ident.Identifiers;
import net.nuke24.togetl.rdf.BlankNode;
import net.nuke24.togetl.rdf.IRI;
import net.nuke24.togetl.rdf.Literal;
import net.nuke24.togetl.rdf.Location;
import net.nuke24.togetl.rdf.Node;
import net.nuke24.togetl.rdf.Statement;
import net.nuke24.togetl.rdf.StatementConsumer;
import net.nuke24.togetl.tef.TEFComment;
import net.nuke24.togetl.tef.TEFDirective;
import net.nuke24.togetl.tef.TEFEntry;
import net.nuke24.togetl.tef.TEFHeader;
import net.nuke24.togetl.tef.TEFSpan;

/**
 * Statement helpers shared by TEF dialects.
 */
public final class DialectSupport {
	private DialectSupport() {
	}
	
	/**
	 * Handles the document-level parts of one import: metadata first, then
	 * comments and directives as they are read, then one call per entry.
	 * Subclasses supply the per-entry mapping.
	 */
	public abstract static class DocumentSession implements TEFDocumentSink {
		protected final SourceDocument source;
		protected final StatementConsumer out;
		protected final ImportReport report;
		private final String scope;
		private int commentCount;
		private int directiveCount;
		private int headerCount;
		private int entryCount;
		
		protected DocumentSession(SourceDocument source, StatementConsumer out, ImportReport report) {
			this.source = source;
			this.out = out;
			this.report = report;
			this.scope = Identifiers.documentHash(source.getDocumentIri());
		}
		
		@Override
		public final void finish(SourceProvenance provenance) throws IOException {
			emitDocumentMetadata(source, provenance, out, dialectName());
		}
		
		@Override
		public final void documentHeader(TEFHeader header) throws IOException {
			onDocumentHeader(header, headerCount++);
		}
		
		/**
		 * Hook for file-level headers: dialects consume the recognized
		 * {@code togetl:} configuration keys and report anything else
		 * (structural capture of unrelated headers is deliberately
		 * absent - the report is the fix list). The index counts
		 * file-level headers in document order.
		 */
		protected void onDocumentHeader(TEFHeader header, int index) throws IOException {
		}
		
		/** Name of the dialect producing this session, or null; recorded on the import. */
		protected String dialectName() {
			return null;
		}
		
		@Override
		public final void documentComment(TEFComment comment) throws IOException {
			emitDocumentComment(source, out, scope, commentCount++, comment);
		}
		
		@Override
		public final void documentDirective(TEFDirective directive) throws IOException {
			emitDocumentDirective(source, out, scope, directiveCount++, directive, report);
		}
		
		@Override
		public final void entry(TEFEntry entry) throws IOException {
			mapEntry(entry, entryCount++);
		}
		
		/** Maps one entry; {@code entryIndex} counts entries in document order from zero. */
		protected abstract void mapEntry(TEFEntry entry, int entryIndex) throws IOException;
	}
	
	public static void emit(
			SourceDocument source,
			StatementConsumer out,
			Location location,
			Node subject,
			IRI predicate,
			Node object
	) throws IOException {
		out.accept(new Statement(source.getDocumentImportIri(), location, subject, predicate, object));
	}
	
	public static Location locationOf(TEFSpan span) {
		return span == null ? Location.none() : span.toLocation();
	}
	
	public static void emitDocumentMetadata(
			SourceDocument source,
			SourceProvenance provenance,
			StatementConsumer out,
			String dialectName
	) throws IOException {
		IRI doc = IRI.of(source.getDocumentIri());
		IRI documentImport = IRI.of(source.getDocumentImportIri());
		Location none = Location.none();
		emit(source, out, none, doc, Namespaces.RDF_TYPE, Namespaces.TOGETL_DOCUMENT);
		emit(source, out, none, doc, Namespaces.TOGETL_SOURCE_URI, Literal.of(source.getSourceIri()));
		emit(source, out, none, doc, Namespaces.GENERAL_SHA256, Literal.of(provenance.getSha256()));
		emit(source, out, none, doc, Namespaces.GENERAL_BYTE_LENGTH,
				Literal.of(Long.toString(provenance.getByteLength()), Namespaces.XSD_INTEGER));
		// Stable file-entity identity beside the content-hash version identity.
		// Consumers group versions on the sourceFile edge.
		if (source.getSourceFileIri() != null) {
			IRI sourceFile = IRI.of(source.getSourceFileIri());
			emit(source, out, none, doc, Namespaces.TOGETL_SOURCE_FILE, sourceFile);
			emit(source, out, none, sourceFile, Namespaces.RDF_TYPE, Namespaces.TOGETL_SOURCE_FILE_TYPE);
		}
		if (source.getSourceFilename() != null) {
			emit(source, out, none, doc, Namespaces.TOGETL_SOURCE_FILENAME,
					Literal.of(source.getSourceFilename()));
		}
		emit(source, out, none, documentImport, Namespaces.RDF_TYPE, Namespaces.TOGETL_DOCUMENT_IMPORT);
		emit(source, out, none, documentImport, Namespaces.TOGETL_SOURCE_DOCUMENT, doc);
		// Direct import -> entity edge (phase 1): the blob node's
		// ->sourceFile-> entity chain stays untouched, but the import - a
		// record about the WORK, not the bytes - speaks with its own
		// predicate so consumers never type-match their way around a blob.
		if (source.getSourceFileIri() != null) {
			emit(source, out, none, documentImport, Namespaces.TOGETL_SOURCE_ENTITY,
					IRI.of(source.getSourceFileIri()));
		}
		emit(source, out, none, documentImport, Namespaces.TOGETL_FORMAT, Literal.of(source.getFormat()));
		if (dialectName != null) {
			emit(source, out, none, documentImport, Namespaces.TOGETL_DIALECT,
					IRI.of(Dialects.uri(dialectName)));
		}
		emit(source, out, none, documentImport, Namespaces.TOGETL_PARSER_VERSION,
				Literal.of(source.getParserVersion()));
		emit(source, out, none, documentImport, Namespaces.TOGETL_VOCAB_VERSION,
				Literal.of(source.getVocabVersion()));
		emit(source, out, none, documentImport, Namespaces.TOGETL_HAS_BOM,
				Literal.of(provenance.hasBom() ? "true" : "false", Namespaces.XSD_BOOLEAN));
	}
	
	/**
	 * Structured emission of a file-level header: attached to the document
	 * node like entry headers attach to entries.
	 */
	public static void emitDocumentHeader(
			SourceDocument source,
			StatementConsumer out,
			String scope,
			int index,
			TEFHeader header
	) throws IOException {
		IRI doc = IRI.of(source.getDocumentIri());
		Location location = locationOf(header.getSpan());
		BlankNode node = BlankNode.of("tef-doc-header-" + scope + "-" + index);
		emit(source, out, location, doc, Namespaces.TEF_HEADER_LINK, node);
		emit(source, out, location, node, Namespaces.RDF_TYPE, Namespaces.TEF_HEADER);
		emit(source, out, location, node, Namespaces.TEF_KEY, Literal.of(header.getKey()));
		emit(source, out, location, node, Namespaces.TEF_VALUE, Literal.of(header.getValue()));
	}
	
	public static void emitDocumentComment(
			SourceDocument source,
			StatementConsumer out,
			String scope,
			int index,
			TEFComment comment
	) throws IOException {
		IRI doc = IRI.of(source.getDocumentIri());
		Location location = locationOf(comment.getSpan());
		BlankNode node = BlankNode.of("tef-doc-comment-" + scope + "-" + index);
		emit(source, out, location, doc, Namespaces.TEF_COMMENT_LINK, node);
		emit(source, out, location, node, Namespaces.RDF_TYPE, Namespaces.TEF_COMMENT);
		emit(source, out, location, node, Namespaces.TEF_TEXT, Literal.of(comment.getText()));
	}
	
	public static void emitDocumentDirective(
			SourceDocument source,
			StatementConsumer out,
			String scope,
			int index,
			TEFDirective directive,
			ImportReport report
	) throws IOException {
		IRI doc = IRI.of(source.getDocumentIri());
		Location location = locationOf(directive.getSpan());
		BlankNode node = BlankNode.of("tef-doc-directive-" + scope + "-" + index);
		emit(source, out, location, doc, Namespaces.TEF_DIRECTIVE_LINK, node);
		emit(source, out, location, node, Namespaces.RDF_TYPE, Namespaces.TEF_DIRECTIVE);
		emit(source, out, location, node, Namespaces.TEF_NAME, Literal.of(directive.getName()));
		emit(source, out, location, node, Namespaces.TEF_VALUE, Literal.of(directive.getValue()));
		emit(source, out, location, node, Namespaces.TEF_RAW, Literal.of(directive.getRaw()));
		if (!"format".equals(directive.getName()) && !"alias".equals(directive.getName())) {
			report.unmappedDirective(directive.getName(), location);
		}
	}
}
