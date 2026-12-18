package net.nuke24.togetl;


/**
 * A position qualified by the source it's relative to.
 *
 * <p>{@code sourceUri} is the source document whose bytes the position
 * indexes - or null when the fact has no source document at
 * all, e.g. a value supplied by command-line argument. It is never
 * prose: "no position" is already said by {@code position == none()},
 * and origin descriptions belong to renderers. Statement and report
 * rows carry the document-import IRI in their own source column; a
 * SourceLocation names the document, the thing whose bytes the
 * position actually counts.</p>
 */
public class SourceLocation {
	public final String sourceUri;
	public final SourcePosition position; // SourcePosition.none() when unknown
	public SourceLocation(String sourceUri, SourcePosition position) {
		this.sourceUri = sourceUri;
		this.position = position;
	}
	
	public static SourceLocation of(String sourceUri, SourcePosition pos) {
		return new SourceLocation(sourceUri, pos);
	}
	public static SourceLocation of(String sourceUri) {
		return of(sourceUri, SourcePosition.none());
	}
	
	public static final SourceLocation NONE = new SourceLocation(null, SourcePosition.none());
}
