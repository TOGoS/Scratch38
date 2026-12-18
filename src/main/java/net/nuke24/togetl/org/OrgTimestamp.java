package net.nuke24.togetl.org;

/**
 * Timestamp marker parsed from Org text.
 */
public final class OrgTimestamp {
	private final String text;
	private final int lineIndex;
	private final int columnIndex;
	
	public OrgTimestamp(String text, int lineIndex, int columnIndex) {
		this.text = text;
		this.lineIndex = lineIndex;
		this.columnIndex = columnIndex;
	}
	
	public String getText() {
		return text;
	}
	
	/**
	 * Active timestamps are written {@code <...>}; inactive ones {@code [...]}.
	 */
	public boolean isActive() {
		return text.startsWith("<");
	}
	
	public int getLineIndex() {
		return lineIndex;
	}
	
	public int getColumnIndex() {
		return columnIndex;
	}
}
