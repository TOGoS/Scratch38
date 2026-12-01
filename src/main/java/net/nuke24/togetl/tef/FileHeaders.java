package net.nuke24.togetl.tef;

import java.io.IOException;
import java.io.InputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * A lightweight scan of the file-level header block (S36CR-026): the
 * {@code key: value} lines at the top of a TEF document, before the first
 * blank line. {@link TEFReader} streams these to sinks as document headers,
 * but the import command needs a couple of them (dialect, file identity)
 * before choosing a dialect, so this reads just the prefix.
 *
 * <p>Only simple single-line headers are surfaced here; indented continuation
 * lines end a key's scannable form. First occurrence of a key wins. This is
 * configuration reading, not structure: the authoritative copy of these
 * headers still arrives through {@link TEFSink#documentHeader}.</p>
 */
public final class FileHeaders {
	private final Map<String, String> values = new LinkedHashMap<String, String>();
	private final Map<String, Integer> lineNumbers = new LinkedHashMap<String, Integer>();
	
	public static FileHeaders scan(InputStream in) throws IOException {
		ByteArrayOutputStream buf = new ByteArrayOutputStream();
		byte[] block = new byte[4096];
		int n;
		while ((n = in.read(block)) > 0) {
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
		int line = 0;
		for (String raw : text.split("\n", -1)) {
			line++;
			String trimmed = raw.endsWith("\r") ? raw.substring(0, raw.length() - 1) : raw;
			if (line == 1 && trimmed.startsWith("\uFEFF")) {
				trimmed = trimmed.substring(1);
			}
			if (trimmed.trim().isEmpty()) {
				break; // the header block ends at the first blank line
			}
			if (trimmed.startsWith("#")) {
				continue; // sharp lines and comments are directives, not headers
			}
			if (Character.isWhitespace(trimmed.charAt(0))) {
				continue; // continuation of a previous header value
			}
			String key = headerKey(trimmed);
			if (key == null) {
				continue; // content-shaped line; the real parser will handle it
			}
			if (!headers.values.containsKey(key)) {
				headers.values.put(key, trimmed.substring(key.length() + 1).trim());
				headers.lineNumbers.put(key, line);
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
	
	/** One-based line of the first occurrence of {@code key}, or 0. */
	public int getLine(String key) {
		Integer line = lineNumbers.get(key);
		return line == null ? 0 : line.intValue();
	}
}
