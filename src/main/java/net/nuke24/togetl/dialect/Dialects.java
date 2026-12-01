package net.nuke24.togetl.dialect;

import java.util.Arrays;
import java.util.List;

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
	
	private static final List<String> NAMES =
			Arrays.asList(GenericTEFDialect.NAME, PARTS, NAMESPACES);
			
	private Dialects() {
	}
	
	public static TEFDialect byName(String name) {
		if (name != null && name.indexOf(':') >= 0) {
			return byName(nameForUri(name));
		}
		if (GenericTEFDialect.NAME.equals(name)) {
			return new GenericTEFDialect();
		}
		if (PARTS.equals(name)) {
			return new MappingTEFDialect(PARTS, MappingTable.load(PARTS));
		}
		if (NAMESPACES.equals(name)) {
			return new MappingTEFDialect(NAMESPACES, MappingTable.load(NAMESPACES));
		}
		throw new IllegalArgumentException(
				"Unknown dialect: " + name + " (expected one of " + NAMES + ")");
	}
	
	/** The canonical IRI for a dialect, e.g. {@code tag:...:togetl:dialect:parts}. */
	public static String uri(String name) {
		return Identifiers.mint("dialect", name);
	}
	
	/** The short name a dialect IRI resolves to. */
	public static String nameForUri(String uri) {
		for (String name : NAMES) {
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
