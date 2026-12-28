package net.nuke24.togetl.dialect;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import net.nuke24.togetl.etl.ImportReport;
import net.nuke24.togetl.SourcePosition;
import net.nuke24.togetl.etl.DocumentImport;
import net.nuke24.togetl.ident.Identifiers;
import net.nuke24.togetl.mapping.MappingTable;
import net.nuke24.togetl.mapping.MappedEntry;
import net.nuke24.togetl.mapping.MappedField;
import net.nuke24.togetl.mapping.MappingEngine;
import net.nuke24.togetl.mapping.ValueParsers;
import net.nuke24.togetl.Namespaces;
import net.nuke24.togetl.org.OrgDirective;
import net.nuke24.togetl.org.OrgDocument;
import net.nuke24.togetl.org.OrgHeading;
import net.nuke24.togetl.org.OrgPlanning;
import net.nuke24.togetl.org.OrgProperty;
import net.nuke24.togetl.org.OrgTable;
import net.nuke24.togetl.org.OrgTableRow;
import net.nuke24.togetl.org.OrgTimestamp;
import net.nuke24.togetl.rdf.StatementConsumer;
import net.nuke24.togetl.togetltsv.AliasTable;

/**
 * Org mapping dialect: classifies headings into mapped entries and hands
 * them to the shared {@link MappingEngine}, which applies the same table
 * rules, value parsers, and conflict tracking as for TEF sources.
 *
 * <p>Identity, per the file's own
 * {@code tag:nuke24.net,2026-11:togetl:sources:3DPrintingLog} convention
 * (#2026-12-03-3pl-drawer-usage):</p>
 *
 * <ul>
 * <li>print-slug CUSTOM_ID ({@code 2024-09-28T19:52-KM} or basic
 * {@code 20240928T1952-KM}) -> {@code print}, subject via ${printsIri};</li>
 *
 * <li>other registry-shaped CUSTOM_ID -> that id kind's entryType
 * (item, task, m4909t, ...); a dated CUSTOM_ID -> {@code note};
 * any other id -> {@code anchor};</li>
 *
 * <li>no CUSTOM_ID but a keyword or drawer -> {@code anchor} staged
 * under its title; pure section headings are counted and reported once
 * as {@code heading-without-id}.</li>
 * </ul>
 *
 * <p>Type, strongest signal first: an explicit {@code :SUBJECT_TYPE:}
 * property; else the file's {@code #+TOGETL-TODO-SUBJECT-TYPE} class,
 * applied to keyword-statused headings; else the entry row's guess.</p>
 *
 * <p>Drawer :KEY: properties arrive as fields unchanged, except the
 * consumed CUSTOM_ID and SUBJECT_TYPE; the state word is a status claim,
 * qualified by :CLOSED: when the heading logs one else the document's
 * time scope; section bodies become entry content typed {@code text/org}.</p>
 */
public final class MappingOrgDialect implements OrgDialect {
	private static final Pattern ORG_LINK_CELL =
		Pattern.compile("^\\[\\[#?([^\\]][^\\]]*)\\]\\[([^\\]]*)\\]\\]$");
	private static final AliasTable DEFAULT_ALIASES = Namespaces.newAliasTable();
	
	private final String name;
	private final MappingTable table;
	
	public MappingOrgDialect(String name, MappingTable table) {
		this.name = name;
		this.table = table;
	}
	
	@Override
	public String getName() {
		return name;
	}
	
	@Override
	public long map(
		OrgDocument document,
		DocumentImport source,
		StatementConsumer out,
		ImportReport report
	) throws IOException {
		MappingEngine engine = new MappingEngine(name, table);
		MappingEngine.Session engineDoc = engine.begin(source, out, report);
		// Identifiability: a mapped org file must say who it is,
		// by #+TOGETL-* keyword or by a date readable from title/filename.
		// Without either, statuses could only be minted as timeless "now"
		// claims from an unknown snapshot - refuse instead.
		String scopeDate = documentTimeScope(document);
		if (scopeDate.isEmpty() && !declaresTogetlIdentity(document)) {
			throw new IllegalArgumentException(
				"unidentifiable org document: no #+TOGETL- keyword and no"
				+ " date found in #+TITLE");
		}
		reportUnknownTogetlDirectives(document, report);
		java.util.Set<String> printerCodes = collectPrinterCodes(document);
		int mapped = mapHeadings(document, engineDoc, report, printerCodes, scopeDate,
			fileSubjectType(document, report));
		int registryRows = mapRegistryTables(document, engineDoc, report, printerCodes);
		engineDoc.finish();
		return mapped + registryRows;
	}
	
