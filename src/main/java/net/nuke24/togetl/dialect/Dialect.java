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
 * The dialect registry: one constant per interpretable dialect, with
 * its machine name (the {@code dialects:} URI individual, also the CLI
 * and report spelling), the mapping table it reads, and the formats it
 * can interpret. Explicit selection is the rule - from --dialect or an
 * in-file togetl:source-dialect declaration; there are no defaults and
 * no guessing which dialect a stream wants.
 *
 * <p>Strings enter the system as dialects in exactly one place:
 * {@link #resolve}, run at argument-parse time and once per file when a
 * header declaration is discovered. Everything downstream carries the
 * constant, so nothing re-resolves, re-validates, or wonders whether a
 * name or URI is expected here.</p>
 */
public enum Dialect {
	// The double-duty Parts name is deliberate: one mapping table, read
	// as concept-mapped TEF entries or as a part-rendering scan over
	// manifest rows.
	PARTS("Parts", "Parts", Format.TEF, Format.MANIFEST),
	NAMESPACES("Namespaces", "Namespaces", Format.TEF),
	BINTYPES("BinTypes", "BinTypes", Format.TEF),
	PROJECTS("Projects", "Projects", Format.TEF),
	ORDERS("Orders", "Orders", Format.TEF),
	STAINEDITEMS("StainedItems", "StainedItems", Format.TEF),
	PLANTS("Plants", "Plants", Format.TEF),
	TOG_PROJECT_ORG("TOGProjectOrg", "TOGProjectOrg", Format.ORG),
	// The unified Org dialect's alias name, sharing its table; kept because
	// that name carries rules (registry-table scans) that may later extract
	// to their own dialect.
	PRINTING_LOG("3DPrintingLog", "TOGProjectOrg", Format.ORG);
	
	/** File-level header declaring the document's registered source-file entity. */
	public static final String HEADER_FILE_ID = "togetl:file-id";
	/** File-level header declaring the dialect the document is meant to be read with. */
	public static final String HEADER_SOURCE_DIALECT = "togetl:source-dialect";
	
	private final String machineName;
	private final String tableName;
	private final EnumSet<Format> formats;
	
	Dialect(String machineName, String tableName, Format... readable) {
		this.machineName = machineName;
		this.tableName = tableName;
		this.formats = EnumSet.copyOf(Arrays.asList(readable));
	}
	
	/** The registry spelling: CLI, report, and URI individual. */
	public String machineName() {
		return machineName;
	}
	
	/** The formats this dialect can interpret. */
	public EnumSet<Format> formats() {
		return formats.clone();
	}
	
	/** When the dialect reads exactly one format, that one; else null. */
	public Format impliedFormat() {
		return formats.size() == 1 ? formats.iterator().next() : null;
	}
	
	/** The canonical IRI, e.g. {@code tag:...:togetl:dialects:BinTypes}. */
	public String uri() {
		return uri(machineName);
	}
	
	/**
	 * The canonical IRI for any dialect machine name - no registry
	 * lookup; provenance strings mint URIs this way without re-resolving.
	 */
	public static String uri(String machineName) {
		return Identifiers.mint("dialects", machineName);
	}
	
	public TEFDialect tef() {
		require("a TEF dialect", Format.TEF);
		return new MappingTEFDialect(machineName, MappingTable.load(tableName));
	}
	
	public OrgDialect org() {
		require("an Org dialect", Format.ORG);
		return new MappingOrgDialect(machineName, MappingTable.load(tableName));
	}
	
	public ManifestDialect manifest() {
		require("a manifest dialect", Format.MANIFEST);
		return new PartRenderingsManifestDialect(machineName, MappingTable.load(tableName));
	}
	
	private void require(String family, Format format) {
		if (!formats.contains(format)) {
			throw new IllegalArgumentException(
					"Dialect \"" + machineName + "\" is not " + family);
		}
	}
	
	/**
	 * The one string-to-dialect conversion. Accepts a machine name or a
	 * canonical {@code dialects:<Name>} URI; URIs are matched whole -
	 * never by trailing segment, which would let unrelated URIs (a
	 * sources: entity sharing a dialect's name) masquerade as dialects.
	 * 
	 * @throws IllegalArgumentException when the spelling names nothing
	 *             registered
	 */
	public static Dialect resolve(String nameOrUri) {
		if (nameOrUri == null) {
			throw new IllegalArgumentException("dialect must not be null");
		}
		String value = nameOrUri.trim();
		if (value.indexOf(':') < 0) {
			for (Dialect d : values()) {
				if (d.machineName.equals(value)) {
					return d;
				}
			}
			throw new IllegalArgumentException(
					"Unknown dialect: " + value + " (expected one of " + names() + ")");
		}
		for (Dialect d : values()) {
			if (d.uri().equals(value)) {
				return d;
			}
		}
		throw new IllegalArgumentException("Unknown dialect URI: " + value
				+ " (a declared dialect must be the canonical dialects:<Name> URI)");
	}
	
	/** All registered dialect machine names. */
	public static List<String> names() {
		List<String> all = new ArrayList<String>();
		for (Dialect d : values()) {
			all.add(d.machineName);
		}
		return Collections.unmodifiableList(all);
	}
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
