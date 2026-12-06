package net.nuke24.togetl.dialect;

import java.io.IOException;

import net.nuke24.togetl.etl.ImportReport;
import net.nuke24.togetl.etl.SourceDocument;
import net.nuke24.togetl.etl.SourceProvenance;
import net.nuke24.togetl.manifest.ManifestDocument;
import net.nuke24.togetl.rdf.StatementConsumer;

/** Dialect that interprets a parsed TSVFileManifestV1 document (S36CR-44). */
public interface ManifestDialect {
	String getName();
	
	long map(
			ManifestDocument document,
			SourceDocument source,
			SourceProvenance provenance,
			StatementConsumer out,
			ImportReport report
	) throws IOException;
}
