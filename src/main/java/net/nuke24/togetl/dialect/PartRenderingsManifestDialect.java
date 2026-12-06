package net.nuke24.togetl.dialect;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.nuke24.togetl.etl.ImportReport;
import net.nuke24.togetl.etl.SourceDocument;
import net.nuke24.togetl.etl.SourceProvenance;
import net.nuke24.togetl.manifest.ManifestDocument;
import net.nuke24.togetl.manifest.ManifestEntry;
import net.nuke24.togetl.mapping.MappingTable;
import net.nuke24.togetl.mapping.MappingTEFDialect;
import net.nuke24.togetl.rdf.Location;
import net.nuke24.togetl.rdf.StatementConsumer;
import net.nuke24.togetl.tef.TEFEntry;
import net.nuke24.togetl.tef.TEFHeader;
import net.nuke24.togetl.tef.TEFSpan;

/**
 * Part-rendering manifest dialect (S36CR-44): scans a TSVFileManifestV1
 * document for files whose names look like OpenSCAD part renderings
 * ({@code p<number><optional suffix>.png}) and feeds synthetic {@code =part}
 * entries through the existing parts mapping table - so the part IRI comes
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
 * remain available to the generic-manifest harvest).</p>
 */
public final class PartRenderingsManifestDialect implements ManifestDialect {
	public static final String NAME = "parts";
	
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
			SourceDocument source,
			SourceProvenance provenance,
			StatementConsumer out,
			ImportReport report
	) throws IOException {
		MappingTEFDialect inner = new MappingTEFDialect(name, table);
		TEFDocumentSink sink = inner.begin(source, out, report);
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
			List<TEFHeader> headers = new ArrayList<TEFHeader>();
			String ref = entry.getContentUri() == null
					? basename : basename + " " + entry.getContentUri();
			headers.add(new TEFHeader(RENDERING_HEADER, ref,
					TEFSpan.point(0, entry.getLine(), 1)));
			sink.entry(new TEFEntry(
					"part",
					partId,
					TEFSpan.point(0, entry.getLine(), 1),
					headers,
					"",
					new ArrayList<net.nuke24.togetl.tef.TEFComment>(),
					new ArrayList<net.nuke24.togetl.tef.TEFDirective>()));
			matched++;
		}
		for (int i = 0; i < unmatched; i++) {
			// aggregated report rows; the count is the interesting part
			report.record(ImportReport.UNMAPPED_ENTRY_TYPE, "manifest-entry-unmatched", "",
					Location.none());
		}
		sink.finish(provenance);
		return matched;
	}
}
