package net.nuke24.togetl.util;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.util.Optional;

import net.nuke24.togetl.SourceLocation;
import net.nuke24.togetl.ValueWithLocation;
import net.nuke24.togetl.SourcePosition;

/**
 * A pipeline stage that turns byte blocks into located lines.
 *
 * <p>Feed it {@code Optional.of(chunk)} for each block, of any size
 * (multi-byte UTF-8 sequences may straddle blocks), then
 * {@code Optional.empty()} exactly once at end of input. It emits one
 * {@code Optional.of(line)} per line - the text without its terminator,
 * located at zero-based offsets within the source name - then
 * {@code Optional.empty()}.</p>
 *
 * <p>Only LF ends a line, as in Org. A CR immediately before an LF is
 * dropped; any other CR is ordinary text. A final non-empty run without a
 * trailing LF is still emitted as a line. A leading UTF-8 BOM is
 * delivered as the U+FEFF character on the first line: byte-level facts
 * belong to the blob ({@code togetl:hasBom} on the document), and
 * parsers that care still see the mark.</p>
 */
public final class LineChunker implements Sink<byte[]> {
	private static final Charset UTF8 = Charset.forName("UTF-8");
	
	private final String sourceName; // nullable context carried into emitted locations
	private final Sink<ValueWithLocation<String>> downstream;
	private final ByteArrayOutputStream pending = new ByteArrayOutputStream();
	private int emitted;
	private boolean ended;
	
	public LineChunker(String sourceName, Sink<ValueWithLocation<String>> downstream) {
		if (downstream == null) {
			throw new IllegalArgumentException("downstream must not be null");
		}
		this.sourceName = sourceName;
		this.downstream = downstream;
	}
	
	@Override
	public void accept(Optional<byte[]> item) throws IOException {
		if (ended) {
			throw new IllegalStateException("input already ended"
					+ (sourceName == null ? "" : " for " + sourceName));
		}
		if (item.isPresent()) {
			byte[] chunk = item.get();
			int from = 0;
			for (int i = 0; i < chunk.length; i++) {
				if (chunk[i] == (byte) '\n') {
					emit(chunk, from, i - from, true);
					from = i + 1;
				}
			}
			if (from < chunk.length) {
				pending.write(chunk, from, chunk.length - from);
			}
		} else {
			if (pending.size() > 0) {
				emit(null, 0, 0, false);
			}
			ended = true;
			downstream.accept(Optional.<ValueWithLocation<String>>empty());
		}
	}
	
	private void emit(byte[] chunk, int from, int length, boolean terminated) throws IOException {
		ByteArrayOutputStream line = new ByteArrayOutputStream(pending.size() + length);
		pending.writeTo(line);
		pending.reset();
		if (length > 0) {
			line.write(chunk, from, length);
		}
		byte[] bytes = line.toByteArray();
		int textLength = bytes.length;
		if (terminated && textLength > 0 && bytes[textLength - 1] == (byte) '\r') {
			textLength--;
		}
		// Charset's constructor substitutes U+FFFD for malformed input,
		// matching InputStreamReader's behavior on the whole-buffer paths.
		String text = new String(bytes, 0, textLength, UTF8);
		downstream.accept(Optional.of(ValueWithLocation.of(
				text, SourceLocation.of(sourceName, SourcePosition.atOffset(emitted++, 0)))));
	}
}
