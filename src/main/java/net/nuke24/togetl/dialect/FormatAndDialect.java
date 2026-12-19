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
	private final Dialect dialect;
	
	/**
	 * @throws IllegalArgumentException when the dialect cannot read the
	 * format (the registry is the single source of that rule).
	 */
	public FormatAndDialect(Format format, Dialect dialect) {
		EnumSet<Format> readable = dialect.getSupportedFormats();
		if (!readable.contains(format)) {
			throw new IllegalArgumentException("dialect \"" + dialect.getBasicName()
					+ "\" cannot read " + format.name().toLowerCase(java.util.Locale.ROOT)
					+ " documents (it reads " + readable + ")");
		}
		this.format = format;
		this.dialect = dialect;
	}
	
	public Format format() {
		return format;
	}
	
	public Dialect dialect() {
		return dialect;
	}
	
	/** The provenance string recorded on the import. */
	public String dialectName() {
		return dialect.getBasicName();
	}
	
	/** The dialect individual IRI recorded in import provenance. */
	public String dialectUri() {
		return dialect.getUri();
	}
	
	@Override
	public String toString() {
		return format + "/" + dialect.getBasicName();
	}
	
	// TODO: Move to some header-parsing utility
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
	public static FormatAndDialect resolve(Format explicitFormat, Format implicitFormat, Dialect dialect) {
		if (dialect == null) {
			throw new IllegalArgumentException("dialect passed to FormatAndDialect#resolve must not be null");
		}
		EnumSet<Format> supportedFormats = dialect.getSupportedFormats();
		if( explicitFormat == null ) {
			if( dialect.getSupportedFormats().size() == 1 ) {
				explicitFormat = dialect.getSupportedFormats().iterator().next();
			}
		}
		if( explicitFormat != null ) {
			if( !supportedFormats.contains(explicitFormat) ) {
				throw new IllegalArgumentException(
					"dialect \"" + dialect.getBasicName() + "\" (reads " + supportedFormats + ") " +
					"cannot interpret a stream signalled as " + explicitFormat.name().toLowerCase(java.util.Locale.ROOT)
				);
			}
			return new FormatAndDialect(explicitFormat, dialect);
		}
		if( implicitFormat != null ) {
			if( supportedFormats.contains(implicitFormat) ) {
				return new FormatAndDialect(implicitFormat, dialect);
			}
		}
		throw new IllegalArgumentException("Couldn't determine valid format given explicit format="+explicitFormat+", implicit format="+implicitFormat+", dialect="+dialect);
	}
}
