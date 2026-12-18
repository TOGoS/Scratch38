package net.nuke24.togetl.org;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * An Org table, optionally associated with the affiliated keywords that
 * immediately precede it ({@code #+NAME}/{@code #+TBLNAME},
 * {@code #+CAPTION}, {@code #+LABEL}, {@code #+ATTR_*}) and the
 * {@code #+TBLFM} directives that immediately follow it.
 */
public final class OrgTable {
	private final String name;
	private final String caption;
	private final String label;
	private final List<String> attributes;
	private final List<String> formulas = new ArrayList<String>();
	private final int lineIndex;
	private final int headingIndex;
	private final List<OrgTableRow> rows = new ArrayList<OrgTableRow>();
	private int lastAttachedLine;
	private int lastRowLine;
	
	public OrgTable(
			String name,
			String caption,
			String label,
			List<String> attributes,
			int lineIndex,
			int headingIndex
	) {
		this.name = name;
		this.caption = caption;
		this.label = label;
		this.attributes = Collections.unmodifiableList(new ArrayList<String>(attributes));
		this.lineIndex = lineIndex;
		this.headingIndex = headingIndex;
		this.lastAttachedLine = lineIndex;
		this.lastRowLine = lineIndex;
	}
	
	public String getName() {
		return name;
	}
	
	public String getCaption() {
		return caption;
	}
	
	/** The {@code #+LABEL:} value, if one was adjacent to this table. */
	public String getLabel() {
		return label;
	}
	
	/** Adjacent preceding {@code #+ATTR_*:} directives, as "KEYWORD: value". */
	public List<String> getAttributes() {
		return attributes;
	}
	
	/**
	 * Values of adjacent following {@code #+TBLFM:} lines, in source order.
	 * Org concatenates multi-line formulas when they are chained.
	 */
	public List<String> getFormulas() {
		return Collections.unmodifiableList(formulas);
	}
	
	public int getLineIndex() {
		return lineIndex;
	}
	
	/** Index of the enclosing heading, or -1 before the first heading. */
	public int getHeadingIndex() {
		return headingIndex;
	}
	
	public List<OrgTableRow> getRows() {
		return Collections.unmodifiableList(rows);
	}
	
	public void addRow(OrgTableRow row) {
		rows.add(row);
		lastAttachedLine = row.getLineIndex();
		lastRowLine = row.getLineIndex();
	}
	
	/** Attaches one {@code #+TBLFM:} value and extends the attachment span. */
	public void addFormula(String value, int lineIndex) {
		formulas.add(value);
		lastAttachedLine = lineIndex;
	}
	
	/** Line of the last row or attached formula; TBLFM adjacency is measured against it. */
	public int getLastAttachedLine() {
		return lastAttachedLine;
	}
	
	/** Line of the last row; a row not adjacent to it starts a new table. */
	public int getLastRowLine() {
		return lastRowLine;
	}
	
	public int getWidth() {
		int width = 0;
		for (OrgTableRow row : rows) {
			width = Math.max(width, row.getCellCount());
		}
		return width;
	}
}
