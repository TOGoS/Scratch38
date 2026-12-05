package net.nuke24.togetl.dialect;

import net.nuke24.togetl.Namespaces;
import net.nuke24.togetl.rdf.IRI;
import net.nuke24.togetl.rdf.Literal;
import net.nuke24.togetl.rdf.Node;

/**
 * The TSVFileManifestV1 spec fixes the meaning of three conventional
 * metadata prefixes (dc:, bz:, ccouch:); everything else stays a raw pair
 * literal in the generic harvest. (http://www.nuke24.net/docs/2024/TSVFileManifestV1.html)
 */
final class ManifestMetadata {
	private ManifestMetadata() {
	}
	
	/** What a metadata pair is really about. */
	enum Target {
		/** derivable from the blob itself (length of those bytes) */
		BLOB,
		/** an observation about the filesystem entry (mtime, inode) */
		ENTRY
	}
	
	static Target targetFor(String property) {
		if ("bz:fileLength".equals(property)) {
			// the content's byte count is intrinsic to the content
			return Target.BLOB;
		}
		return Target.ENTRY;
	}
	
	static IRI expandPredicate(String property) {
		if ("dc:modified".equals(property)) {
			return Namespaces.DCTERMS_MODIFIED;
		}
		if ("bz:fileLength".equals(property)) {
			return Namespaces.BZ_FILE_LENGTH;
		}
		if ("ccouch:fileNodeId".equals(property)) {
			return Namespaces.CCOUCH_FILE_NODE_ID;
		}
		return null;
	}
	
	/** JSON-style number tokens become xsd:integer; anything else plain. */
	static Node parseValue(String raw) {
		String value = raw.trim();
		if (value.matches("-?\\d+")) {
			return Literal.of(value, Namespaces.XSD_INTEGER);
		}
		return Literal.of(value);
	}
}
