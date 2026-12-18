package net.nuke24.togetl.dialect;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import net.nuke24.togetl.ident.Identifiers;
import net.nuke24.togetl.mapping.MappingTable;
import net.nuke24.togetl.mapping.MappingTEFDialect;

/**
 * The dialect registry: everything that operates on {@link Dialect}
 * entries as a set or builds machinery from them - string resolution at
 * the trust boundaries, the per-format mapping-engine factories, and the
 * file-level header keys that select a dialect. The entries themselves
 * are pure data; see {@link Dialect}.
 *
 * <p>Explicit selection is the rule - from --dialect or an in-file
 * togetl:source-dialect declaration; there are no defaults and no
 * guessing which dialect a stream wants.</p>
 */
public final class Dialects {
	/** File-level header declaring the document's registered source-file entity. */
	public static final String FILE_ID_TEF_HEADER = "togetl:file-id";
	/** File-level header declaring the dialect the document is meant to be read with. */
	public static final String SOURCE_DIALECT_TEF_HEADER = "togetl:source-dialect";
	
	private Dialects() {
		throw new RuntimeException("Don't instantiate me, bro!");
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
			for (Dialect d : Dialect.values()) {
				if (d.getBasicName().equals(value)) {
					return d;
				}
			}
			throw new IllegalArgumentException(
					"Unknown dialect: " + value + " (expected one of " + names() + ")");
		}
		for (Dialect d : Dialect.values()) {
			if (d.getUri().equals(value)) {
				return d;
			}
		}
		throw new IllegalArgumentException("Unknown dialect URI: " + value
				+ " (a declared dialect must be the canonical dialects:<Name> URI)");
	}
	
	/** All registered dialect machine names. */
	public static List<String> names() {
		List<String> all = new ArrayList<String>();
		for (Dialect d : Dialect.values()) {
			all.add(d.getBasicName());
		}
		return Collections.unmodifiableList(all);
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
	
	/**
	 * The canonical IRI for any dialect machine name - no registry
	 * lookup; provenance strings mint URIs this way without re-resolving.
	 */
	public static String basicNameToUri(String machineName) {
		return Identifiers.mint("dialects", machineName);
	}
	
	public static TEFDialect tef(Dialect dialect) {
		require(dialect, "a TEF dialect", Format.TEF);
		return new MappingTEFDialect(dialect.getBasicName(), MappingTable.load(dialect.getMappingTableName()));
	}
	
	public static OrgDialect org(Dialect dialect) {
		require(dialect, "an Org dialect", Format.ORG);
		return new MappingOrgDialect(dialect.getBasicName(), MappingTable.load(dialect.getMappingTableName()));
	}
	
	public static ManifestDialect manifest(Dialect dialect) {
		require(dialect, "a manifest dialect", Format.MANIFEST);
		return new PartRenderingsManifestDialect(dialect.getBasicName(),
				MappingTable.load(dialect.getMappingTableName()));
	}
	
	private static void require(Dialect dialect, String family, Format format) {
		if (!dialect.getSupportedFormats().contains(format)) {
			throw new IllegalArgumentException(
					"Dialect \"" + dialect.getBasicName() + "\" is not " + family);
		}
	}
}
