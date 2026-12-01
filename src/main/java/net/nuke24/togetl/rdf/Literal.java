package net.nuke24.togetl.rdf;

import java.util.Objects;
import java.util.regex.Pattern;

import net.nuke24.togetl.util.PercentCoder;

/**
 * A literal value, optionally with a datatype IRI and a MIME content type.
 *
 * <p>Serialized in TOGETLTSV as a data: URI containing percent-encoded
 * UTF-8, with the content type in the data URI's media-type position when
 * present (S36CR-18), and the datatype appended after a pipe when
 * present. e.g. {@code data:text/org,Hello%0A}. Because the type rides
 * inside a whitespace- and pipe-delimited token, it must itself contain no
 * whitespace, comma, or pipe; {@link #normalizeMediaType} is the single
 * grammar home for that constraint.</p>
 */
public final class Literal implements Node {
	// type/subtype with optional parameters; the character exclusions keep
	// the serialized token splittable (space = TSV field, comma = media
	// separator, pipe = datatype separator).
	private static final Pattern MEDIA_TYPE_PATTERN = Pattern.compile(
			"[A-Za-z0-9!#$&^_.+-]+/[A-Za-z0-9!#$&^_.+-]+(?:;[A-Za-z0-9!#$&^_.+-]+=[^\\s,|]*)*");
	
	/**
	 * Canonicalizes a MIME type for the data-URI slot: trims, and folds the
	 * conventional space around parameter semicolons ("text/plain; charset
	 * =utf-8" normalizes to "text/plain;charset=utf-8").
	 *
	 * @return the canonical form, or null if the value is not a usable media type
	 */
	public static String normalizeMediaType(String raw) {
		if (raw == null) {
			return null;
		}
		String candidate = raw.trim().replaceAll("\\s*;\\s*", ";").replaceAll("\\s*=\\s*", "=");
		if (candidate.isEmpty() || !MEDIA_TYPE_PATTERN.matcher(candidate).matches()) {
			return null;
		}
		return candidate;
	}
	
	private final String value;
	private final IRI datatype;
	private final String contentType;
	
	private Literal(String value, IRI datatype, String contentType) {
		this.value = value;
		this.datatype = datatype;
		this.contentType = contentType;
	}
	
	public static Literal of(String value) {
		return of(value, null, null);
	}
	
	public static Literal of(String value, IRI datatype) {
		return of(value, datatype, null);
	}
	
	/**
	 * A literal declaring the MIME type of its lexical content. A data URI
	 * natively carries a media type, so this is where a content type belongs
	 * for literal data, rather than in a separate statement.
	 *
	 * @throws IllegalArgumentException if contentType is neither null nor a
	 *     value {@link #normalizeMediaType} accepts
	 */
	public static Literal of(String value, IRI datatype, String contentType) {
		if (value == null) {
			throw new IllegalArgumentException("Literal value must not be null");
		}
		String normalized = null;
		if (contentType != null && !contentType.isEmpty()) {
			normalized = normalizeMediaType(contentType);
			if (normalized == null) {
				throw new IllegalArgumentException("Invalid literal media type: " + contentType);
			}
		}
		return new Literal(value, datatype, normalized);
	}
	
	public String getValue() {
		return value;
	}
	
	public IRI getDatatype() {
		return datatype;
	}
	
	public String getContentType() {
		return contentType;
	}
	
	public String getDataUri() {
		return "data:" + (contentType == null ? "" : contentType) + "," + PercentCoder.encode(value);
	}
	
	@Override
	public String toString() {
		return datatype == null ? getDataUri() : getDataUri() + "|" + datatype;
	}
	
	@Override
	public boolean equals(Object other) {
		if (!(other instanceof Literal)) return false;
		Literal that = (Literal) other;
		return value.equals(that.value)
				&& Objects.equals(datatype, that.datatype)
				&& Objects.equals(contentType, that.contentType);
	}
	
	@Override
	public int hashCode() {
		return Objects.hash(value, datatype, contentType);
	}
}
