package net.nuke24.togetl.etl;

import net.nuke24.togetl.ident.Identifiers;

/**
 * Identity for one source document in one document import: the minted
 * document and import IRIs. Byte-level facts come separately as
 * {@link SourceProvenance}, once the input has been read.
 */
public final class SourceDocument {
	// Hmm: Some of these things seem like they belong in the documentimport
	// rather than the 'source document' (which is more like a 'document import document'?)
	private final String sourceIri;
	private final String format;
	private final String parserVersion;
	private final String vocabVersion;
	private final String documentIri;
	private final String documentImportIri;
	private final String sourceFileIri;
	private final String sourceFilename;
	private final String fileHost;
	
	private SourceDocument(
		String sourceIri,
		String format,
		String parserVersion,
		String vocabVersion,
		String sourceFileIri,
		String sourceFilename,
		String fileHost
	) {
		this.sourceIri = sourceIri;
		this.format = format;
		this.parserVersion = parserVersion;
		this.vocabVersion = vocabVersion;
		this.documentIri = Identifiers.documentIri(sourceIri);
		this.documentImportIri = Identifiers.documentImportIri(documentIri, parserVersion, vocabVersion);
		this.sourceFileIri = sourceFileIri;
		this.sourceFilename = sourceFilename;
		this.fileHost = fileHost;
	}
	
	public static SourceDocument of(String sourceIri, String format, String parserVersion, String vocabVersion) {
		return of(sourceIri, format, parserVersion, vocabVersion, null, null, null);
	}
	
	public static SourceDocument of(
		String sourceIri,
		String format,
		String parserVersion,
		String vocabVersion,
		String sourceFileIri,
		String sourceFilename,
		String fileHost
	) {
		if (sourceIri == null || sourceIri.isEmpty()) {
			throw new IllegalArgumentException("sourceIri must not be empty");
		}
		return new SourceDocument(sourceIri, format, parserVersion, vocabVersion, sourceFileIri, sourceFilename, fileHost);
	}
	
	public String getSourceIri() { return sourceIri; }
	public String getFormat() { return format; }
	public String getParserVersion() { return parserVersion; }
	public String getVocabVersion() { return vocabVersion; }
	/** The minted source-document IRI. */
	public String getDocumentIri() { return documentIri; }
	/** The minted document-import IRI used as statement source. */
	public String getDocumentImportIri() { return documentImportIri; }
	/** Stable source-file entity IRI (S36CR-026), or null if unresolved. */
	public String getSourceFileIri() { return sourceFileIri; }
	/** Filename the document was read from, or null (e.g. stdin). */
	public String getSourceFilename() { return sourceFilename; }
	/** Registry-declared default gateway host for this source's files, or null. */
	public String getFileHost() { return fileHost; }
}
