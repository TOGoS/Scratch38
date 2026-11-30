package net.nuke24.togetl.rdf;

import java.util.Objects;

import net.nuke24.togetl.util.PercentCoder;

/**
 * A literal value, optionally with a datatype IRI and a MIME content type.
 *
 * <p>Serialized in TOGETLTSV as a data: URI containing percent-encoded
 * UTF-8, with the content type in the data URI's media-type position when
 * present (S36CR-18), and the datatype appended after a pipe when
 * present. e.g. {@code data:text/org,Hello%0A}.</p>
 */
public final class Literal implements Node {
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
	 */
	public static Literal of(String value, IRI datatype, String contentType) {
		if (value == null) {
			throw new IllegalArgumentException("Literal value must not be null");
		}
		return new Literal(
				value,
				datatype,
				contentType == null || contentType.isEmpty() ? null : contentType);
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
