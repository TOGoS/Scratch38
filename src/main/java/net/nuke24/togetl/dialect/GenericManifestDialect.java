package net.nuke24.togetl.dialect;

import java.io.IOException;
import java.util.List;

import net.nuke24.togetl.Namespaces;
import net.nuke24.togetl.etl.ImportReport;
import net.nuke24.togetl.etl.SourceDocument;
import net.nuke24.togetl.etl.SourceProvenance;
import net.nuke24.togetl.manifest.ManifestDocument;
import net.nuke24.togetl.manifest.ManifestEntry;
import net.nuke24.togetl.rdf.IRI;
import net.nuke24.togetl.rdf.Literal;
import net.nuke24.togetl.rdf.Location;
import net.nuke24.togetl.rdf.Node;
import net.nuke24.togetl.rdf.StatementConsumer;

/**
 * Structural manifest dialect (S36CR-44): every TSVFileManifestV1 line
 * becomes statements in the togetl:manifest: space, mirroring
 * {@link GenericOrgDialect} for org files. Nothing is dropped: unknown
 * metadata names stay as {@code manifest:metadata} pair literals, and
 * reader diagnostics report as manifest-diagnostic rows.
 */
public final class GenericManifestDialect implements ManifestDialect {
	public static final String NAME = "generic-manifest";
	
	@Override
	public String getName() {
		return NAME;
	}
	
	@Override
	public long map(
			ManifestDocument document,
			SourceDocument source,
			SourceProvenance provenance,
			StatementConsumer out,
			ImportReport report
	) throws IOException {
		DialectSupport.emitDocumentMetadata(source, provenance, out, getName());
		for (String diagnostic : document.getDiagnostics()) {
			report.record(ImportReport.MANIFEST_DIAGNOSTIC, "", diagnostic, Location.none());
		}
		List<ManifestEntry> entries = document.getEntries();
		for (int i = 0; i < entries.size(); i++) {
			ManifestEntry entry = entries.get(i);
			Location at = Location.at(entry.getLine(), 1);
			IRI node = IRI.of(source.getDocumentIri() + "#manifest-entry-" + i);
			DialectSupport.emit(source, out, at, node, Namespaces.RDF_TYPE, Namespaces.manifest("Entry"));
			if (entry.getPath() != null) {
				DialectSupport.emit(source, out, at, node, Namespaces.manifest("path"),
						Literal.of(entry.getPath()));
				if (!entry.getPath().equals(entry.getRawPath())) {
					DialectSupport.emit(source, out, at, node, Namespaces.manifest("pathAsWritten"),
							Literal.of(entry.getRawPath()));
				}
			}
			// Metadata describes the blob, so it hangs off the content URI
			// node when there is one (two manifest lines naming the same
			// content then merge, as content identity promises).
			Node subject = node;
			if (entry.getContentUri() != null) {
				IRI content = IRI.of(entry.getContentUri());
				DialectSupport.emit(source, out, at, node, Namespaces.manifest("contentUri"), content);
				DialectSupport.emit(source, out, at, content, Namespaces.RDF_TYPE,
						Namespaces.manifest("Content"));
				subject = content;
			}
			if (entry.getInlineUri() != null) {
				DialectSupport.emit(source, out, at, node, Namespaces.manifest("inlineUri"),
						Literal.of(entry.getInlineUri()));
			}
			for (ManifestEntry.Meta meta : entry.getMetadata()) {
				IRI predicate = ManifestMetadata.expandPredicate(meta.property);
				Location metaAt = Location.at(meta.line, 1);
				if (predicate == null) {
					DialectSupport.emit(source, out, metaAt, subject, Namespaces.manifest("metadata"),
							Literal.of(meta.property + " @ " + meta.value));
					report.record(ImportReport.MANIFEST_METADATA_UNKNOWN, "", meta.property, metaAt);
					continue;
				}
				Node value = ManifestMetadata.parseValue(meta.value);
				DialectSupport.emit(source, out, metaAt, subject, predicate, value);
			}
		}
		return entries.size();
	}
}
