package net.nuke24.togetl.org;

/**
 * One property from an Org property drawer.
 */
public final class OrgProperty {
	private final String key;
	private final String value;
	private final int lineIndex;
	private final int columnIndex;
	
	public OrgProperty(String key, String value, int lineIndex, int columnIndex) {
		this.key = key;
		this.value = value;
		this.lineIndex = lineIndex;
		this.columnIndex = columnIndex;
	}
	
	public String getKey() {
		return key;
	}
	
	public String getValue() {
		return value;
	}
	
	public int getLineIndex() {
		return lineIndex;
	}
	
	public int getColumnIndex() {
		return columnIndex;
	}
}
