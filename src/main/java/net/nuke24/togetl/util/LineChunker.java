package net.nuke24.togetl.util;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.util.Optional;

/**
 * A pipeline stage that turns byte blocks into text lines.
 *
 * <p>Feed it {@code Optional.of(chunk)} for each block, of any size
 * (multi-byte UTF-8 sequences may straddle blocks), then
 * {@code Optional.empty()} exactly once at end of input. It emits one
 * {@code Optional.of(line)} per line to the downstream sink, then
 * {@code Optional.empty()}.</p>
 *
 * <p>Only LF ends a line, as in Org. A CR immediately before an LF is
 * dropped; any other CR is ordinary text. A final non-empty run without a
 * trailing LF is still emitted as a line. Lines carry zero-based numbers
 * starting at the constructor's {@code line0Offset}, so a stage fed a
 * region of a file can report the file's own numbering. A leading UTF-8
 * BOM is delivered as the U+FEFF character on the first line: byte-level
 * facts belong to the blob ({@code togetl:hasBom} on the document), and
 * parsers that care still see the mark.</p>
 */
public final class LineChunker implements Sink<byte[]> {
	private static final Charset UTF8 = Charset.forName("UTF-8");
	
	// TODO: This can be subsumed by ValueWithLocation.
	/** One numbered line of text, without its terminator. */
	public static final class Line {
		/** Zero-based, offset by the chunker's line0Offset. */
		public final int number;
		public final String text;
		
		public Line(int number, String text) {
			this.number = number;
			this.text = text;
		}
	}
	
	private final String filename;
	private final int line0Offset;
	private final Sink<Line> downstream;
	private final ByteArrayOutputStream pending = new ByteArrayOutputStream();
	private int emitted;
	private boolean ended;
	
	/**
	 * @param filename context for downstream diagnostics (may be null)
	 * @param line0Offset added to zero-based line numbers
	 */
	public LineChunker(String filename, int line0Offset, Sink<Line> downstream) {
		if (downstream == null) {
			throw new IllegalArgumentException("downstream must not be null");
		}
		this.filename = filename;
		this.line0Offset = line0Offset;
		this.downstream = downstream;
	}
	
	/** The file these lines came from, for diagnostics; may be null. */
	public String getFilename() {
		return filename;
	}
	
	@Override
	public void accept(Optional<byte[]> item) throws IOException {
		if (ended) {
			throw new IllegalStateException("input already ended"
					+ (filename == null ? "" : " for " + filename));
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
			downstream.accept(Optional.<Line>empty());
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
		downstream.accept(Optional.of(new Line(line0Offset + emitted++, text)));
	}
}
