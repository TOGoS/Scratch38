package net.nuke24.togetl.etl;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import net.nuke24.togetl.SourcePosition;

/**
 * Aggregated report of source constructs that the selected dialect did not map
 * to domain terms.
 *
 * <p>Rows are keyed by kind, entry type, and field, and are emitted in a stable
 * order so reports can be diffed. This class owns both the write-side
 * aggregation and the on-disk TSV format; {@link #readTsv(Reader, String)}
 * parses the same format that {@link #writeTsv(Writer)} produces.</p>
 */
public final class ImportReport {
	public static final String UNMAPPED_ENTRY_TYPE = "unmapped-entry-type";
	public static final String UNMAPPED_FIELD = "unmapped-field";
	public static final String UNMAPPED_DIRECTIVE = "unmapped-directive";
	public static final String CONFLICT = "conflict";
	public static final String AS_WRITTEN_ENTRY = "as-written-entry";
	public static final String AS_WRITTEN_FIELD = "as-written-field";
	public static final String INVALID_IRI = "invalid-iri";
	public static final String EMPTY_VALUE = "empty-value";
	public static final String UNPARSED_VALUE = "unparsed-value";
	public static final String UNKNOWN_SOURCE_FILE = "unknown-source-file";
	/** urn:oid:...44848 written in a source: typo of the registered 44868
	 *  (Earthling Interactive); the importer canonicalizes and reports. */
	public static final String OID_ENTERPRISE_TYPO = "oid-enterprise-typo";
	/** reference with trailing annotation ("WSITEM-200551 (back, edges)"):
	 *  the leading token resolved, the note lives on as togetl:asWritten.
	 *  Soft by design - annotations are legitimate authoring, not defects. */
	public static final String REFERENCE_ANNOTATION = "reference-annotation";
	/** A reference phrase denoted the same thing more than once (overlapping
	 *  ranges/list members, e.g. {@code p1..3,2..4}); each denotation is
	 *  claimed once and the overlap is flagged so the source can be tidied. */
	public static final String REFERENCE_OVERLAP = "reference-overlap";
	/** Part ids with more than four digits (p15465) are all typos so far;
	 *  soft warning, not a value defect. */
	public static final String OVERLONG_PART_ID = "overlong-part-id";
	/** parse-level diagnostic from the org reader (unclosed block/drawer). */
	public static final String ORG_DIAGNOSTIC = "org-diagnostic";
	
	/** Malformed line in a TSVFileManifestV1 document. */
	public static final String MANIFEST_DIAGNOSTIC = "manifest-diagnostic";
	/** Manifest metadata prefix with no vocabulary expansion registered. */
	public static final String MANIFEST_METADATA_UNKNOWN = "manifest-metadata-unknown";
	/** Print slug carries a machine code absent from the printer registries. */
	public static final String UNKNOWN_PRINTER_CODE = "unknown-printer-code";
	/** Date given via both header qualifier and value aside. */
	public static final String ASIDE_DATE_CONFLICT = "aside-date-conflict";
	/** Registry-table row whose id cell does not fit the kind's id shape. */
	public static final String TABLE_ROW_SKIPPED = "table-row-skipped";
	
	// Kinds meaning a source *value* was malformed but parseable past, as
	// opposed to a structural parse failure (which gives up on the document)
	// or soft warnings (unmapped/legacy fields). Value defects yield exit 2;
	// warnings stay 0 (error and give-up are orthogonal).
	private static final Set<String> VALUE_DEFECT_KINDS = new HashSet<String>(Arrays.asList(
			INVALID_IRI, UNPARSED_VALUE, EMPTY_VALUE, OID_ENTERPRISE_TYPO, ORG_DIAGNOSTIC));
	
	public static final String TSV_HEADER =
			"kind\tentryType\tfield\tcount\tfirstLocation";
	/** Comment prefix introducing a source section in report TSV. */
	public static final String SECTION_PREFIX = "#source ";
	/** SECTION_PREFIX value meaning "no source attribution". */
	public static final String NO_SOURCE = "-";
	
	private final Map<String, Row> rows = new TreeMap<String, Row>();
	private String activeSource = "";
	
	/**
	 * Attributes subsequently recorded rows to this source document (used by
	 * multi-file import runs; the report then groups rows into sections
	 * introduced by '#source' comment lines).
	 */
	public void setActiveSource(String source) {
		activeSource = source == null ? "" : source;
	}
	
	/** Total occurrences of rows indicating value defects in the source. */
	public int getSyntaxErrorCount() {
		int total = 0;
		for (Row row : rows.values()) {
			if (VALUE_DEFECT_KINDS.contains(row.getKind())) {
				total += row.getCount();
			}
		}
		return total;
	}
	
	public void unmappedEntryType(String entryType, SourcePosition position) {
		record(UNMAPPED_ENTRY_TYPE, entryType, "", position);
	}
	
	public void unmappedField(String entryType, String field, SourcePosition position) {
		record(UNMAPPED_FIELD, entryType, field, position);
	}
	
	public void unmappedDirective(String name, SourcePosition position) {
		record(UNMAPPED_DIRECTIVE, "", name, position);
	}
	
	public void conflict(String entryType, String field, SourcePosition position) {
		record(CONFLICT, entryType, field, position);
	}
	