	/**
	 * Time scope of the whole document: the first date-like run in the
	 * #+TITLE keyword, at whatever precision it was written. A filename is
	 * where bytes were parked, not part of the document, so it never
	 * informs interpretation (identity resolution may consult it; scope
	 * may not).
	 */
	private static String documentTimeScope(OrgDocument document) {
		for (OrgDirective d : document.getDirectives()) {
			if ("TITLE".equalsIgnoreCase(d.getName())) {
				Identifiers.DatedSlug slug = Identifiers.findDatedSlug(d.getValue());
				return slug == null ? "" : slug.toIso8601String();
			}
		}
		return "";
	}
	
	private static boolean declaresTogetlIdentity(OrgDocument document) {
		for (OrgDirective d : document.getDirectives()) {
			String name = d.getName().toUpperCase(java.util.Locale.ROOT);
			if ("TOGETL-FILE-ID".equals(name) || "TOGETL-SOURCE-DIALECT".equals(name)) {
				return true;
			}
		}
		return false;
	}
	
	/**
	 * The file's declared class for keyword-statused headings, validated
	 * once: malformed values report invalid-iri at their directive's line,
	 * and differing duplicates report conflict (first valid value wins).
	 */
	private static String fileSubjectType(OrgDocument document, ImportReport report) {
		String found = null;
		for (OrgDirective d : document.getDirectives()) {
			if (!"TOGETL-TODO-SUBJECT-TYPE".equalsIgnoreCase(d.getName())) {
				continue;
			}
			SourcePosition position = SourcePosition.atOffset(d.getLineIndex(), d.getColumnIndex());
			String candidate = declaredTypeIri(d.getValue(), "", "TOGETL-TODO-SUBJECT-TYPE",
				position, report);
			if (candidate == null) {
				continue;
			}
			if (found == null) {
				found = candidate;
			} else if (!found.equals(candidate)) {
				report.conflict("", "TOGETL-TODO-SUBJECT-TYPE", position);
			}
		}
		return found;
	}
	
	/** Known TOGETL- directives; unknown names report so typos don't vanish silently. */
	private static void reportUnknownTogetlDirectives(OrgDocument document, ImportReport report) {
		for (OrgDirective d : document.getDirectives()) {
			String name = d.getName().toUpperCase(java.util.Locale.ROOT);
			if (!name.startsWith("TOGETL-")) {
				continue;
			}
			if (!"TOGETL-FILE-ID".equals(name) && !"TOGETL-SOURCE-DIALECT".equals(name)
				&& !"TOGETL-TODO-SUBJECT-TYPE".equals(name)) {
				report.record(ImportReport.UNMAPPED_FIELD, "", d.getName(),
					SourcePosition.atOffset(d.getLineIndex(), d.getColumnIndex()));
			}
		}
	}
	
	/** The heading's :CLOSED: planning timestamp as a validated ISO date(/time),
	 *  or "" when absent or unparseable (reporting unparsed-value in the latter case). */
	private static String closedStatusDate(OrgHeading heading, String entryType, ImportReport report) {
		for (OrgPlanning planning : heading.getPlanning()) {
			if ("CLOSED".equalsIgnoreCase(planning.getKeyword())) {
				OrgTimestamp ts = planning.getTimestamp();
				Identifiers.DatedSlug slug = Identifiers.parseDate(ts.getText());
				if (slug == null || ValueParsers.parseTemporalLiteral(ts.getText()) == null) {
					report.record(ImportReport.UNPARSED_VALUE, entryType, "CLOSED",
						SourcePosition.atOffset(ts.getLineIndex(), ts.getColumnIndex()));
					return "";
				}
				return slug.toIso8601String();
			}
		}
		return "";
	}
	
	/**
	 * The declaration as an emit-ready IRI (alias-expanded, so drawer values
	 * speak the same CURIE language as other claim values), or null when
	 * absent; a malformed declaration reports invalid-iri at its own line
	 * and yields to the next signal.
	 */
	private static String declaredTypeIri(String raw, String entryType, String field,
		SourcePosition position, ImportReport report) {
		if (raw == null || raw.trim().isEmpty()) {
			return null;
		}
		String expanded = DEFAULT_ALIASES.expand(raw.trim());
		if (!ValueParsers.isAcceptableIri(expanded)) {
			report.record(ImportReport.INVALID_IRI, entryType, field, position);
			return null;
		}
		return expanded;
	}
	
