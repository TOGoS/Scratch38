package net.nuke24.togetl.manifest;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

import net.nuke24.togetl.util.Sink;

import net.nuke24.togetl.hash.BitprintScheme;
import net.nuke24.togetl.hash.SHA1Scheme;

/**
 * TSVFileManifestV1 reader (the line format described at
 * http://www.nuke24.net/docs/2024/TSVFileManifestV1.html).
 *
 * <p>Pure format layer: no statement emission, no domain
 * knowledge - dialects consume {@link ManifestDocument}. Best-effort like
 * the other parsers: a malformed line never aborts the document; it lands
 * in {@link ManifestDocument#getDiagnostics()} instead.</p>
 */
public final class ManifestReader {
	/**
	 * Push stage that collects the manifest's bytes and parses at end of
	 * input. The document model is materialized whole: full line-level
	 * push-inversion of this parser is deferred (S36CR-57 note).
	 */
	public static final class Buffered implements Sink<byte[]> {
		private final ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		private ManifestDocument document;
		
		@Override
		public void accept(Optional<byte[]> item) throws IOException {
			if (document != null) {
				throw new IllegalStateException("input already ended");
			}
			if (item.isPresent()) {
				byte[] block = item.get();
				bytes.write(block, 0, block.length);
			} else {
				document = read(bytes.toByteArray());
			}
		}
		
		/** The parsed manifest; available only after end of input. */
		public ManifestDocument document() {
			if (document == null) {
				throw new IllegalStateException("input has not ended");
			}
			return document;
		}
	}

	/** The #format token identifying this file format. */
	public static final String FORMAT_URI = "http://ns.nuke24.net/Formats/TSVFileManifestV1";
	
	private static final Pattern P_URI_TOKEN = Pattern.compile("^[A-Za-z][A-Za-z0-9+.-]*:.*");
	
	private ManifestReader() {
	}
	
	public static ManifestDocument read(InputStream in) throws IOException {
		return read(readAll(in));
	}
	
	public static ManifestDocument read(byte[] all) throws IOException {
		String text = new String(all, StandardCharsets.UTF_8);
		ManifestDocument doc = new ManifestDocument();
		ManifestEntry pending = null;
		String[] lines = text.split("\r\n|\r|\n", -1);
		for (int i = 0; i < lines.length; i++) {
			String line = stripBom(lines[i]);
			// "#" lines are HashFormat comments (including the #format line)
			if (line.trim().isEmpty() || line.startsWith("#")) {
				continue;
			}
			String[] tokens = line.split("\t", -1);
			String first = tokens[0].trim();
			if (first.startsWith(":")) {
				// metadata-only continuation line
				if (pending == null) {
					doc.diagnose("line " + (i + 1) + ": metadata before any entry");
					continue;
				}
				pending.addMetadata(parseMetadata(first, i, doc));
				continue;
			}
			ManifestEntry entry = new ManifestEntry(i);
			if (P_URI_TOKEN.matcher(first).matches()) {
				classifyUri(entry, first, i, doc);
			} else {
				entry.setPath(first, decodePath(first, i, doc));
			}
			for (int t = 1; t < tokens.length; t++) {
				String token = tokens[t].trim();
				if (token.isEmpty()) {
					continue;
				}
				if (token.startsWith(":")) {
					entry.addMetadata(parseMetadata(token, i, doc));
				} else if (P_URI_TOKEN.matcher(token).matches()) {
					classifyUri(entry, token, i, doc);
				} else {
					doc.diagnose("line " + (i + 1) + ": unclassified token ignored: " + token);
				}
			}
			doc.add(entry);
			pending = entry;
		}
		return doc;
	}
	
	/**
	 * Routes a URI token by scheme, per the spec's naming rules:
	 * hash URNs identify the blob; an absolute non-hash URI (file://, http://)
	 * names the filesystem ENTRY; data: carries bytes inline.
	 */
	private static void classifyUri(ManifestEntry entry, String uri, int lineIndex, ManifestDocument doc) {
		if (uri.startsWith("data:")) {
			entry.setInlineUri(uri);
		} else if (uri.startsWith(BitprintScheme.BITPRINTURNPREFIX)
				|| uri.startsWith(SHA1Scheme.SHA1URNPREFIX)) {
			if (entry.getContentUri() == null) {
				entry.setContentUri(uri);
			} else {
				doc.diagnose("line " + (lineIndex + 1) + ": extra content URI ignored: " + uri);
			}
		} else {
			if (entry.getLocationUri() == null) {
				entry.setLocationUri(uri);
			} else {
				doc.diagnose("line " + (lineIndex + 1) + ": extra location URI ignored: " + uri);
			}
		}
	}
	
	/**
	 * Splits a ": prop @ value : prop2 @ value2" token. Property names embed
	 * colons (dc:modified), so segments divide at " : " runs; a trailing
	 * dangling ":" (seen in walk output) yields no pair and no fuss.
	 */
	private static List<ManifestEntry.Meta> parseMetadata(String token, int lineIndex, ManifestDocument doc) {
		List<ManifestEntry.Meta> out = new ArrayList<ManifestEntry.Meta>();
		String body = token.startsWith(":") ? token.substring(1) : token;
		for (String segment : body.split("\\s+:\\s+|:\\s+")) {
			String s = segment.trim();
			if (s.isEmpty() || s.equals(":")) {
				continue;
			}
			int at = s.indexOf('@');
			if (at < 1) {
				doc.diagnose("line " + (lineIndex + 1) + ": metadata without value: \"" + s + "\"");
				continue;
			}
			String prop = s.substring(0, at).trim();
			String value = s.substring(at + 1).trim();
			if (value.isEmpty()) {
				doc.diagnose("line " + (lineIndex + 1) + ": metadata without value: \"" + prop + " @\"");
				continue;
			}
			out.add(new ManifestEntry.Meta(prop, value, lineIndex));
		}
		return out;
	}
	
	/** Percent-decodes each path component; the raw form is always kept. */
	private static String decodePath(String raw, int lineIndex, ManifestDocument doc) {
		String[] parts = raw.split("/", -1);
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < parts.length; i++) {
			if (i > 0) {
				sb.append('/');
			}
			try {
				sb.append(URLDecoder.decode(parts[i], "UTF-8"));
			} catch (UnsupportedEncodingException impossible) {
				throw new IllegalStateException(impossible);
			} catch (IllegalArgumentException badEscape) {
				doc.diagnose("line " + (lineIndex + 1) + ": undecodable path component \"" + parts[i] + "\"");
				sb.append(parts[i]);
			}
		}
		return sb.toString();
	}
	
	private static String stripBom(String line) {
		return line != null && line.startsWith("\uFEFF") ? line.substring(1) : line;
	}
	
	private static byte[] readAll(InputStream in) throws IOException {
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		byte[] buf = new byte[8192];
		int n;
		while ((n = in.read(buf)) >= 0) {
			out.write(buf, 0, n);
		}
		return out.toByteArray();
	}
}
