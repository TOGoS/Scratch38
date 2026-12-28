package net.nuke24.togetl.dialect;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.nuke24.togetl.etl.ImportReport;
import net.nuke24.togetl.etl.DocumentImport;
import net.nuke24.togetl.manifest.ManifestDocument;
import net.nuke24.togetl.manifest.ManifestEntry;
import net.nuke24.togetl.mapping.MappingTable;
import net.nuke24.togetl.mapping.MappedEntry;
import net.nuke24.togetl.mapping.MappedField;
import net.nuke24.togetl.mapping.MappingEngine;
import net.nuke24.togetl.SourcePosition;
import net.nuke24.togetl.rdf.StatementConsumer;




/**
 * Part-rendering manifest dialect: scans a TSVFileManifestV1
 * document for files whose names look like OpenSCAD part renderings
 * ({@code p<number><optional suffix>.png}) and feeds synthetic {@code part}
 * entries through the shared mapping engine and the existing parts mapping
 * table - so the part IRI comes
 * from {@code ${fullUri}} and the picture-files gateway URL from the
 * {@code fileRef} value parser, both unchanged. The scan predicate is
 * baked-in domain knowledge (owner ruling: format parsing is generic;
 * "p + number + optional suffix" means a rendering of that part).
 *
 * <p>Example: {@code alemencase/back-panel/p1485.png} with its bitprint URN
 * emits {@code <part p1485> 3dparts:openscadRendering
 * http://picture-files.nuke24.net/uri-res/raw/urn:bitprint:.../p1485.png}.
 * Suffix spellings join the base part (p1840-v2.23.6-v3.png -> p1840);
 * non-part names are counted and reported, not silently dropped (they
 * stay visible for future manifest dialects).</p>
 */
public final class PartRenderingsManifestDialect implements ManifestDialect {
	public static final String NAME = "Parts";
	
	// p + digits, optional suffix, .png (case-insensitive suffix)
	private static final Pattern RENDERING =
		Pattern.compile("^(p\\d+)[A-Za-z0-9._-]*\\.png$", Pattern.CASE_INSENSITIVE);
	private static final String RENDERING_HEADER = "openscad-rendering-ref";
	
	private final String name;
	private final MappingTable table;
	
	public PartRenderingsManifestDialect(String name, MappingTable table) {
		this.name = name;
		this.table = table;
	}
	
	@Override
	public String getName() {
		return name;
	}
	
	@Override
	public long map(
		ManifestDocument document,
		DocumentImport source,
		StatementConsumer out,
		ImportReport report
	) throws IOException {
		MappingEngine engine = new MappingEngine(name, table);
		MappingEngine.Document engineDoc = engine.start(source, out, report);
		int matched = 0;
		int unmatched = 0;
		for (ManifestEntry entry : document.getEntries()) {
			String basename = entry.getBasename();
			Matcher m = basename == null
				? null : RENDERING.matcher(basename);
			if (m == null || !m.matches()) {
				unmatched++;
				continue;
			}
			String partId = m.group(1);
			List<MappedField> headers = new ArrayList<MappedField>();
			String ref = entry.getContentUri() == null
				? basename : basename + " " + entry.getContentUri();
			headers.add(new MappedField(RENDERING_HEADER, ref,
				SourcePosition.atOffset(entry.getLineIndex(), 0)));
			engineDoc.mappedEntry(new MappedEntry(
				"part",
				partId,
				SourcePosition.atOffset(entry.getLineIndex(), 0),
				headers,
				"",
				null,
				null));
			matched++;
		}
		for (int i = 0; i < unmatched; i++) {
			// aggregated report rows; the count is the interesting part
			report.record(ImportReport.UNMAPPED_ENTRY_TYPE, "manifest-entry-unmatched", "",
				SourcePosition.none());
		}
		engineDoc.finish();
		return matched;
	}
}
