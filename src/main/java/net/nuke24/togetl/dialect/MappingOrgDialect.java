package net.nuke24.togetl.dialect;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import net.nuke24.togetl.etl.ImportReport;
import net.nuke24.togetl.etl.SourceDocument;
import net.nuke24.togetl.etl.SourceProvenance;
import net.nuke24.togetl.ident.Identifiers;
import net.nuke24.togetl.mapping.MappingTable;
import net.nuke24.togetl.mapping.MappingTEFDialect;
import net.nuke24.togetl.org.OrgDocument;
import net.nuke24.togetl.org.OrgHeading;
import net.nuke24.togetl.org.OrgProperty;
import net.nuke24.togetl.tef.TEFEntry;
import net.nuke24.togetl.tef.TEFSpan;
import net.nuke24.togetl.tef.TEFHeader;
import net.nuke24.togetl.rdf.StatementConsumer;

/**
 * Org mapping dialect (S36CR-42 phase 2): classifies Org headings into the
 * entry model and feeds the existing {@link MappingTEFDialect} machinery -
 * value parsers, note tokens, patterns, conflicts all apply to org drawer
 * properties unchanged, no TEF file ever exists (S36CR-42: no porcelain).
 *
 * <p>Classification (per the file's own
 * {@code tag:nuke24.net,2026-11:togetl:sources:3DPrintingLog} convention,
 * #2026-12-03-3pl-drawer-usage):</p>
 * <ul>
 * <li>heading with a print-slug CUSTOM_ID ({@code 2024-09-28T19:52-KM}) ->
 * entryType {@code print}, value = the slug (subject via ${printsIri});</li>
 * <li>heading with any other CUSTOM_ID -> entryType {@code note}, value =
 * the id (subject via ${notesIri});</li>
 * <li>heading with neither -> counted, reported once as
 * {@code heading-without-id} (structural harvest keeps it).</li>
 * </ul>
 *
 * <p>Drawer :KEY: properties arrive as headers, except CUSTOM_ID (consumed
 * as identity). Section bodies become entry content with synthetic
 * {@code tef:content-type: text/org}, so the existing content machinery
 * types the data: URI media slot.</p>
 */
public final class MappingOrgDialect implements OrgDialect {
	private static final Pattern PRINT_SLUG =
			Pattern.compile("^\\d{4}-\\d{2}-\\d{2}T\\d{2}(:\\d{2})*(-[A-Z]{2})?$");
	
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
			SourceDocument source,
			SourceProvenance provenance,
			StatementConsumer out,
			ImportReport report
	) throws IOException {
		MappingTEFDialect inner = new MappingTEFDialect(name, table);
		TEFDocumentSink sink = inner.begin(source, out, report);
		int withoutId = 0;
		for (OrgHeading heading : document.getHeadings()) {
			String customId = heading.getCustomId();
			String entryType;
			if (customId != null && PRINT_SLUG.matcher(customId).matches()) {
				entryType = "print";
			} else if (customId != null && Identifiers.parseDatedSlug(customId) != null) {
				entryType = "note";
			} else if (customId != null) {
				entryType = "anchor";
			} else {
				withoutId++;
				continue;
			}
			List<TEFHeader> headers = new ArrayList<TEFHeader>();
			for (OrgProperty property : heading.getProperties()) {
				if ("CUSTOM_ID".equalsIgnoreCase(property.getKey())) {
					continue; // consumed as entry identity
				}
				headers.add(new TEFHeader(
						property.getKey(), property.getValue(),
						TEFSpan.point(0, property.getLine(), property.getColumn())));
			}
			if (!heading.getContentLines().isEmpty()) {
				headers.add(new TEFHeader("tef:content-type", "text/org",
						TEFSpan.point(0, heading.getFirstContentLine(), 1)));
			}
			TEFEntry entry = new TEFEntry(
					entryType,
					customId,
					TEFSpan.point(0, heading.getLine(), 1),
					headers,
					heading.getContentText(),
					new ArrayList<net.nuke24.togetl.tef.TEFComment>(),
					new ArrayList<net.nuke24.togetl.tef.TEFDirective>());
			sink.entry(entry);
		}
		for (int i = 0; i < withoutId; i++) {
			// aggregated into one report row whose count column shows how many
			report.record(ImportReport.UNMAPPED_ENTRY_TYPE, "heading-without-id", "",
					net.nuke24.togetl.rdf.Location.none());
		}
		sink.finish(provenance);
		return document.getHeadings().size() - withoutId;
	}
}
