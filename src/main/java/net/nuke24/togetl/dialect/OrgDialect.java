package net.nuke24.togetl.dialect;

import java.io.IOException;

import net.nuke24.togetl.etl.ImportReport;
import net.nuke24.togetl.etl.SourceDocument;
import net.nuke24.togetl.etl.SourceProvenance;
import net.nuke24.togetl.org.OrgDocument;
import net.nuke24.togetl.rdf.StatementConsumer;

/**
 * Maps parsed Org-mode structure to statements.
 * Parallel to {@link TEFDialect}.
 */
public interface OrgDialect {
	String getName();
	
	long map(
		OrgDocument document,
		SourceDocument source,
		SourceProvenance provenance,
		StatementConsumer out,
		ImportReport report
	) throws IOException;
}
