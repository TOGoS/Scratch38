package net.nuke24.togetl.org;

/**
 * A structural problem found while parsing an Org document.
 *
 * <p>Severity distinguishes "the input is wrong" from "parsing gave up":
 * an unclosed or malformed construct is an {@link Severity#ERROR} even
 * though the parser continues past it, so one pass can surface every
 * problem for fixing the source file.</p>
 */
public final class OrgDiagnostic {
	public enum Severity {
		/** Suspicious input that parsing is willing to accept. */
		WARNING,
		/** Malformed syntax in the source material. */
		ERROR
	}
	
	private final int lineIndex;
	private final String message;
	private final Severity severity;
	
	public OrgDiagnostic(int lineIndex, String message) {
		this(lineIndex, message, Severity.ERROR);
	}
	
	public OrgDiagnostic(int lineIndex, String message, Severity severity) {
		this.lineIndex = lineIndex;
		this.message = message;
		this.severity = severity;
	}
	
	public int getLineIndex() {
		return lineIndex;
	}
	
	public String getMessage() {
		return message;
	}
	
	public Severity getSeverity() {
		return severity;
	}
}
