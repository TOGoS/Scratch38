package net.nuke24.togetl.dialect;

import java.util.ArrayList;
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
	public static final String PROJECTS = "projects";
	public static final String ORDERS = "orders";
	public static final String STAINEDITEMS = "staineditems";
	public static final String PLANTS = "plants";
	public static final String GENERIC_ORG = "generic-org";
	public static final String GENERIC_MANIFEST = "generic-manifest";
	public static final String DPRINTINGLOG = "3dprintinglog";
	
	/** File-level header declaring the document's registered source-file entity (S36CR-026). */
	public static final String HEADER_FILE_ID = "togetl:file-id";
	/** File-level header declaring the dialect the document is meant to be read with. */
	public static final String HEADER_SOURCE_DIALECT = "togetl:source-dialect";
	
	private static final List<String> NAMES =
			Arrays.asList(GenericTEFDialect.NAME, PARTS, NAMESPACES, BINTYPES, PROJECTS, ORDERS, STAINEDITEMS, PLANTS);
			
	private Dialects() {
	}
	
	public static TEFDialect byName(String name) {
		// Every registered name other than generic is a mappings/<name>.tsv table.
		if (GenericTEFDialect.NAME.equals(name)) {
			return new GenericTEFDialect();
		}
		if (PARTS.equals(name) || NAMESPACES.equals(name) || BINTYPES.equals(name)
				|| PROJECTS.equals(name) || ORDERS.equals(name)
				|| STAINEDITEMS.equals(name) || PLANTS.equals(name)) {
			return new MappingTEFDialect(name, MappingTable.load(name));
		}
		throw new IllegalArgumentException(
				"Unknown dialect: " + name + " (expected one of " + NAMES + ")");
	}
	
	/**
	 * Org dialects (S36CR-42): separate registry; mapping-table dialects for
	 * org will register here as they gain tables (e.g. 3DPrintingLog).
	 */
	public static net.nuke24.togetl.dialect.OrgDialect orgByName(String name) {
		if (GENERIC_ORG.equals(name) || GenericTEFDialect.NAME.equals(name)) {
			return new GenericOrgDialect();
		}
		if (DPRINTINGLOG.equals(name)) {
			return new MappingOrgDialect(name, MappingTable.load(name));
		}
		throw new IllegalArgumentException("Unknown org dialect: " + name);
	}
	
	public static boolean isKnownOrg(String name) {
		return GENERIC_ORG.equals(name) || GenericTEFDialect.NAME.equals(name)
				|| DPRINTINGLOG.equals(name);
	}
	
	/**
	 * Manifest dialects (S36CR-44): same family-lookup pattern as org. The
	 * "parts" name double-duty is intentional: --dialect=parts over a
	 * manifest file reads it through the parts mapping table via the
	 * part-rendering scan, exactly like over parts TEF.
	 */
	public static ManifestDialect manifestByName(String name) {
		if (GENERIC_MANIFEST.equals(name) || GenericTEFDialect.NAME.equals(name)) {
			return new GenericManifestDialect();
		}
		if (PARTS.equals(name)) {
			return new PartRenderingsManifestDialect(name, MappingTable.load(name));
		}
		throw new IllegalArgumentException("Unknown manifest dialect: " + name);
	}
	
	public static boolean isKnownManifest(String name) {
		return GENERIC_MANIFEST.equals(name) || GenericTEFDialect.NAME.equals(name)
				|| PARTS.equals(name);
	}
	
	/** All dialect names across both formats, for URI round-tripping. */
	public static List<String> allNames() {
		List<String> all = new ArrayList<String>(NAMES);
		all.add(GENERIC_ORG);
		all.add(DPRINTINGLOG);
		all.add(GENERIC_MANIFEST);
		return all;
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
	
	// Naming (S36CR-34 round 12, settled): top-level INDIVIDUAL directories
	// are plural segments (dialects:, sources:, notes:, observations:) -
	// a class name is never plural, so this structurally distinguishes the
	// type space from the individual space. Irregular/plural-less names are
	// chosen deliberately and registered in vocab, not derived. Individual
	// names are capitalized (owner habit); lowercase machine tokens (file
	// names, CLI, short header forms) are unaffected. Sub-key segments
	// (thingies:procedure:<slug>) are internal key grammar, not directories.
	private static final Map<String, String> INDIVIDUALS = new LinkedHashMap<String, String>();
	static {
		INDIVIDUALS.put(PARTS, "Parts");
		INDIVIDUALS.put(NAMESPACES, "Namespaces");
		INDIVIDUALS.put(BINTYPES, "BinTypes");
		INDIVIDUALS.put(PROJECTS, "Projects");
		INDIVIDUALS.put(ORDERS, "Orders");
		INDIVIDUALS.put(STAINEDITEMS, "StainedItems");
		INDIVIDUALS.put(PLANTS, "Plants");
		INDIVIDUALS.put(GENERIC_ORG, "GenericOrg");
		INDIVIDUALS.put(GENERIC_MANIFEST, "GenericManifest");
		INDIVIDUALS.put(DPRINTINGLOG, "3DPrintingLog");
	}
	
	/** The canonical IRI for a dialect, e.g. {@code tag:...:togetl:dialect:BinTypes}. */
	public static String uri(String name) {
		String individual = INDIVIDUALS.get(name);
		return Identifiers.mint("dialects", individual != null ? individual : name);
	}
	
	/** The short name a dialect IRI resolves to (legacy lowercase URIs too). */
	public static String nameForUri(String uri) {
		for (String name : allNames()) {
			if (uri(name).equals(uri)) {
				return name;
			}
		}
		throw new IllegalArgumentException("Unknown dialect URI: " + uri);
	}
	
	public static List<String> names() {
		return NAMES;
	}
}
