package net.nuke24.togetl.tef;

import net.nuke24.togetl.SourcePosition;

/**
 * A half-open byte span with start and end zero-based line/column offsets.
 *
 * <p>Columns are counted in bytes, not Unicode code points. That keeps span
 * computation cheap and deterministic; the source files are overwhelmingly
 * ASCII, and the line number is what matters most for provenance.</p>
 */
public final class TEFSpan {
	public static final TEFSpan NONE = new TEFSpan(-1, -1, 0, 0, 0, 0);
	
	public final long byteStart;
	public final long byteEnd;
	public final int startLineOffset;
	public final int startColumnOffset;
	public final int endLineOffset;
	public final int endColumnOffset;
	
	public TEFSpan(
			long byteStart,
			long byteEnd,
			int startLineOffset,
			int startColumnOffset,
			int endLineOffset,
			int endColumnOffset
	) {
		this.byteStart = byteStart;
		this.byteEnd = byteEnd;
		this.startLineOffset = startLineOffset;
		this.startColumnOffset = startColumnOffset;
		this.endLineOffset = endLineOffset;
		this.endColumnOffset = endColumnOffset;
	}
	
	public static TEFSpan point(long byteOffset, int lineOffset, int columnOffset) {
		return new TEFSpan(byteOffset, byteOffset, lineOffset, columnOffset, lineOffset, columnOffset);
	}
	
	public static TEFSpan join(TEFSpan start, TEFSpan end) {
		if (start == null || start == NONE) return end == null ? NONE : end;
		if (end == null || end == NONE) return start;
		return new TEFSpan(
				start.byteStart,
				end.byteEnd,
				start.startLineOffset,
				start.startColumnOffset,
				end.endLineOffset,
				end.endColumnOffset);
	}
	
	public SourcePosition toLocation() {
		if (this == NONE || startLineOffset < 0 || startColumnOffset < 0) {
			return SourcePosition.none();
		}
		if (startLineOffset == endLineOffset && startColumnOffset == endColumnOffset) {
			return SourcePosition.atOffset(startLineOffset, startColumnOffset);
		}
		return SourcePosition.spanOffsets(startLineOffset, startColumnOffset, endLineOffset, endColumnOffset);
	}
	
	@Override
	public String toString() {
		if (this == NONE) return "-";
		return "l" + startLineOffset + "c" + startColumnOffset + "...l" + endLineOffset + "c" + endColumnOffset
				+ "@" + byteStart + ".." + byteEnd;
	}
}
