package net.nuke24.togetl.dialect;

/**
 * Input document formats TOGETL knows how to parse. A format is a
 * property of the stream; a dialect (see {@link FormatAndDialect}) is
 * an interpretation of one. The format never consults filename
 * extensions: what a document is, is what its leading lines say (and
 * stdin has no name).
 */
public enum Format {
	TEF("tef", net.nuke24.togetl.Version.TEF_PARSER_VERSION),
	ORG("org", net.nuke24.togetl.Version.ORG_PARSER_VERSION),
	MANIFEST("manifest", net.nuke24.togetl.Version.MANIFEST_PARSER_VERSION);
	
	/** TSVFileManifestV1 documents always open by declaring this. */
	public static final String MANIFEST_FORMAT_URI =
			net.nuke24.togetl.manifest.ManifestReader.FORMAT_URI;
	
	private final String tag;
	private final String parserVersion;
	
	Format(String tag, String parserVersion) {
		this.tag = tag;
		this.parserVersion = parserVersion;
	}
	
	/** Provenance string recorded as the source document's format. */
	public String tag() {
		return tag;
	}
	
	public String parserVersion() {
		return parserVersion;
	}
	
	/**
	 * The per-line format decision - the sole sniffing primitive. The
	 * import command's FormatGuesser applies it line by line and refuses
	 * a stream whose leading window names nothing; there is no silent
	 * fallback format.
	 *
	 * <p>A #format line names its format exactly (the manifest URI means
	 * manifest; the line is TEF syntax otherwise, so anything else on it
	 * is TEF), and a "#+KEY: value" line is Org keyword syntax - corpus
	 * org files open with one (#+TITLE/#+TOGETL-*, ...). Any other line
	 * is TEF grammar (entry lines, header blocks). Blank and plain
	 * comment lines carry no signal: null.</p>
	 */
	public static Format signal(String line) {
		if (line == null) {
			throw new IllegalArgumentException("line must not be null");
		}
		String text = line.trim();
		if (text.isEmpty() || text.startsWith("# ") || text.startsWith("#\t")) {
			return null;
		}
		if (text.startsWith("#format ")) {
			return text.substring("#format ".length()).trim().equals(MANIFEST_FORMAT_URI)
					? MANIFEST : TEF;
		}
		if (text.startsWith("#+")) {
			return ORG;
		}
		return TEF;
	}
}
