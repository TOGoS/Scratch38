package net.nuke24.togetl.mapping;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import net.nuke24.togetl.dialect.DialectSupport;
import net.nuke24.togetl.dialect.Dialects;
import net.nuke24.togetl.dialect.TEFDocumentSink;
import net.nuke24.togetl.dialect.TEFDialect;
import net.nuke24.togetl.etl.ImportReport;
import net.nuke24.togetl.etl.DocumentImport;
import net.nuke24.togetl.rdf.Literal;
import net.nuke24.togetl.rdf.StatementConsumer;
import net.nuke24.togetl.SourcePosition;
import net.nuke24.togetl.tef.TEFEntry;
import net.nuke24.togetl.tef.TEFHeader;

/**
 * The TEF front end of {@link MappingEngine}: forwards parsed entries as
 * mapped IR records and owns TEF-syntax document context - the
 * {@code tef:content-type} header, file-level {@code togetl:} configuration
 * keys, comments and directives.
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
	private final MappingEngine engine;
	
	public MappingTEFDialect(String name, MappingTable table) {
		this.name = name;
		this.engine = new MappingEngine(name, table);
	}
	
	public MappingTable getTable() {
		return engine.getTable();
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
		final MappingEngine.Session document = engine.begin(source, out, report);
		return new Session(source, document, report);
	}
	
	private final class Session extends DialectSupport.DocumentSession {
		private final MappingEngine.Session document;
		
		Session(
			DocumentImport source,
			MappingEngine.Session document,
			ImportReport report
		) {
			// The engine's dedup filter is shared: document-level statements
			// and mapped entries collapse as one set.
			super(source, document.getStatementConsumer(), report);
			this.document = document;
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
		
		@Override
		protected void mapEntry(TEFEntry entry, int entryIndex) throws IOException {
			List<MappedField> fields = new ArrayList<MappedField>();
			for (TEFHeader header : entry.getHeaders()) {
				if (CONTENT_TYPE_HEADER.equals(header.getKey())) {
					continue; // consumed as the body's media type
				}
				fields.add(new MappedField(
					header.getKey(), header.getValue(),
					DialectSupport.positionOf(header.getSpan())));
			}
			document.mapEntry(new MappedEntry(
				entry.getType(),
				entry.getValue(),
				DialectSupport.positionOf(entry.getSpan()),
				fields,
				entry.getContent(),
				bodyContentType(entry, report),
				null));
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
}
