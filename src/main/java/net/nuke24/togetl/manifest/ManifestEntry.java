package net.nuke24.togetl.manifest;

import java.util.ArrayList;
import java.util.List;

/**
 * One manifest line (plus any continuation metadata-only lines) of a
 * TSVFileManifestV1 document.
 *
 * <p>Per the spec (http://www.nuke24.net/docs/2024/TSVFileManifestV1.html)
 * tokens are tab separated and each is either a relative path (first
 * token, URI-component percent encoded), a URI (scheme prefix), or
 * metadata (":" SchemaSchema syntax). The format is M3U-compatible, so a
 * line with a single path token is legal and contentUri stays null.</p>
 */
public final class ManifestEntry {
	private final int lineIndex;
	private String rawPath; // percent-encoded as written; null when absent
	private String path; // percent-decoded; null when absent
	private String contentUri; // content-addressed URI (urn:bitprint:/urn:sha1:)
	private String locationUri; // an absolute non-hash URI (file://..., http://...) naming the filesystem entry
	private String inlineUri; // a data: URI, kept separate from identity
	private final List<Meta> metadata = new ArrayList<Meta>();
	
	/** One SchemaSchema-style `property @ value` pair from a metadata token. */
	public static final class Meta {
		public final String property; // prefix:local, e.g. "dc:modified"
		public final String value; // raw token (number, identifier, literal)
		public final int lineIndex;
		
		Meta(String property, String value, int lineIndex) {
			this.property = property;
			this.value = value;
			this.lineIndex = lineIndex;
		}
	}
	
	ManifestEntry(int lineIndex) {
		this.lineIndex = lineIndex;
	}
	
	public int getLineIndex() {
		return lineIndex;
	}
	
	public String getRawPath() {
		return rawPath;
	}
	
	public String getPath() {
		return path;
	}
	
	public void setPath(String rawPath, String decodedPath) {
		this.rawPath = rawPath;
		this.path = decodedPath;
	}
	
	public String getContentUri() {
		return contentUri;
	}
	
	public void setContentUri(String contentUri) {
		this.contentUri = contentUri;
	}
	
	public String getLocationUri() {
		return locationUri;
	}
	
	public void setLocationUri(String locationUri) {
		this.locationUri = locationUri;
	}
	
	public String getInlineUri() {
		return inlineUri;
	}
	
	public void setInlineUri(String inlineUri) {
		this.inlineUri = inlineUri;
	}
	
	/** Just the filename component of the path (no directories). */
	public String getBasename() {
		if (path == null) {
			return null;
		}
		int slash = path.lastIndexOf('/');
		return slash < 0 ? path : path.substring(slash + 1);
	}
	
	public List<Meta> getMetadata() {
		return metadata;
	}
	
	void addMetadata(List<Meta> pairs) {
		metadata.addAll(pairs);
	}
}
