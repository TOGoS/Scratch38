package net.nuke24.togetl.org;

/**
 * A {@code #+NAME: value} style directive in an Org document.
 */
public final class OrgDirective {
	private final String name;
	private final String value;
	private final int lineIndex;
	private final int columnIndex;
	private final int headingIndex;
	
	public OrgDirective(String name, String value, int lineIndex, int columnIndex, int headingIndex) {
		this.name = name;
		this.value = value;
		this.lineIndex = lineIndex;
		this.columnIndex = columnIndex;
		this.headingIndex = headingIndex;
	}
	
	public String getName() {
		return name;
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
	
	/** Index of the enclosing heading, or -1 before the first heading. */
	public int getHeadingIndex() {
		return headingIndex;
	}
}
