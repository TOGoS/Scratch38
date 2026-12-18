package net.nuke24.togetl;

public class ValueWithLocation<V> {
	public final V value;
	public final SourceLocation location;
	public ValueWithLocation(V val, SourceLocation loc) {
		this.value = val;
		this.location = loc;
	}
	
	public static <V> ValueWithLocation<V> of(V val, SourceLocation loc) {
		return new ValueWithLocation<V>(val, loc);
	}
	/** For facts with no source document, e.g. command-line arguments. */
	public static <V> ValueWithLocation<V> of(V val) {
		return of(val, SourceLocation.NONE);
	}
	
	/** The position, or none: tolerates nulls at every nesting level. */
	public static SourcePosition positionOrNone(ValueWithLocation<?> vwl) {
		return vwl == null || vwl.location == null || vwl.location.position == null
				? SourcePosition.none() : vwl.location.position;
	}
	
	public static <V> V valueOf(ValueWithLocation<V> vwl) {
		return vwl == null ? null : vwl.value;
	}
}