	public void record(String kind, String entryType, String field, SourcePosition position) {
		// The source prefix keeps multi-file runs from merging counts across
		// documents (and keeps each document's rows contiguous in the sections
		// written by writeTsv).
		String key = activeSource + '\u0001' + kind + '\u0000' + entryType + '\u0000' + field;
		Row row = rows.get(key);
		if (row == null) {
			rows.put(key, new Row(
					kind,
					entryType,
					field,
					1,
					position == null ? SourcePosition.none() : position,
					activeSource));
		} else {
			row.count++;
		}
	}
	
	public List<Row> getRows() {
		return Collections.unmodifiableList(new ArrayList<Row>(rows.values()));
	}
	
	public int getRowCount() {
		return rows.size();
	}
	
	public int getOccurrenceCount() {
		int total = 0;
		for (Row row : rows.values()) {
			total += row.count;
		}
		return total;
	}
	
	public void writeTsv(Writer out) throws IOException {
		out.write(TSV_HEADER);
		out.write('\n');
		boolean anySource = false;
		for (Row row : rows.values()) {
			if (!row.source.isEmpty()) {
				anySource = true;
				break;
			}
		}
		String lastSource = null;
		for (Row row : rows.values()) {
			if (anySource && !row.source.equals(lastSource)) {
				out.write(SECTION_PREFIX);
				out.write(clean(row.source.isEmpty() ? NO_SOURCE : row.source));
				out.write('\n');
				lastSource = row.source;
			}
			out.write(clean(row.kind));
			out.write('\t');
			out.write(clean(row.entryType));
			out.write('\t');
			out.write(clean(row.field));
			out.write('\t');
			out.write(Integer.toString(row.count));
			out.write('\t');
			out.write(row.firstPosition.toString());
			out.write('\n');
		}
	}
	
	/**
	 * Parses a report TSV.
	 *
	 * <p>Header detection is structural: only a line exactly equal to
	 * {@link #TSV_HEADER} is skipped, so a data row whose kind happens to be
	 * {@code kind} is still read.</p>
	 *
	 * @param sourceName report file name, used in error messages; may be null.
	 */
	public static List<Row> readTsv(Reader in, String sourceName)
			throws IOException, ReportParseException {
		BufferedReader reader = in instanceof BufferedReader
				? (BufferedReader) in
				: new BufferedReader(in);
		List<Row> rows = new ArrayList<Row>();
		int lineNumber = 0;
		String currentSource = "";
		String line;
		while ((line = reader.readLine()) != null) {
			lineNumber++;
			if (line.trim().isEmpty() || TSV_HEADER.equals(line)) {
				continue;
			}
			if (line.startsWith("#")) {
				if (line.startsWith(SECTION_PREFIX)) {
					String marker = line.substring(SECTION_PREFIX.length()).trim();
					currentSource = NO_SOURCE.equals(marker) ? "" : marker;
				}
				continue;
			}
			String[] columns = line.split("\t", -1);
			if (columns.length != 5) {
				throw new ReportParseException(
						sourceName,
						lineNumber,
						"expected 5 report columns, got " + columns.length);
			}
			int count;
			try {
				count = Integer.parseInt(columns[3]);
			} catch (NumberFormatException e) {
				throw new ReportParseException(
						sourceName,
						lineNumber,
						"invalid report count: " + columns[3]);
			}
			SourcePosition position;
			try {
				position = SourcePosition.parse(columns[4]);
			} catch (IllegalArgumentException e) {
				throw new ReportParseException(
						sourceName,
						lineNumber,
						"invalid report position: " + columns[4]);
			}
			try {
				rows.add(new Row(columns[0], columns[1], columns[2], count, position, currentSource));
			} catch (IllegalArgumentException e) {
				throw new ReportParseException(sourceName, lineNumber, e.getMessage());
			}
		}
		return rows;
	}
	
	private static String clean(String value) {
		return value.replace('\t', ' ').replace('\r', ' ').replace('\n', ' ');
	}
	
	/**
	 * One report row. Counts are mutated only by {@link ImportReport#record};
	 * callers outside this class cannot change a row.
	 */
	public static final class Row {
		private final String kind;
		private final String entryType;
		private final String field;
		private final SourcePosition firstPosition;
		private final String source;
		private int count;
		
		public Row(
				String kind,
				String entryType,
				String field,
				int count,
				SourcePosition firstPosition
		) {
			this(kind, entryType, field, count, firstPosition, "");
		}
		
		public Row(
				String kind,
				String entryType,
				String field,
				int count,
				SourcePosition firstPosition,
				String source
		) {
			if (kind == null || kind.isEmpty()) {
				throw new IllegalArgumentException("Report row kind must not be empty");
			}
			if (count < 1) {
				throw new IllegalArgumentException("Report row count must be >= 1");
			}
			this.kind = kind;
			this.entryType = entryType == null ? "" : entryType;
			this.field = field == null ? "" : field;
			this.count = count;
			this.firstPosition = firstPosition == null ? SourcePosition.none() : firstPosition;
			this.source = source == null ? "" : source;
		}
		
		public String getKind() {
			return kind;
		}
		
		public String getEntryType() {
			return entryType;
		}
		
		/** Source document import this row was recorded against ("" if none). */
		public String getSource() {
			return source;
		}
		
		public String getField() {
			return field;
		}
		
		public int getCount() {
			return count;
		}
		
		public SourcePosition getFirstPosition() {
			return firstPosition;
		}
	}
}
