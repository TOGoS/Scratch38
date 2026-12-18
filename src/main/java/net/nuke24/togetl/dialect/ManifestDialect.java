package net.nuke24.togetl.dialect;

import java.io.IOException;

import net.nuke24.togetl.etl.ImportReport;
import net.nuke24.togetl.etl.DocumentImport;
import net.nuke24.togetl.manifest.ManifestDocument;
import net.nuke24.togetl.rdf.StatementConsumer;

/** Dialect that interprets a parsed TSVFileManifestV1 document. */
public interface ManifestDialect {
	String getName();
	
	long map(
			ManifestDocument document,
			DocumentImport source,
			StatementConsumer out,
			ImportReport report
	) throws IOException;
}
