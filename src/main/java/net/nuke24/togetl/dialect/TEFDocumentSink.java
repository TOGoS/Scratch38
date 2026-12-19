package net.nuke24.togetl.dialect;

import java.io.IOException;

import net.nuke24.togetl.etl.BlobInfo;
import net.nuke24.togetl.tef.TEFSink;

/**
 * Receives one TEF document and writes its statements. Call {@link #finish()}
 * after the document has been read; byte-level metadata comes from the
 * import's own {@link BlobInfo}.
 */
public interface TEFDocumentSink extends TEFSink {
	void finish() throws IOException;
}