	private int mapHeadings(
		OrgDocument document,
		MappingEngine.Session engineDoc,
		ImportReport report,
		java.util.Set<String> printerCodes,
		String scopeDate,
		String todoSubjectType
	) throws IOException {
		int withoutId = 0;
		for (OrgHeading heading : document.getHeadings()) {
			String customId = heading.getCustomId();
			String entryType;
			String printerCode;
			String idKind;
			if( customId != null && (printerCode = Identifiers.extractPrinterCodeFromSlug(customId)) != null ) {
				entryType = "print";
				if( !printerCodes.isEmpty() && !printerCodes.contains(printerCode) ) {
					// print slug references a machine that
					// the printer_N registry tables do not know:
					// someone should fix the docs (or the table).
					report.record(
						ImportReport.UNKNOWN_PRINTER_CODE, "print", printerCode,
						SourcePosition.atOffset(heading.getLineIndex(), 0)
					);
				}
			} else if (customId != null && (idKind = Identifiers.idKind(customId)) != null) {
				// A CUSTOM_ID shaped like a known registry id
				// is not an anchor - the heading is ABOUT that entity, and its
				// drawer properties attach to it directly (like print slugs).
				if ("gcode".equals(idKind)) {
					entryType = "slicing"; // shares the table-slicing entries
				} else if ("slicer-config".equals(idKind)) {
					entryType = "slicer_config";
				} else if ("wsregistry".equals(idKind)) {
					entryType = "item";
				} else {
					entryType = idKind; // item, batch, task, part
				}
			} else if (customId != null && Identifiers.parseDatedSlug(customId) != null) {
				entryType = "note";
			} else if (customId != null) {
				entryType = "anchor";
			} else if (heading.getTodoKeyword() != null || !heading.getProperties().isEmpty()) {
				// An id-less heading that CARRIES something
				// (state word or drawer) is still an entity - file-local
				// staging slug from its title. Pure section headings stay
				// skipped.
				entryType = "anchor";
				customId = heading.getTitle();
				if (customId == null || customId.isEmpty()) {
					withoutId++;
					continue;
				}
			} else {
				withoutId++;
				continue;
			}
			List<MappedField> fields = new ArrayList<MappedField>();
			String declaredType = null;
			for (OrgProperty property : heading.getProperties()) {
				if ("CUSTOM_ID".equalsIgnoreCase(property.getKey())) {
					continue; // consumed as entry identity
				}
				SourcePosition propertyPosition = SourcePosition.atOffset(
					property.getLineIndex(), property.getColumnIndex());
				if ("SUBJECT_TYPE".equalsIgnoreCase(property.getKey())) {
					String candidate = declaredTypeIri(property.getValue(), entryType,
						"SUBJECT_TYPE", propertyPosition, report);
					if (candidate != null) {
						if (declaredType == null) {
							declaredType = candidate;
						} else if (!declaredType.equals(candidate)) {
							report.conflict(entryType, "SUBJECT_TYPE", propertyPosition);
						}
					}
					continue; // consumed as the type claim below
				}
				fields.add(new MappedField(property.getKey(), property.getValue(), propertyPosition));
			}
			// Priority per the class doc: the heading's own declaration; an
			// invalid one reports and falls through to the file's (pre-validated).
			if (declaredType == null && heading.getTodoKeyword() != null) {
				declaredType = todoSubjectType;
			}
			// Flat org->RDF sourcing: the heading's state word IS a status
			// claim (no synthetic-header framing); tags are keyword claims.
			if (heading.getTodoKeyword() != null) {
				String statusDate = closedStatusDate(heading, entryType, report);
				if (statusDate.isEmpty()) {
					statusDate = scopeDate;
				}
				fields.add(new MappedField(
					statusDate.isEmpty() ? "status" : "status/" + statusDate,
					heading.getTodoKeyword(),
					SourcePosition.atOffset(heading.getLineIndex(), 0)));
			}
			for (String tag : heading.getTags()) {
				fields.add(new MappedField("tags", tag,
					SourcePosition.atOffset(heading.getLineIndex(), 0)));
			}
			MappedEntry entry = new MappedEntry(
				entryType,
				customId,
				SourcePosition.atOffset(heading.getLineIndex(), 0),
				fields,
				heading.getContentText(),
				heading.getContentLines().isEmpty() ? null : "text/org",
				declaredType);
			engineDoc.mapEntry(entry);
		}
		for (int i = 0; i < withoutId; i++) {
			// aggregated report rows: counts show how many were skipped
			report.record(ImportReport.UNMAPPED_ENTRY_TYPE, "heading-without-id", "",
				SourcePosition.none());
		}
		return document.getHeadings().size() - withoutId;
	}
	
