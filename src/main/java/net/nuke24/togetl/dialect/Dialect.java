package net.nuke24.togetl.dialect;

import java.util.EnumSet;

/**
 * One registered interpretation name: the entry pairs a machine name (the
 * CLI spelling, report string, and {@code dialects:} URI individual) with
 * the mapping table it reads and the formats it can interpret.
 *
 * <p>An entry is not necessarily a distinct dialect: {@link #PRINTING3DLOG}
 * is an alias entry sharing {@code TOGProjectOrg}'s table and engine while
 * minting its own {@code dialects:3DPrintingLog} URI. Resolution never
 * canonicalizes an alias away - an import records the spelling it was read
 * under, as declared - so entries that are aliases carry a non-null
 * {@link #getAliasOf()} to keep the relationship visible in the type.</p>
 *
 * <p>Pure data and identity. Building mapping engines from these entries,
 * and crossing from name/URI strings into them, is the registry's job -
 * see {@link Dialects}.</p>
 */
public enum Dialect {
	// The double-duty Parts name is deliberate: one mapping table, read
	// as concept-mapped TEF entries or as a part-rendering scan over
	// manifest rows.
	PARTS(        "Parts"        , "Parts"        , EnumSet.of(Format.TEF, Format.MANIFEST)),
	NAMESPACES(   "Namespaces"   , "Namespaces"   , EnumSet.of(Format.TEF)),
	BINTYPES(     "BinTypes"     , "BinTypes"     , EnumSet.of(Format.TEF)),
	PROJECTS(     "Projects"     , "Projects"     , EnumSet.of(Format.TEF)),
	ORDERS(       "Orders"       , "Orders"       , EnumSet.of(Format.TEF)),
	STAINEDITEMS( "StainedItems" , "StainedItems" , EnumSet.of(Format.TEF)),
	PLANTS(       "Plants"       , "Plants"       , EnumSet.of(Format.TEF)),
	TOGPROJECTORG("TOGProjectOrg", "TOGProjectOrg", EnumSet.of(Format.ORG)),
	// The unified Org dialect's alias name, sharing its table; kept because
	// that name carries rules (registry-table scans) that may later extract
	// to their own dialect.
	PRINTING3DLOG("3DPrintingLog", "TOGProjectOrg", EnumSet.of(Format.ORG), TOGPROJECTORG);
	
	private final String basicName;
	private final String tableName;
	private final EnumSet<Format> formats;
	private final Dialect aliasOf;
	
	Dialect(String basicName, String tableName, EnumSet<Format> formats) {
		this(basicName, tableName, formats, null);
	}
	
	Dialect(String basicName, String tableName, EnumSet<Format> formats, Dialect aliasOf) {
		this.basicName = basicName;
		this.tableName   = tableName;
		this.formats     = formats;
		this.aliasOf = aliasOf;
	}
	
	/** When this entry is an alternate spelling of another dialect, that one; else null. */
	public Dialect getAliasOf() {
		return aliasOf;
	}
	
	/** The registry spelling: CLI, report, and URI individual. */
	public String getBasicName() { return basicName; }
	
	/** The mapping table this entry reads; consumed by Dialects' factories. */
	String getMappingTableName() { return tableName; }
	
	/** The formats this dialect can interpret. */
	public EnumSet<Format> getSupportedFormats() { return formats.clone(); }
	
	/** The canonical IRI, e.g. {@code tag:...:togetl:dialects:BinTypes}. */
	public String getUri() {
		return Dialects.basicNameToUri(basicName);
	}
}
