package net.nuke24.togetl.dialect;

import java.util.EnumSet;

/**
 * One resolved interpretation of an input stream: which format's parser
 * reads it, and which dialect interprets the parse. A dialect nominally
 * pins the format (TOGProjectOrg is Org-only), but may in principle span
 * structurally similar ones - Parts reads its mapping table over both
 * TEF and manifest streams - so the pair, not the name alone, is what
 * downstream code needs. Bundling them keeps a resolved interpretation
 * from ever carrying a half-known format.
 */
public final class FormatAndDialect {
	private final Format format;
	private final String dialectName;
	
	/**
	 * @throws IllegalArgumentException when the dialect cannot read the
	 * format (the registry is the single source of that rule).
	 */
	public FormatAndDialect(Format format, String dialectName) {
		EnumSet<Format> readable = Dialects.formats(dialectName);
		if (!readable.contains(format)) {
			throw new IllegalArgumentException("dialect \"" + dialectName
					+ "\" cannot read " + format.name().toLowerCase(java.util.Locale.ROOT)
					+ " documents (it reads " + readable + ")");
		}
		this.format = format;
		this.dialectName = dialectName;
	}
	
	public Format format() {
		return format;
	}
	
	public String dialectName() {
		return dialectName;
	}
	
	/** The dialect individual IRI recorded in import provenance. */
	public String dialectUri() {
		return Dialects.uri(dialectName);
	}
	
	@Override
	public String toString() {
		return format + "/" + dialectName;
	}
	
	/**
	 * Resolves the pair from a format signal and a dialect name: a
	 * single-format dialect pins the format (overriding a weak TEF/Org
	 * signal - a stream signalled as manifest is never overridden away
	 * from one, since its #format line is an exact claim about the
	 * bytes); a multi-format dialect (Parts) defers to the signal.
	 *
	 * @throws IllegalArgumentException when the dialect cannot interpret
	 * a stream of the signalled format.
	 */
	public static FormatAndDialect resolve(Format signalled, String dialectName) {
		EnumSet<Format> readable = Dialects.formats(dialectName);
		if (signalled != Format.MANIFEST && readable.size() == 1) {
			return new FormatAndDialect(readable.iterator().next(), dialectName);
		}
		if (readable.contains(signalled)) {
			return new FormatAndDialect(signalled, dialectName);
		}
		throw new IllegalArgumentException("dialect \"" + dialectName + "\" (reads " + readable
				+ ") cannot interpret a stream signalled as "
				+ signalled.name().toLowerCase(java.util.Locale.ROOT));
	}
}