	/**
	 * Registry tables whose #+NAME matches a known shape become synthetic
	 * entries: the row cell under the kind's id column
	 * becomes the entry value, and the stacked column header rows are merged
	 * and slugified into header keys ("GCode"+"number" -> gcode_number).
	 * The #+NAME table names and the column names
	 * were chosen to be vaguely machine-readable precisely so a parser can
	 * take them as structure hints; lone "." cells and trailing dots are
	 * Org column-width padding and carry no meaning.
	 *
	 * <p>This is the owner-blessed punt of table semantics to mapping-table
	 * rows - no column-mapping DSL. Unrecognized columns flow through as
	 * unmapped-field report rows (the report is the doc-fix to-do list).</p>
	 */
	private int mapRegistryTables(
		OrgDocument document,
		MappingEngine.Session engineDoc,
		ImportReport report,
		java.util.Set<String> printerCodes
	) throws IOException {
		int rows = 0;
		for (OrgTable t : document.getTables()) {
			String kind = registryKind(t.getName());
			if (kind == null) {
				continue;
			}
			List<OrgTableRow> tableRows = t.getRows();
			int sep = separatorIndex(tableRows);
			if (sep < 1) {
				continue;
			}
			String[] headers = mergeColumnHeaders(tableRows.subList(0, sep));
			int idCol = findIdColumn(kind, headers);
			for (int r = sep + 1; r < tableRows.size(); r++) {
				OrgTableRow row = tableRows.get(r);
				if (row.isSeparator()) {
					continue;
				}
				String rawId = idCol >= 0 && idCol < row.getCellCount()
					? row.getCell(idCol).trim() : "";
				List<String> candidates = linkCandidates(rawId);
				String id = null;
				boolean rescued = false;
				for (int c = 0; c < candidates.size(); c++) {
					if (idMatches(kind, candidates.get(c))) {
						id = candidates.get(c);
						rescued = c > 0;
						break;
					}
				}
				if (candidates.isEmpty()) {
					continue;
				}
				if (id == null) {
					report.record(ImportReport.TABLE_ROW_SKIPPED,
						kind + ":" + t.getName(), candidates.get(0),
						SourcePosition.atOffset(row.getLineIndex(), 0));
					continue;
				}
				if (rescued) {
					// the link target disagreed with the cell text (e.g. a print
					// slug displayed under a WSITEM anchor); text wins, flagged
					report.record(ImportReport.REFERENCE_ANNOTATION,
						kind + ":" + t.getName(), rawId,
						SourcePosition.atOffset(row.getLineIndex(), 0));
				}
				if ("print_item".equals(kind)) {
					// bare WSITEM numbers in these tables; the full form is the
					// shortNameToUri key (the author's doc convention).
					id = "WSITEM-" + id;
				} else if ("print_batch".equals(kind)) {
					id = "WSBATCH-" + id;
				}
				
				List<MappedField> entryFields = new ArrayList<MappedField>();
				for (int c = 0; c < row.getCellCount(); c++) {
					if (c == idCol) {
						continue;
					}
					String cell = normalizeCell(row.getCell(c));
					if (cell == null || cell.isEmpty()) {
						continue;
					}
					String key = c < headers.length && !headers[c].isEmpty()
						? headers[c] : "col" + c;
					entryFields.add(new MappedField(key, cell,
						SourcePosition.atOffset(row.getLineIndex(), 0)));
				}
				checkPrinterCode(kind, id, entryFields, t, row.getLineIndex(), report, printerCodes);
				engineDoc.mapEntry(new MappedEntry(kind, id, SourcePosition.atOffset(row.getLineIndex(), 0),
					entryFields, "", null, null));
				rows++;
			}
		}
		return rows;
	}
	
