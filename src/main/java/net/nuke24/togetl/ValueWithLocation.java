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
	public static <V> ValueWithLocation<V> of(V val, String locationDescription) {
		return of(val, SourceLocation.of(locationDescription));
	}
	public static <V> ValueWithLocation<V> of(V val) {
		return of(val, SourceLocation.NONE);
	}
	
	public static <V> V valueOf(ValueWithLocation<V> vwl) {
		return vwl == null ? null : vwl.value;
	}
}
