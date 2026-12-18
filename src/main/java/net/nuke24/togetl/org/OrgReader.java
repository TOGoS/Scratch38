package net.nuke24.togetl.org;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

import net.nuke24.togetl.util.LineChunker;
import net.nuke24.togetl.util.Sink;

/**
 * Entry points for reading Org documents.
 *
 * <p>These methods pull text from a source in chunks and push it through
 * {@link OrgLineSplitter} into an {@link OrgParser}. Code that already has
 * lines can push them into an {@code OrgParser} directly, as described there.</p>
 */
public final class OrgReader {
	private static final int CHUNK_SIZE = 8192;
	
	private OrgReader() {
	}
	
	public static OrgDocument read(byte[] bytes) {
		try (Reader reader = new InputStreamReader(
				new ByteArrayInputStream(bytes), StandardCharsets.UTF_8)) {
			return read(reader);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
	}
	
	/**
	 * Returns a stage that takes an Org document's bytes in blocks of any
	 * size, ending with {@code Optional.empty()}, and feeds the parser line
	 * by line; the document is then read from {@code parser.document()}.
	 */
	public static Sink<byte[]> feeding(final OrgParser parser, String filename) {
		Sink<LineChunker.Line> lines = new Sink<LineChunker.Line>() {
			@Override
			public void accept(Optional<LineChunker.Line> line) {
				parser.accept(line.isPresent()
						? Optional.of(line.get().text)
						: Optional.<String>empty());
			}
		};
		final LineChunker chunker = new LineChunker(filename, 0, lines);
		return new Sink<byte[]>() {
			@Override
			public void accept(Optional<byte[]> item) throws IOException {
				chunker.accept(item);
			}
		};
	}
	
	public static OrgDocument read(Reader reader) throws IOException {
		OrgParser parser = new OrgParser();
		OrgLineSplitter splitter = new OrgLineSplitter(parser);
		char[] chunk = new char[CHUNK_SIZE];
		int count;
		while ((count = reader.read(chunk)) >= 0) {
			splitter.accept(Optional.of(new String(chunk, 0, count)));
		}
		splitter.accept(Optional.empty());
		return parser.document();
	}
}