	/** Flags print ids whose machine code is not in the printer registries. */
	private static void checkPrinterCode(
		String kind,
		String id,
		List<MappedField> rowFields,
		OrgTable table,
		int lineIndex,
		ImportReport report,
		java.util.Set<String> printerCodes
	) {
		String slug = null;
		if ("print".equals(kind)) {
			slug = id;
		} else if ("print_item".equals(kind)) {
			// the slug lives in the print_id column (already validated there
			// for shape, now for registry membership)
			for (MappedField h : rowFields) {
				if ("print_id".equals(h.getKey())) {
					slug = h.getValue();
					break;
				}
			}
		}
		if (slug == null || printerCodes.isEmpty()) {
			return;
		}
		// Same extraction rule as heading classification: the code is
		// read off the canonical slug, so separator spellings agree.
		String code = Identifiers.extractPrinterCodeFromSlug(slug);
		if (code != null && !printerCodes.contains(code)) {
			report.record(ImportReport.UNKNOWN_PRINTER_CODE, "print:" + table.getName(),
				code, SourcePosition.atOffset(lineIndex, 0));
		}
	}
	
	/** Two-letter/digit printer codes registered in printer_* tables. */
	private static java.util.Set<String> collectPrinterCodes(OrgDocument document) {
		java.util.Set<String> codes = new java.util.HashSet<String>();
		for (OrgTable t : document.getTables()) {
			if (t.getName() == null
				|| !t.getName().toLowerCase(java.util.Locale.ROOT).matches("printer_\\d+")) {
				continue;
			}
			List<OrgTableRow> tableRows = t.getRows();
			int sep = separatorIndex(tableRows);
			if (sep < 1) {
				continue;
			}
			int codeCol = findIdColumn("printer-code-marker", mergeColumnHeaders(tableRows.subList(0, sep)));
			for (int r = sep + 1; r < tableRows.size(); r++) {
				OrgTableRow row = tableRows.get(r);
				if (row.isSeparator() || row.getCellCount() == 0) {
					continue;
				}
				if (codeCol < 0 && r == sep + 1) {
					codeCol = 0; // printer tables lead with the code
				}
				if (codeCol >= 0 && codeCol < row.getCellCount()) {
					String code = normalizeCell(row.getCell(codeCol));
					if (code.matches("[A-Z][A-Z0-9]")) {
						codes.add(code);
					}
				}
			}
		}
		return codes;
	}
	
	/** Index of the first separator row, or -1 when the table has none. */
	private static int separatorIndex(List<OrgTableRow> tableRows) {
		for (int i = 0; i < tableRows.size(); i++) {
			if (tableRows.get(i).isSeparator()) {
				return i;
			}
			}
		return -1;
	}
	
	/** #+NAME -> mapped entry kind, or null to leave the table to harvest. */
	private static String registryKind(String tableName) {
		if (tableName == null) {
			return null;
		}
		String name = tableName.toLowerCase(java.util.Locale.ROOT);
		if (name.matches("slicing(_\\d+)?(_part)?")) {
			return "slicing";
		}
		if (name.matches("print_\\d+")) {
			return "print";
		}
		if (name.matches("(prunt|print)_item_\\d+")
			|| name.matches("item_\\d{6}(_et_al)?")
			|| name.matches("item_0")
			|| name.matches("wsbatch_\\d+_item")) {
			// includes the legacy item_0: quirky (Desc prose, Item# column),
			// but part -> item derivations survive it (owner ruling)
			return "print_item";
		}
		if (name.matches("printer_\\d+")) {
			return "printer";
		}
		if (name.matches("slicer_config_\\d+")) {
			return "slicer_config";
		}
		if (name.matches("print_filament(_\\d+)?")) {
			return "print_filament";
		}
		if (name.matches("(prunt|print)_batch(_\\d+)?")) {
			return "print_batch";
		}
		if (name.endsWith("_filament_usage")) {
			return "slicing"; // usage rows are facts about the gcode
		}
		return null;
	}
	
