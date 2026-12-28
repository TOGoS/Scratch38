package net.nuke24.togetl.mapping;

import net.nuke24.togetl.SourcePosition;

/**
 * One key/value line of a {@link MappedEntry} - the format-neutral form of
 * TEF's header line. Bridge dialects (org, manifest) construct these
 * directly; the TEF front end converts parsed headers into them.
 */
public final class MappedField {
	private final String key;
	private final String value;
	private final SourcePosition position;
	
	public MappedField(String key, String value, SourcePosition position) {
		this.key = key;
		this.value = value;
		this.position = position == null ? SourcePosition.none() : position;
	}
	
	public String getKey() {
		return key;
	}
	
	public String getValue() {
		return value;
	}
	
	public SourcePosition getPosition() {
		return position;
	}
}
