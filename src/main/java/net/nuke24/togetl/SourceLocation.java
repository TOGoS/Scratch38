package net.nuke24.togetl;

import net.nuke24.togetl.rdf.Location;

public class SourceLocation {
	public final String sourceName; // Nullable for unknown
	public final Location position; // Location.NONE when unknown
	public SourceLocation(String sourceName, Location position) {
		this.sourceName = sourceName;
		this.position = position;
	}
	
	public static SourceLocation of(String sourceName, Location pos) {
		return new SourceLocation(sourceName, pos);
	}
	public static SourceLocation of(String sourceName) {
		return of(sourceName, Location.none());
	}
	
	public static final SourceLocation NONE = new SourceLocation(null, Location.none());
}