	/** Header key (among merged columns) whose cell is the row's id. */
	private static int findIdColumn(String kind, String[] headers) {
		String[] preferred;
		if ("slicing".equals(kind)) {
			preferred = new String[] {"gcode_number"};
		} else if ("print".equals(kind)) {
			preferred = new String[] {"print_id"};
		} else if ("print_item".equals(kind)) {
			preferred = new String[] {"wsitem_number", "item"}; // Item# in item_0
		} else if ("print_filament".equals(kind)) {
			preferred = new String[] {"print_id"};
		} else if ("print_batch".equals(kind)) {
			preferred = new String[] {"wsbatch_number"};
		} else if ("printer".equals(kind)) {
			preferred = new String[] {"item_id"};
		} else if ("slicer_config".equals(kind)) {
			preferred = new String[] {"name"};
		} else {
			preferred = new String[0];
		}
		for (String want : preferred) {
			for (int c = 0; c < headers.length; c++) {
				if (want.equals(headers[c])) {
					return c;
				}
			}
		}
		return -1;
	}
	
	private static Pattern idPattern(String kind) {
		if ("slicing".equals(kind)) {
			// p1215a, p2654e4a, TGC211b: letters+digits with an open variant
			// tail (the naming scheme is the author's, not ours).
			return Pattern.compile("^[A-Za-z]+\\d+[A-Za-z0-9]*$");
		}
		if ("print_item".equals(kind) || "print_batch".equals(kind)) {
			return Pattern.compile("^\\d{4,7}$");
		}
		if ("printer".equals(kind)) {
			return Pattern.compile("^WS[A-Z]+-\\d+$");
		}
		if ("slicer_config".equals(kind)) {
			return Pattern.compile("^S\\d+$");
		}
		// print kinds are decided in idMatches on the canonical slug form
		// (not a raw-cell regex); anything else here is a wiring bug, so it
		// fails loudly instead of silently inheriting the slicer pattern.
		throw new IllegalArgumentException("no id pattern for registry kind: " + kind);
	}
	
	/**
	 * Whether a candidate cell carries an id of the given kind. Print slugs
	 * are decided on their canonical form, so basic (`20261206T1430-KM`) and
	 * extended (`2026-12-06T14:30-KM`) spellings both classify.
	 */
	private static boolean idMatches(String kind, String cell) {
		if ("print".equals(kind) || "print_filament".equals(kind)) {
			return Identifiers.isPrintSlug(cell);
		}
		return idPattern(kind).matcher(cell).matches();
	}
	
	/** Strips Org links ([[#target][text]] -> target) and width-padding. */
	private static String normalizeCell(String cell) {
		List<String> candidates = linkCandidates(cell);
		return candidates.isEmpty() ? "" : candidates.get(0);
	}
	
	/**
	 * Meaningful readings of a cell: for `[[target][text]]` links, the target
	 * first, then the display text (some rows are linked through mismatched
	 * anchors); lone "." runs are Org column padding and yield nothing.
	 */
	private static List<String> linkCandidates(String cell) {
		String s = cell == null ? "" : cell.trim();
		List<String> out = new ArrayList<String>();
		java.util.regex.Matcher m = ORG_LINK_CELL.matcher(s);
		if (m.matches()) {
			addPaddingFree(out, m.group(1));
			addPaddingFree(out, m.group(2));
		} else {
			addPaddingFree(out, s);
		}
		return out;
	}
	
	private static void addPaddingFree(List<String> out, String value) {
		if (value != null && !value.isEmpty() && !value.matches("^\\.+$")
			&& !out.contains(value)) {
			out.add(value);
		}
	}
	
	/**
	 * Org tables here stack up to three header rows before the separator
	 * ("GCode"+"number", "Part"+"CX"+"(cm)"); merge the non-trivial cells
	 * ("." padding and "(unit)" suffixes are dropped) and slugify.
	 */
	private static String[] mergeColumnHeaders(List<OrgTableRow> headerRows) {
		int width = 0;
		for (OrgTableRow row : headerRows) {
			width = Math.max(width, row.getCellCount());
		}
		String[] merged = new String[width];
		java.util.Arrays.fill(merged, "");
		for (int c = 0; c < width; c++) {
			StringBuilder sb = new StringBuilder();
			for (OrgTableRow row : headerRows) {
				if (c >= row.getCellCount()) {
					continue;
				}
				String cell = normalizeCell(row.getCell(c));
				if (cell.isEmpty() || cell.matches("^\\(.*\\)$")) {
					continue;
				}
				if (sb.length() > 0) {
					sb.append(' ');
				}
				sb.append(cell);
			}
			merged[c] = sb.toString().toLowerCase(java.util.Locale.ROOT)
				.replaceAll("[^a-z0-9]+", "_")
				.replaceAll("^_+|_+$", "");
		}
		return merged;
	}
	
}
