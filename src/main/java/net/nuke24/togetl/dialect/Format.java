package net.nuke24.togetl.dialect;

import java.nio.charset.StandardCharsets;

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
	
	private static final int SNIFF_LINES = 32;
	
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
	 * First positive signal in the leading lines wins: a #format line
	 * names its format exactly (the manifest URI means manifest; the
	 * line is TEF syntax otherwise, so anything else on it is TEF), and
	 * a "#+KEY: value" line is Org keyword syntax - corpus org files are
	 * assumed to open with one (#+TITLE/#+TOGETL-*, ...). With neither
	 * signal the grammar is TEF (entry lines, header blocks, comments).
	 * A mis-sniff only matters for multi-format dialects; single-format
	 * dialects override the sniff (see FormatAndDialect).
	 */
	public static Format sniff(byte[] head) {
		String text = new String(head, 0, Math.min(head.length, 4096),
				StandardCharsets.UTF_8);
		return sniff(java.util.Arrays.asList(text.split("\n", SNIFF_LINES + 1)));
	}
	
	/** The line count {@link #sniff} consults before falling back to TEF. */
	public static int sniffLineLimit() {
		return SNIFF_LINES;
	}
	
	/** Sniff over already-split lines (the streaming guesser's shape). */
	public static Format sniff(java.util.List<String> lines) {
		for (int i = 0; i < lines.size() && i < SNIFF_LINES; i++) {
			Format signal = signal(lines.get(i));
			if (signal != null) {
				return signal;
			}
		}
		return TEF; // no signal in the sniff window (empty or all comments)
	}
	
	/**
	 * The per-line decision: null when the line carries no signal (blank
	 * or a plain comment); otherwise the format it names. sniff() is the
	 * loop; the streaming guesser asks line by line.
	 */
	public static Format signal(String line) {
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
