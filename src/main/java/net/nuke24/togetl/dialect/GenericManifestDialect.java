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
 * Structural manifest dialect (S36CR-44, scoped by round 20): harvests
 * TSVFileManifestV1 lines into the togetl:manifest: space under two
 * identity principles.
 *
 * <p><b>Blobs get only derivable claims.</b> A content URI
 * ({@code urn:bitprint:} / {@code urn:sha1:}) names an abstract blob;
 * different manifest lines may reference the same blob with different
 * modification times, so mtime/inode are statements about the filesystem
 * ENTRY, never the blob. Only {@code bz:fileLength} (intrinsic to the
 * byte sequence) hangs off the blob node.</p>
 *
 * <p><b>Entries need a real name.</b> Manifest paths are relative, and a
 * relative path grants no unique identity - so entry-scoped claims are
 * emitted only when the line carries an absolute location URI
 * ({@code file://<root>/<path>} and friends). Otherwise the entry is
 * warned about ({@code manifest-entry-unattributed}, aggregated) and the
 * claim dropped: no un-asked-for namespace invention. A hash-minted
 * synthetic root (documentHash-derived) could make relative rows usable;
 * that stays an opt-in idea (see TODO), never the default.</p>
 *
 * <p>Future alternative (noted, not built): treat each line as a
 * sosa:Observation made by the manifest-generation tool - then the
 * unattributed values are legitimately about the observation node.</p>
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
		long emitted = 0;
		int unattributed = 0;
		for (ManifestEntry entry : entries) {
			Location at = Location.at(entry.getLine(), 1);
			// Identity slots, per the round-20 rules.
			IRI blob = entry.getContentUri() == null
					? null : IRI.of(entry.getContentUri());
			IRI fileEntry = entry.getLocationUri() == null
					? null : IRI.of(entry.getLocationUri());
			if (blob == null && fileEntry == null) {
				// M3U-ish relative path with no content URI either: there is
				// genuinely nothing nameable to say anything about.
				unattributed++;
				continue;
			}
			if (blob != null) {
				DialectSupport.emit(source, out, at, blob, Namespaces.RDF_TYPE,
						Namespaces.manifest("Content"));
			}
			if (fileEntry != null) {
				DialectSupport.emit(source, out, at, fileEntry, Namespaces.RDF_TYPE,
						Namespaces.manifest("Entry"));
				if (blob != null) {
					// "this filesystem entry's bytes hash to this blob" is a
					// statement about the entry, not the blob
					DialectSupport.emit(source, out, at, fileEntry,
							Namespaces.manifest("contentUri"), blob);
				}
				if (entry.getPath() != null) {
					DialectSupport.emit(source, out, at, fileEntry,
							Namespaces.manifest("path"), Literal.of(entry.getPath()));
					if (!entry.getPath().equals(entry.getRawPath())) {
						DialectSupport.emit(source, out, at, fileEntry,
								Namespaces.manifest("pathAsWritten"),
								Literal.of(entry.getRawPath()));
					}
				}
				if (entry.getInlineUri() != null) {
					DialectSupport.emit(source, out, at, fileEntry,
							Namespaces.manifest("inlineUri"), Literal.of(entry.getInlineUri()));
				}
			} else {
				unattributed++;
			}
			for (ManifestEntry.Meta meta : entry.getMetadata()) {
				IRI predicate = ManifestMetadata.expandPredicate(meta.property);
				Location metaAt = Location.at(meta.line, 1);
				boolean toBlob = predicate != null
						&& ManifestMetadata.targetFor(meta.property) == ManifestMetadata.Target.BLOB;
				Node subject = toBlob ? blob : fileEntry;
				if (subject == null) {
					if (toBlob && blob == null && fileEntry != null) {
						// derivable fact but no content URI: undirectable
						report.record(ImportReport.MANIFEST_DIAGNOSTIC, "generic-manifest",
								"metadata without content URI: " + meta.property, metaAt);
					}
					// entry-scoped fact about an unnamed entry: dropped, but
					// the aggregated unattributed warning above already
					// covers this line's existence
					continue;
				}
				if (predicate == null) {
					// unknown prefix: assume it describes the entry (safest
					// reading under the blob principle), raw pair literal
					if (fileEntry == null) {
						continue;
					}
					DialectSupport.emit(source, out, metaAt, fileEntry,
							Namespaces.manifest("metadata"),
							Literal.of(meta.property + " @ " + meta.value));
					report.record(ImportReport.MANIFEST_METADATA_UNKNOWN, "", meta.property, metaAt);
					continue;
				}
				Node value = ManifestMetadata.parseValue(meta.value);
				DialectSupport.emit(source, out, metaAt, subject, predicate, value);
				emitted++;
			}
		}
		for (int i = 0; i < unattributed; i++) {
			// one aggregated row (same kind/entryType/field triple) whose
			// count column says how many relative-only lines were skipped
			report.record(ImportReport.MANIFEST_ENTRY_UNATTRIBUTED, "generic-manifest",
					"relative-path", Location.none());
		}
		return entries.size();
	}
}
