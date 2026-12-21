package net.nuke24.togetl.etl;

import net.nuke24.togetl.ident.Identifiers;

/**
 * The record of one import event: what the bytes are ({@link BlobInfo}),
 * how they were treated (format, dialect, parser/vocab versions), what
 * was observed about the encounter (filename), and what identity was
 * resolved for the work (source-file entity, gateway host). The minted
 * document-import IRI - the source column of every emitted statement -
 * is derived here, from the blob's document IRI plus the interpretation
 * decisions. Mirrors the RDF: bytes-intrinsic claims belong to
 * {@link BlobInfo}; everything decided or observed here belongs to the
 * import node.
 */
public final class DocumentImport {
	private final BlobInfo blob;
	private final String format;
	private final String parserVersion;
	private final String vocabVersion;
	private final String dialectName;
	private final String documentImportIri;
	private final String sourceFileIri;
	private final String sourceFilename;
	private final String fileHost;
	
	private DocumentImport(
		BlobInfo blob,
		String format,
		String parserVersion,
		String vocabVersion,
		String dialectName,
		String sourceFileIri,
		String sourceFilename,
		String fileHost
	) {
		this.blob = blob;
		this.format = format;
		this.parserVersion = parserVersion;
		this.vocabVersion = vocabVersion;
		this.dialectName = dialectName;
		this.documentImportIri = Identifiers.documentImportIri(
				blob.getDocumentIri(), format, dialectName, parserVersion, vocabVersion);
		this.sourceFileIri = sourceFileIri;
		this.sourceFilename = sourceFilename;
		this.fileHost = fileHost;
	}
	
	/** Minimal form (identity-bound blob, no interpretation recorded). */
	public static DocumentImport of(BlobInfo blob, String format, String parserVersion, String vocabVersion) {
		return of(blob, format, parserVersion, vocabVersion, null, null, null, null);
	}
	
	public static DocumentImport of(
		BlobInfo blob,
		String format,
		String parserVersion,
		String vocabVersion,
		String dialectName,
		String sourceFileIri,
		String sourceFilename,
		String fileHost
	) {
		if (blob == null) {
			throw new IllegalArgumentException("blob must not be null");
		}
		if (blob.getDocumentIri() == null) {
			throw new IllegalArgumentException("blob identity uri must be assigned (withUri) before import");
		}
		return new DocumentImport(blob, format, parserVersion, vocabVersion,
				dialectName, sourceFileIri, sourceFilename, fileHost);
	}
	
	/** The document-side facts: identity URI, document IRI, digests. */
	public BlobInfo getBlob() { return blob; }
	public String getSourceIri() { return blob.getUri(); }
	/** The minted source-document node IRI. */
	public String getDocumentIri() { return blob.getDocumentIri(); }
	
	public String getFormat() { return format; }
	public String getParserVersion() { return parserVersion; }
	public String getVocabVersion() { return vocabVersion; }
	/** Dialect short name this stream was read with, or null. */
	public String getDialectName() { return dialectName; }
	/** The minted document-import IRI used as statement source. */
	public String getDocumentImportIri() { return documentImportIri; }
	/** Stable source-file entity IRI, or null if unresolved. */
	public String getSourceFileIri() { return sourceFileIri; }
	/** Filename the document was read from, or null (e.g. stdin). */
	public String getSourceFilename() { return sourceFilename; }
	/** Registry-declared default gateway host for this source's files, or null. */
	public String getFileHost() { return fileHost; }
}
