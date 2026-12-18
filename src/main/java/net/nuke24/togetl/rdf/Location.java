package net.nuke24.togetl.rdf;

import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * TODO: Move out of 'rdf', rename to indicate 'just the position *within* the document';
 * {@link net.nuke24.togetl.SourceLocation} contains both, and can probably
 * replace this for most uses.
 * 
 * A position or span in a source document.
 *
 * <p>Line and column are stored and emitted as zero-based offsets:
 * "l(line)c(column)", spans as "start...end". The one-based display form
 * "L(line)C(column)" remains accepted as input, converted on parse; prose
 * should render "line " + (offset + 1). Byte offsets are, and always were,
 * zero-based ("b(offset)").</p>
 */
public final class Location {
	private static final Pattern LINE_COLUMN =
		Pattern.compile("([Ll])(\\d+)[Cc](\\d+)(?:\\.\\.\\.([Ll])(\\d+)[Cc](\\d+))?");
	private static final Pattern BYTE_OFFSET =
		Pattern.compile("b(\\d+)(?:\\.\\.\\.b(\\d+))?");
			
	private static final Location NONE =
		new Location(null, null, null, null, null, null);
	
	// All line/column fields are zero-based offsets; byte offsets too.
	private final Integer lineOffset;
	private final Integer columnOffset;
	private final Integer endLineOffset;
	private final Integer endColumnOffset;
	private final Long byteOffset;
	private final Long endByteOffset;
	
	private Location(
		Integer lineOffset,
		Integer columnOffset,
		Integer endLineOffset,
		Integer endColumnOffset,
		Long byteOffset,
		Long endByteOffset
	) {
		this.lineOffset = lineOffset;
		this.columnOffset = columnOffset;
		this.endLineOffset = endLineOffset;
		this.endColumnOffset = endColumnOffset;
		this.byteOffset = byteOffset;
		this.endByteOffset = endByteOffset;
	}
	
	public static Location none() { return NONE; }
	
	/** Zero-based line and column offsets. */
	public static Location atOffset(int lineOffset, int columnOffset) {
		checkNonNegative(lineOffset, "lineOffset");
		checkNonNegative(columnOffset, "columnOffset");
		return new Location(
		        Integer.valueOf(lineOffset), Integer.valueOf(columnOffset),
			null, null, null, null
	        );
	}
	
	/** Zero-based line and column offsets, spanning to the given end. */
	public static Location spanOffsets(
		int startLineOffset,
		int startColumnOffset,
		int endLineOffset,
		int endColumnOffset
	) {
		checkNonNegative(startLineOffset, "lineOffset");
		checkNonNegative(startColumnOffset, "columnOffset");
		checkNonNegative(endLineOffset, "endLineOffset");
		checkNonNegative(endColumnOffset, "endColumnOffset");
		return new Location(
			Integer.valueOf(startLineOffset), Integer.valueOf(startColumnOffset),
			Integer.valueOf(endLineOffset), Integer.valueOf(endColumnOffset),
			null, null
		);
	}
	
	private static Location byteOffset(long offset) {
		if (offset < 0) throw new IllegalArgumentException("offset must be >= 0");
		return new Location(null, null, null, null, Long.valueOf(offset), null);
	}
	
	public static Location byteSpan(long start, long end) {
		if (start < 0 || end < start) throw new IllegalArgumentException("invalid byte span");
		return new Location(null, null, null, null, Long.valueOf(start), Long.valueOf(end));
	}
	
	public static Location parse(String text) {
		if ("-".equals(text)) {
			return NONE;
		}
		Matcher m = LINE_COLUMN.matcher(text);
		if (m.matches()) {
			int startLine = Integer.parseInt(m.group(2));
			int startColumn = Integer.parseInt(m.group(3));
			if ("L".equals(m.group(1))) {
				startLine--;
				startColumn--;
			}
			if (m.group(4) == null) {
				return atOffset(startLine, startColumn);
			}
			int endLine = Integer.parseInt(m.group(5));
			int endColumn = Integer.parseInt(m.group(6));
			if ("L".equals(m.group(4))) {
				endLine--;
				endColumn--;
			}
			return spanOffsets(startLine, startColumn, endLine, endColumn);
		}
		m = BYTE_OFFSET.matcher(text);
		if (m.matches()) {
			long start = Long.parseLong(m.group(1));
			if (m.group(2) == null) {
				return byteOffset(start);
			}
			return byteSpan(start, Long.parseLong(m.group(2)));
		}
		throw new IllegalArgumentException("Invalid location: " + text);
	}
	
	private static void checkNonNegative(int value, String what) {
		if (value < 0) throw new IllegalArgumentException(what + " must be >= 0");
	}
	
    	public boolean isNone() { return this == NONE; }
	
	/** The zero-based line offset, or null for {@link #none()}. */
	public Integer getLineOffset() { return lineOffset; }
        
	public @Override String toString() {
		if( lineOffset != null ) {
			String start = "l" + lineOffset + "c" + columnOffset;
			return
			    endLineOffset == null ? start :
			    start + "...l" + endLineOffset + "c" + endColumnOffset;
		}
		if( byteOffset != null ) {
			String start = "b" + byteOffset;
			return
			    endByteOffset == null ? start :
			    start + "...b" + endByteOffset;
		}
		assert isNone();
		return "-";
	}
	
	public @Override boolean equals(Object other) {
		if( !(other instanceof Location) ) return false;
		Location that = (Location)other;
		return (
			Objects.equals(lineOffset, that.lineOffset) &&
			Objects.equals(columnOffset, that.columnOffset) &&
			Objects.equals(endLineOffset, that.endLineOffset) &&
			Objects.equals(endColumnOffset, that.endColumnOffset) &&
			Objects.equals(byteOffset, that.byteOffset) &&
			Objects.equals(endByteOffset, that.endByteOffset)
		);
	}
	
	public @Override int hashCode() {
		return Objects.hash(
		        lineOffset, columnOffset, endLineOffset, endColumnOffset,
			byteOffset, endByteOffset
	        );
	}
}
