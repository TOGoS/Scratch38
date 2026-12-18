package net.nuke24.togetl.tef;

import java.io.IOException;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A lightweight scan of the file-level header block: the
 * {@code key: value} lines at the top of a TEF document, before the first
 * blank line or entry. {@link TEFReader} streams these to sinks as document
 * headers, but the import command needs a couple of them (dialect, file
 * identity) before choosing a dialect, so this reads just the prefix.
 *
 * <p>The block ends exactly where {@link TEFReader} says it does: a truly
 * empty line (whitespace-only lines are header continuations there) or the
 * first {@code =entry} line. Indented continuations are appended to the
 * previous header's value, newline-joined, as the lexer does; a
 * non-continuation line that cannot be a header ends the scan, since the
 * authoritative parser rejects such input anyway. First occurrence of a key
 * wins. This is configuration reading, not structure: the authoritative copy
 * of these headers still arrives through {@link TEFSink#documentHeader}, and
 * a test cross-checks the two against the same bytes.</p>
 */
public final class FileHeaders {
	private final Map<String, String> values = new LinkedHashMap<String, String>();
	private final Map<String, Integer> lineNumbers = new LinkedHashMap<String, Integer>();
	
	/**
	 * Org variant: reads leading #+TOGETL-*: keywords (case
	 * insensitive) as the file-level header region; TOGETL-FILE-ID maps to
	 * the togetl:file-id key, TOGETL-SOURCE-DIALECT to togetl:source-dialect.
	 */
	public static FileHeaders scanOrg(InputStream in) throws IOException {
		ByteArrayOutputStream buf = new ByteArrayOutputStream();
		byte[] block = new byte[4096];
		int n;
		while ((n = in.read(block)) >= 0) {
			buf.write(block, 0, n);
			if (endOfHeaderRegion(buf) >= 0) {
				break;
			}
		}
		FileHeaders headers = new FileHeaders();
		String[] lines = new String(buf.toByteArray(), StandardCharsets.UTF_8).split("\n", -1);
		for (int i = 0; i < lines.length; i++) {
			String line = lines[i].trim();
			if (line.isEmpty()) {
				break;
			}
			if (!line.startsWith("#+") && !line.startsWith("#+")) {
				break;
			}
			int colon = line.indexOf(':');
			if (colon < 0) {
				continue;
			}
			String keyword = line.substring(2, colon).trim().toUpperCase(java.util.Locale.ROOT);
			String value = line.substring(colon + 1).trim();
			String key;
			if ("TOGETL-FILE-ID".equals(keyword)) {
				key = "togetl:file-id";
			} else if ("TOGETL-SOURCE-DIALECT".equals(keyword)) {
				key = "togetl:source-dialect";
			} else {
				continue;
			}
			if (!headers.values.containsKey(key)) {
				headers.values.put(key, value);
				headers.lineNumbers.put(key, i);
			}
		}
		return headers;
	}
	
	public static FileHeaders scan(InputStream in) throws IOException {
		ByteArrayOutputStream buf = new ByteArrayOutputStream();
		byte[] block = new byte[4096];
		int n;
		while ((n = in.read(block)) >= 0) {
			buf.write(block, 0, n);
			if (endOfHeaderRegion(buf) >= 0) {
				break;
			}
		}
		return parse(new String(buf.toByteArray(), StandardCharsets.UTF_8));
	}
	
	/** Index just past the first blank line's LF, or -1 if not seen yet. */
	private static int endOfHeaderRegion(ByteArrayOutputStream buf) {
		byte[] data = buf.toByteArray();
		int lineStart = 0;
		for (int i = 0; i < data.length; i++) {
			if (data[i] != '\n') {
				continue;
			}
			if (isBlankLine(data, lineStart, i)) {
				return i + 1;
			}
			lineStart = i + 1;
		}
		return -1;
	}
	
	private static boolean isBlankLine(byte[] data, int start, int endExclusive) {
		for (int i = start; i < endExclusive; i++) {
			if (data[i] != ' ' && data[i] != '\t' && data[i] != '\r') {
				return false;
			}
		}
		return true;
	}
	
	private static FileHeaders parse(String text) {
		FileHeaders headers = new FileHeaders();
		String lastKey = null;
		int lineIndex = -1;
		for (String raw : text.split("\n", -1)) {
			lineIndex++;
			String trimmed = raw.endsWith("\r") ? raw.substring(0, raw.length() - 1) : raw;
			if (lineIndex == 0 && trimmed.startsWith("\uFEFF")) {
				trimmed = trimmed.substring(1);
			}
			if (trimmed.isEmpty()) {
				break; // a truly empty line ends the block; whitespace-only continues it
			}
			if (trimmed.startsWith("=")) {
				break; // entries begin; headers from here on belong to the entry
			}
			char first = trimmed.charAt(0);
			if (first == ' ' || first == '\t') {
				if (lastKey != null) {
					// continuation: the lexer newline-joins it into the value
					headers.values.put(lastKey,
							headers.values.get(lastKey) + "\n" + trimmed.trim());
				}
				continue;
			}
			if (first == '#') {
				continue; // sharp lines and comments are directives, not headers
			}
			String key = headerKey(trimmed);
			if (key == null) {
				break; // the authoritative parser rejects this line outright
			}
			lastKey = key;
			if (!headers.values.containsKey(key)) {
				headers.values.put(key, trimmed.substring(key.length() + 1).trim());
				headers.lineNumbers.put(key, lineIndex);
			}
		}
		return headers;
	}
	
	/** Key before the first ": " (or trailing colon), or null if none. */
	private static String headerKey(String line) {
		for (int i = 0; i < line.length(); i++) {
			if (line.charAt(i) != ':') {
				continue;
			}
			if (i + 1 == line.length()) {
				return line.substring(0, i);
			}
			char next = line.charAt(i + 1);
			if (next == ' ' || next == '\t') {
				return line.substring(0, i);
			}
			// TEF allows colons inside keys; keep looking for the delimiter.
		}
		return null;
	}
	
	public String get(String key) {
		return values.get(key);
	}
	
	/** Zero-based line index of the first occurrence of {@code key}, or -1. */
	public int getLineIndex(String key) {
		Integer lineIndex = lineNumbers.get(key);
		return lineIndex == null ? -1 : lineIndex.intValue();
	}
}
