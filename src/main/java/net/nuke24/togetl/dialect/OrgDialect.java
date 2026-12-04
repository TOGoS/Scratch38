package net.nuke24.togetl.dialect;

import java.io.IOException;

import net.nuke24.togetl.etl.ImportReport;
import net.nuke24.togetl.etl.SourceDocument;
import net.nuke24.togetl.etl.SourceProvenance;
import net.nuke24.togetl.org.OrgDocument;
import net.nuke24.togetl.rdf.StatementConsumer;

/**
 * Maps parsed Org-mode structure to statements (S36CR-42). Parallel to
 * {@link TEFDialect} but over the org object model directly: Org is the
 * input format, no TEF porcelain in between.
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
