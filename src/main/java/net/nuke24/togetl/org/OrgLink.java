package net.nuke24.togetl.org;

/**
 * Link marker parsed from Org text.
 */
public final class OrgLink {
	private final String target;
	private final String label;
	private final int lineIndex;
	private final int columnIndex;
	
	public OrgLink(String target, String label, int lineIndex, int columnIndex) {
		this.target = target;
		this.label = label;
		this.lineIndex = lineIndex;
		this.columnIndex = columnIndex;
	}
	
	public String getTarget() {
		return target;
	}
	
	public String getLabel() {
		return label;
	}
	
	public int getLineIndex() {
		return lineIndex;
	}
	
	public int getColumnIndex() {
		return columnIndex;
	}
}
