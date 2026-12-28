package net.nuke24.togetl.org;

/**
 * Timestamp marker parsed from Org text. The {@code [...]} / {@code <...>}
 * wrapper is notation, stripped here; the model carries the content.
 */
public final class OrgTimestamp {
	private final String text;
	private final boolean active;
	private final int lineIndex;
	private final int columnIndex;
	
	public OrgTimestamp(String wrappedText, int lineIndex, int columnIndex) {
		this.active = wrappedText.startsWith("<");
		String t = wrappedText;
		if (!t.isEmpty() && (t.charAt(0) == '[' || t.charAt(0) == '<')) {
			t = t.substring(1);
		}
		if (!t.isEmpty() && (t.charAt(t.length() - 1) == ']' || t.charAt(t.length() - 1) == '>')) {
			t = t.substring(0, t.length() - 1);
		}
		this.text = t;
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
		return active;
	}
	
	public int getLineIndex() {
		return lineIndex;
	}
	
	public int getColumnIndex() {
		return columnIndex;
	}
}
