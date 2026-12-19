package net.nuke24.togetl.dialect;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
	public static final String TEF_FORMAT_URI = "http://ns.nuke24.net/TEF/Formats/SyntaxV0.3";
	
	static final Pattern FORMAT_LINE_PAT = Pattern.compile("^#format\\s+(.*)");
	
	private final String tag;
	private final String parserVersion;
	
	Format(String tag, String parserVersion) {
		this.tag = tag;
		this.parserVersion = parserVersion;
	}
	
	/** Provenance string recorded as the source document's format. */
	public String tag() { return tag; }
	public String parserVersion() { return parserVersion; }
	
	/**
	 * Attempt to parse line as an explicit #format line,
	 * returing recognized formats, and returning null
	 * when not a #format line or named format not recognized.
	*/
	public static Format parseFormatLine(String line) {
		if (line == null) throw new IllegalArgumentException("line must not be null");
		Matcher m = FORMAT_LINE_PAT.matcher(line);
		if( !m.matches() ) return null;
		String formatUri = m.group(1).trim();
		switch( formatUri ) {
		case MANIFEST_FORMAT_URI: return MANIFEST;
		case TEF_FORMAT_URI     : return TEF;
		}
		return null;
	}
	
	static final Pattern PROBABLY_TEF_HEADER_PAT = Pattern.compile("^togetl:[^\\s]+:\\s+(.+)");
	
	/**
	 * Check a header line for implicit format hints,
	 * returning the hinted-at format if we found one.
	 */
	public static Format gleanImplicitFormatFromHeaderLine(String line) {
		if( line == null ) throw new IllegalArgumentException("line must not be null");
		if( line.startsWith("#+") ) return ORG;
		if( line.startsWith("=") ) return TEF;
		if( PROBABLY_TEF_HEADER_PAT.matcher(line).matches() ) return TEF;
		return null;
	}
}
