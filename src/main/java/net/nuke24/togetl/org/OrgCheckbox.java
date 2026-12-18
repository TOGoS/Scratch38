package net.nuke24.togetl.org;

/**
 * Checkbox marker parsed from Org text.
 */
public final class OrgCheckbox {
	private final String state;
	private final int lineIndex;
	private final int columnIndex;
	
	public OrgCheckbox(String state, int lineIndex, int columnIndex) {
		this.state = state;
		this.lineIndex = lineIndex;
		this.columnIndex = columnIndex;
	}
	
	public String getState() {
		return state;
	}
	
	public int getLineIndex() {
		return lineIndex;
	}
	
	public int getColumnIndex() {
		return columnIndex;
	}
}
