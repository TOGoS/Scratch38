package net.nuke24.togetl;


public class SourceLocation {
	public final String sourceName; // Nullable for unknown
	public final SourcePosition position; // SourcePosition.none() when unknown
	public SourceLocation(String sourceName, SourcePosition position) {
		this.sourceName = sourceName;
		this.position = position;
	}
	
	public static SourceLocation of(String sourceName, SourcePosition pos) {
		return new SourceLocation(sourceName, pos);
	}
	public static SourceLocation of(String sourceName) {
		return of(sourceName, SourcePosition.none());
	}
	
	public static final SourceLocation NONE = new SourceLocation(null, SourcePosition.none());
}
