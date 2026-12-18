package net.nuke24.togetl.dialect;

import java.util.Arrays;
import java.util.EnumSet;

/**
 * One interpretable dialect: the registry entry pairing a machine name
 * (the CLI spelling, report string, and {@code dialects:} URI individual)
 * with the mapping table it reads and the formats it can interpret.
 *
 * <p>Pure data and identity. Building mapping engines from these entries,
 * and crossing from name/URI strings into them, is the registry's job -
 * see {@link Dialects}.</p>
 */
public enum Dialect {
	// The double-duty Parts name is deliberate: one mapping table, read
	// as concept-mapped TEF entries or as a part-rendering scan over
	// manifest rows.
	PARTS(        "Parts"        , "Parts"        , Format.TEF, Format.MANIFEST),
	NAMESPACES(   "Namespaces"   , "Namespaces"   , Format.TEF),
	BINTYPES(     "BinTypes"     , "BinTypes"     , Format.TEF),
	PROJECTS(     "Projects"     , "Projects"     , Format.TEF),
	ORDERS(       "Orders"       , "Orders"       , Format.TEF),
	STAINEDITEMS( "StainedItems" , "StainedItems" , Format.TEF),
	PLANTS(       "Plants"       , "Plants"       , Format.TEF),
	TOGPROJECTORG("TOGProjectOrg", "TOGProjectOrg", Format.ORG),
	// The unified Org dialect's alias name, sharing its table; kept because
	// that name carries rules (registry-table scans) that may later extract
	// to their own dialect.
	PRINTING3DLOG("3DPrintingLog", "TOGProjectOrg", Format.ORG);
	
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
	
	/** The mapping table this entry reads; consumed by Dialects' factories. */
	String tableName() {
		return tableName;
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
		return Dialects.uri(machineName);
	}
}
