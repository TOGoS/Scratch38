package net.nuke24.togetl;

/**
 * Version strings recorded in provenance statements.
 */
public final class Version {
	public static final String VERSION = "0.10.3-SNAPSHOT"; // "Should" match what's in pom.xml

	// Version to be incremented for changes in how we interpret
	// things that cross all parsers, which should also be reflected in
	// [at least] the 'minor' (second segment) part of VERSION.
	public static final String VOCAB_VERSION = "0.10";
	public static final String TEF_PARSER_VERSION = "togetl-tef-reader/1";
	public static final String ORG_PARSER_VERSION = "togetl-org-reader/1";
	public static final String MANIFEST_PARSER_VERSION = "togetl-manifest-reader/1";
	
	private Version() { throw new RuntimeException("Don't instantiate me, bro!"); }
}
