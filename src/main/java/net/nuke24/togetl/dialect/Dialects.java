package net.nuke24.togetl.dialect;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;

import net.nuke24.togetl.ident.Identifiers;
import net.nuke24.togetl.mapping.MappingTable;
import net.nuke24.togetl.mapping.MappingTEFDialect;

/**
 * The dialect registry. One row per interpretable name: the mapping
 * table it reads and the set of formats it can interpret. Explicit
 * selection is the rule - from --dialect or an in-file
 * togetl:source-dialect declaration; there are no defaults and no
 * guessing which dialect a stream wants.
 */
public final class Dialects {
	public static final String PARTS = "Parts";
	public static final String NAMESPACES = "Namespaces";
	public static final String BINTYPES = "BinTypes";
	public static final String PROJECTS = "Projects";
	public static final String ORDERS = "Orders";
	public static final String STAINEDITEMS = "StainedItems";
	public static final String PLANTS = "Plants";
	public static final String DPRINTINGLOG = "3DPrintingLog";
	// The unified Org dialect; 3DPrintingLog is an alias name sharing its
	// table, kept because that file carries rules (registry-table scans)
	// that may later extract to their own dialect.
	public static final String TOG_PROJECT_ORG = "TOGProjectOrg";
	
	/** File-level header declaring the document's registered source-file entity. */
	public static final String HEADER_FILE_ID = "togetl:file-id";
	/** File-level header declaring the dialect the document is meant to be read with. */
	public static final String HEADER_SOURCE_DIALECT = "togetl:source-dialect";
	
	private static final class Spec {
		final String name;
		final String table;
		final EnumSet<Format> formats;
		
		Spec(String name, String table, Format... formats) {
			this.name = name;
			this.table = table;
			this.formats = EnumSet.copyOf(Arrays.asList(formats));
		}
	}
	
	private static final List<Spec> SPECS = Arrays.asList(
			// The double-duty Parts name is deliberate: one mapping table,
			// read as concept-mapped TEF entries or as a part-rendering
			// scan over manifest rows.
			new Spec(PARTS, PARTS, Format.TEF, Format.MANIFEST),
			new Spec(NAMESPACES, NAMESPACES, Format.TEF),
			new Spec(BINTYPES, BINTYPES, Format.TEF),
			new Spec(PROJECTS, PROJECTS, Format.TEF),
			new Spec(ORDERS, ORDERS, Format.TEF),
			new Spec(STAINEDITEMS, STAINEDITEMS, Format.TEF),
			new Spec(PLANTS, PLANTS, Format.TEF),
			new Spec(DPRINTINGLOG, TOG_PROJECT_ORG, Format.ORG),
			new Spec(TOG_PROJECT_ORG, TOG_PROJECT_ORG, Format.ORG));
	
	private Dialects() {
		throw new RuntimeException("Don't instantiate me, bro!");
	}
	
	private static Spec spec(String name) {
		for (Spec s : SPECS) {
			if (s.name.equals(name)) {
				return s;
			}
		}
		throw new IllegalArgumentException(
				"Unknown dialect: " + name + " (expected one of " + names() + ")");
	}
	
	/** The formats a dialect can interpret. */
	public static EnumSet<Format> formats(String name) {
		return spec(name).formats.clone();
	}
	
	public static TEFDialect byName(String name) {
		Spec s = spec(name);
		if (!s.formats.contains(Format.TEF)) {
			throw new IllegalArgumentException(
					"Dialect \"" + name + "\" is not a TEF dialect");
		}
		return new MappingTEFDialect(s.name, MappingTable.load(s.table));
	}
	
	public static net.nuke24.togetl.dialect.OrgDialect orgByName(String name) {
		Spec s = spec(name);
		if (!s.formats.contains(Format.ORG)) {
			throw new IllegalArgumentException(
					"Dialect \"" + name + "\" is not an Org dialect");
		}
		return new MappingOrgDialect(s.name, MappingTable.load(s.table));
	}
	
	public static ManifestDialect manifestByName(String name) {
		Spec s = spec(name);
		if (!s.formats.contains(Format.MANIFEST)) {
			throw new IllegalArgumentException(
					"Dialect \"" + name + "\" is not a manifest dialect");
		}
		return new PartRenderingsManifestDialect(s.name, MappingTable.load(s.table));
	}
	
	/** All registered dialect names. */
	public static List<String> names() {
		List<String> all = new ArrayList<String>();
		for (Spec s : SPECS) {
			all.add(s.name);
		}
		return Collections.unmodifiableList(all);
	}
	
	/**
	 * Normalizes any accepted dialect spelling — short name or canonical
	 * URI — to the short name. Single home for the name/URI question.
	 */
	public static String resolve(String nameOrUri) {
		if (nameOrUri == null) {
			throw new IllegalArgumentException("dialect must not be null");
		}
		String value = nameOrUri.trim();
		if (value.indexOf(':') < 0) {
			spec(value);
			return value;
		}
		return nameForUri(value);
	}
	
	// Naming (settled): top-level INDIVIDUAL directories are plural
	// segments (dialects:, sources:, notes:, observations:) - a class name
	// is never plural, so this structurally distinguishes the type space
	// from the individual space. Irregular/plural-less names are chosen
	// deliberately and registered in vocab, not derived. Individual names
	// are capitalized (owner habit); lowercase machine tokens (file names,
	// CLI, short header forms) are unaffected. Sub-key segments
	// (thingies:procedure:<slug>) are internal key grammar, not
	// directories. Machine names ARE the URI last-bit (PascalCase), so
	// only two spellings exist per dialect: the full URI and this short
	// name.
	
	/** The canonical IRI for a dialect, e.g. {@code tag:...:togetl:dialects:BinTypes}. */
	public static String uri(String name) {
		return Identifiers.mint("dialects", name);
	}
	
	/**
	 * The short name a dialect IRI resolves to. URIs are matched whole
	 * against the canonical form - never by trailing segment, which
	 * would let unrelated URNs (a sources: entity, say, sharing a name
	 * with a dialect) masquerade as dialect declarations.
	 */
	public static String nameForUri(String uri) {
		for (Spec s : SPECS) {
			if (uri(s.name).equals(uri)) {
				return s.name;
			}
		}
		throw new IllegalArgumentException("Unknown dialect URI: " + uri);
	}
}
