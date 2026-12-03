package net.nuke24.togetl.dialect;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.nuke24.togetl.ident.Identifiers;
import net.nuke24.togetl.mapping.MappingTable;
import net.nuke24.togetl.mapping.MappingTEFDialect;

/**
 * Available TEF dialects. Explicit selection is an MVP requirement; automatic
 * detection is a post-MVP idea.
 */
public final class Dialects {
	public static final String PARTS = "parts";
	public static final String NAMESPACES = "namespaces";
	public static final String BINTYPES = "bintypes";
	
	/** File-level header declaring the document's registered source-file entity (S36CR-026). */
	public static final String HEADER_FILE_ID = "togetl:file-id";
	/** File-level header declaring the dialect the document is meant to be read with. */
	public static final String HEADER_SOURCE_DIALECT = "togetl:source-dialect";
	
	private static final List<String> NAMES =
			Arrays.asList(GenericTEFDialect.NAME, PARTS, NAMESPACES, BINTYPES);
			
	private Dialects() {
	}
	
	public static TEFDialect byName(String name) {
		// Every registered name other than generic is a mappings/<name>.tsv table.
		if (GenericTEFDialect.NAME.equals(name)) {
			return new GenericTEFDialect();
		}
		if (PARTS.equals(name) || NAMESPACES.equals(name) || BINTYPES.equals(name)) {
			return new MappingTEFDialect(name, MappingTable.load(name));
		}
		throw new IllegalArgumentException(
				"Unknown dialect: " + name + " (expected one of " + NAMES + ")");
	}
	
	/**
	 * Normalizes any accepted dialect spelling — short name or URI — to the
	 * short name. Single home for the name/URI question (S36CR-26 review).
	 */
	public static String resolve(String nameOrUri) {
		if (nameOrUri == null) {
			throw new IllegalArgumentException("dialect must not be null");
		}
		String value = nameOrUri.trim();
		if (value.indexOf(':') < 0) {
			if (NAMES.contains(value)) {
				return value;
			}
			throw new IllegalArgumentException(
					"Unknown dialect: " + value + " (expected one of " + NAMES + ")");
		}
		return nameForUri(value);
	}
	
	// Naming (S36CR-34 rounds 10->11): individual NAMES are capitalized
	// (owner habit; "Parts", "BinTypes"), while directory segments take no
	// enforced plural/singular rule - the togetl: infrastructure directories
	// are singular (source:, dialect:, document-import:) and owner-named
	// spaces keep their chosen spelling (notes:, prints:, thingies:).
	// The lowercase machine token stays the filename/CLI/short-header
	// spelling; this map holds display names for URI minting.
	private static final Map<String, String> INDIVIDUALS = new LinkedHashMap<String, String>();
	static {
		INDIVIDUALS.put(PARTS, "Parts");
		INDIVIDUALS.put(NAMESPACES, "Namespaces");
		INDIVIDUALS.put(BINTYPES, "BinTypes");
	}
	
	/** The canonical IRI for a dialect, e.g. {@code tag:...:togetl:dialect:BinTypes}. */
	public static String uri(String name) {
		String individual = INDIVIDUALS.get(name);
		return Identifiers.mint("dialect", individual != null ? individual : name);
	}
	
	/** The short name a dialect IRI resolves to (legacy lowercase URIs too). */
	public static String nameForUri(String uri) {
		for (String name : NAMES) {
			if (uri(name).equals(uri)) {
				return name;
			}
			if (("tag:nuke24.net,2026-11:togetl:dialect:" + name).equals(uri)) {
				return name;
			}
		}
		throw new IllegalArgumentException("Unknown dialect URI: " + uri);
	}
	
	public static List<String> names() {
		return NAMES;
	}
}
