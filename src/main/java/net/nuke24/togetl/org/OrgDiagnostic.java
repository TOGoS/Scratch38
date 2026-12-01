package net.nuke24.togetl.org;

/**
 * A structural problem found while parsing an Org document.
 *
 * <p>Severity distinguishes "the input is wrong" from "parsing gave up":
 * an unclosed or malformed construct is an {@link Severity#ERROR} even
 * though the parser continues past it, so one pass can surface every
 * problem for fixing the source file (S36CR-016).</p>
 */
public final class OrgDiagnostic {
	public enum Severity {
		/** Suspicious input that parsing is willing to accept. */
		WARNING,
		/** Malformed syntax in the source material. */
		ERROR
	}
	
	private final int line;
	private final String message;
	private final Severity severity;
	
	public OrgDiagnostic(int line, String message) {
		this(line, message, Severity.ERROR);
	}
	
	public OrgDiagnostic(int line, String message, Severity severity) {
		this.line = line;
		this.message = message;
		this.severity = severity;
	}
	
	public int getLine() {
		return line;
	}
	
	public String getMessage() {
		return message;
	}
	
	public Severity getSeverity() {
		return severity;
	}
}
