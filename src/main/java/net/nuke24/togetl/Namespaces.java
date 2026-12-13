package net.nuke24.togetl;

import net.nuke24.togetl.rdf.IRI;
import net.nuke24.togetl.togetltsv.AliasTable;

/**
 * RDF namespace prefixes and term IRIs used by TOGETL.
 *
 * <p>This is the authoritative Java catalog for namespaces and terms. The
 * canonical definitions of the {@code tag:nuke24.net,2026-11:*} terms live in
 * {@code vocab/*.tef}; keep these constants in sync with those files.</p>
 *
 * <p>Instance identifiers are minted by {@link net.nuke24.togetl.ident.Identifiers},
 * which uses the namespace constants here. Namespace prefixes are fully
 * spelled out so that they can be found by searching for their literal form.</p>
 */
public final class Namespaces {
	public static final String TOGETL_NS = "tag:nuke24.net,2026-11:togetl:";
	public static final String TEF_NS = "tag:nuke24.net,2026-11:togetl:tef:";
	public static final String ORG_NS = "tag:nuke24.net,2026-11:togetl:org:";
	public static final String MANIFEST_NS = "tag:nuke24.net,2026-11:togetl:manifest:";
	public static final String BITZI_NS = "http://bitzi.com/xmlns/2002/01/bz-core#";
	public static final String GENERAL_NS = "tag:nuke24.net,2026-11:general:";
	public static final String WORK_NS = "tag:nuke24.net,2026-11:work:";
	public static final String PARTS3D_NS = "tag:nuke24.net,2026-11:3dparts:";
	public static final String WSITEM_NS = "urn:oid:1.3.6.1.4.1.44868.260.";
	public static final String PARTS3D_PARTS_NS = "urn:oid:1.3.6.1.4.1.44868.265.";
	public static final String RDF_NS = "http://www.w3.org/1999/02/22-rdf-syntax-ns#";
	public static final String RDFS_NS = "http://www.w3.org/2000/01/rdf-schema#";
	public static final String XSD_NS = "http://www.w3.org/2001/XMLSchema#";
	public static final String DC_NS = "http://purl.org/dc/elements/1.1/";
	public static final String DCTERMS_NS = "http://purl.org/dc/terms/";
	public static final String CC_NS = "http://ns.nuke24.net/ContentCouch/";
	// Borrowed external vocabularies (S36CR-34; canonical URIs, terms declared
	// in vocab/external.tef as the importer needs them).
	public static final String SOSA_NS = "http://www.w3.org/ns/sosa/";
	public static final String PROV_NS = "http://www.w3.org/ns/prov#";
	public static final String SKOS_NS = "http://www.w3.org/2004/02/skos/core#";
	public static final String FOAF_NS = "http://xmlns.com/foaf/0.1/";
	public static final String SCHEMA_NS = "http://schema.org/";
	public static final String SIOC_NS = "http://rdfs.org/sioc/ns#";
	public static final IRI SIOC_CONTENT = IRI.of(SIOC_NS + "content");
	public static final String PROJBASE_NS = "tag:nuke24.net,2024:projbase:";
	public static final String M4909T_NS = "urn:oid:1.3.6.1.4.1.44868.257.";
	// Instance (entity) namespaces, parallel to the term namespaces above.
	// notes:/prints:/thingies: are the round-4/4b/7/8 rulings: dated log
	// slugs, printer-log event slugs, and the staging space for instances
	// whose home namespace is not yet decided, respectively.
	public static final String NOTES_NS = "tag:nuke24.net,2026-11:notes:";
	public static final String PRINTS_NS = "tag:nuke24.net,2026-11:prints:";
	public static final String THINGIES_NS = "tag:nuke24.net,2026-11:thingies:";
	public static final String JARSB_NS = "urn:oid:1.3.6.1.4.1.44868.262.";
	
	public static final IRI RDF_TYPE = IRI.of(RDF_NS + "type");
	public static final IRI RDF_PROPERTY = IRI.of(RDF_NS + "Property");
	public static final IRI RDFS_CLASS = IRI.of(RDFS_NS + "Class");
	public static final IRI RDFS_DATATYPE = IRI.of(RDFS_NS + "Datatype");
	public static final IRI RDFS_COMMENT = IRI.of(RDFS_NS + "comment");
	public static final IRI RDFS_LABEL = IRI.of(RDFS_NS + "label");
	public static final IRI XSD_INTEGER = IRI.of(XSD_NS + "integer");
	public static final IRI XSD_DECIMAL = IRI.of(XSD_NS + "decimal");
	public static final IRI XSD_DATE = IRI.of(XSD_NS + "date");
	public static final IRI XSD_DATE_TIME = IRI.of(XSD_NS + "dateTime");
	public static final IRI XSD_GYEAR = IRI.of(XSD_NS + "gYear");
	public static final IRI XSD_GYEAR_MONTH = IRI.of(XSD_NS + "gYearMonth");
	public static final IRI XSD_BOOLEAN = IRI.of(XSD_NS + "boolean");
	public static final IRI XSD_STRING = IRI.of(XSD_NS + "string");
	// Borrowed-term constants used directly by value parsers (tables reference
	// the rest by alias-prefix string; full catalog lives in vocab files).
	public static final IRI DCTERMS_IDENTIFIER = IRI.of(DCTERMS_NS + "identifier");
	public static final IRI DCTERMS_IS_PART_OF = IRI.of(DCTERMS_NS + "isPartOf");
	// TSVFileManifestV1 conventional metadata names (S36CR-44), meanings per
	// http://www.nuke24.net/docs/2024/TSVFileManifestV1.html
	public static final IRI DCTERMS_MODIFIED = IRI.of(DCTERMS_NS + "modified");
	public static final IRI BZ_FILE_LENGTH = IRI.of(BITZI_NS + "fileLength");
	public static final IRI CCOUCH_FILE_NODE_ID = IRI.of(CC_NS + "fileNodeId");
	// SOSA terms emitted by the observation machinery (declared in
	// vocab/external.tef; constants here because the parser needs IRIs,
	// unlike table rows which route through the alias table).
	public static final IRI PROV_ACTIVITY = IRI.of(PROV_NS + "Activity");
	public static final IRI PROV_USED = IRI.of(PROV_NS + "used");
	public static final IRI PROV_AT_TIME = IRI.of(PROV_NS + "atTime");
	public static final IRI SOSA_OBSERVATION = IRI.of(SOSA_NS + "Observation");
	public static final IRI SOSA_PROCEDURE = IRI.of(SOSA_NS + "Procedure");
	public static final IRI SOSA_OBSERVED_PROPERTY = IRI.of(SOSA_NS + "observedProperty");
	public static final IRI SOSA_HAS_FEATURE_OF_INTEREST = IRI.of(SOSA_NS + "hasFeatureOfInterest");
	public static final IRI SOSA_HAS_SIMPLE_RESULT = IRI.of(SOSA_NS + "hasSimpleResult");
	public static final IRI SOSA_RESULT_TIME = IRI.of(SOSA_NS + "resultTime");
	public static final IRI SOSA_USED_PROCEDURE = IRI.of(SOSA_NS + "usedProcedure");
	
	// Classes.
	public static final IRI TOGETL_DOCUMENT = togetl("Document");
	public static final IRI TOGETL_DOCUMENT_IMPORT = togetl("DocumentImport");
	public static final IRI TOGETL_PARSE_ISSUE = togetl("ParseIssue");
	public static final IRI TOGETL_FILE = togetl("File");
	public static final IRI TOGETL_NAMESPACE = togetl("Namespace");
	public static final IRI TOGETL_NARRATION = togetl("Narration");
	public static final IRI TOGETL_SOURCE_FILE_TYPE = togetl("SourceFile");
	public static final IRI PARTS3D_PART = parts3d("Part");
	public static final IRI PARTS3D_PART_CATEGORY = parts3d("PartCategory");
	public static final IRI PARTS3D_PART_SET = parts3d("PartSet");
	public static final IRI GENERAL_CATEGORY = general("Category");
	public static final IRI GENERAL_STANDARD = general("Standard");
	public static final IRI PROJBASE_PROJBASE = IRI.of(PROJBASE_NS + "Projbase");
	public static final IRI GENERAL_FORMAT_CLASS = general("Format");
	public static final IRI TEF_ENTRY = tef("Entry");
	public static final IRI TEF_HEADER = tef("Header");
	public static final IRI TEF_COMMENT = tef("Comment");
	public static final IRI TEF_DIRECTIVE = tef("Directive");
	
	// Document metadata.
	public static final IRI TOGETL_SOURCE_DOCUMENT = togetl("sourceDocument");
	public static final IRI TOGETL_SOURCE_URI = togetl("sourceUri");
	public static final IRI TOGETL_SOURCE_FILE = togetl("sourceFile");
	public static final IRI TOGETL_SOURCE_ENTITY = togetl("sourceEntity");
	public static final IRI TOGETL_SOURCE_FILENAME = togetl("sourceFilename");
	public static final IRI TOGETL_DIALECT = togetl("dialect");
	public static final IRI TOGETL_FORMAT = togetl("format");
	public static final IRI TOGETL_PARSER_VERSION = togetl("parserVersion");
	public static final IRI TOGETL_VOCAB_VERSION = togetl("vocabVersion");
	public static final IRI TOGETL_HAS_BOM = togetl("hasBom");
	// Compact measurement datatype: the literal keeps the author's as-written
	// value+unit ("4+9/16 in", "27 gallon", "110.0mm"); normalization happens
	// in the loader, not the stream (S36CR-30 quantity-literals ruling).
	public static final IRI TOGETL_QUANTITY = togetl("quantity");
	// Quarter-precision date ("2024Q2") - xsd has no gYearQuarter; corpus
	// (Plants.tef) records quarters explicitly.
	public static final IRI TOGETL_QUARTER = togetl("quarter");
	public static final IRI TOGETL_HOUR_DATE_TIME = togetl("hourDateTime");
	public static final IRI TOGETL_WEEK = togetl("week");
	public static final IRI TOGETL_DOCUMENT_LINK = togetl("document");
	public static final IRI TOGETL_PARSE_ISSUE_LINK = togetl("parseIssue");
	public static final IRI GENERAL_SHA256 = general("sha256");
	public static final IRI GENERAL_BYTE_LENGTH = general("byteLength");
	
	// Parse issues.
	public static final IRI TOGETL_SEVERITY = togetl("severity");
	public static final IRI TOGETL_CODE = togetl("code");
	public static final IRI TOGETL_MESSAGE = togetl("message");
	public static final IRI TOGETL_RAW = togetl("raw");
	
	// TEF entry structure.
	public static final IRI TEF_ENTRY_TYPE = tef("entryType");
	public static final IRI TEF_ENTRY_VALUE = tef("entryValue");
	public static final IRI TEF_ENTRY_INDEX = tef("entryIndex");
	// `tef:content` is [usually] free-form descriptive text for the entry's subject,
	// not a second resource or a structured value that should be dereferenced.
	public static final IRI TEF_CONTENT = tef("content");
	public static final IRI TEF_HEADER_LINK = tef("header");
	public static final IRI TEF_COMMENT_LINK = tef("comment");
	public static final IRI TEF_DIRECTIVE_LINK = tef("directive");
	// TODO: Figure out how these TEF_ terms are used
	// and whether they could be moved to general
	// or given more specific names (like TEF_ENTRY_KEY).
	// If moved, update in tef-dialect.tef, which is the canonical
	// source of term information.
	public static final IRI TEF_KEY = tef("key");
	public static final IRI TEF_VALUE = tef("value");
	public static final IRI TEF_INDEX = tef("index");
	public static final IRI TEF_TEXT = tef("text");
	public static final IRI TEF_NAME = tef("name");
	public static final IRI TEF_RAW = tef("raw");
	
	// Unmapped reporting.
	public static final IRI TOGETL_UNMAPPED_ENTRY = togetl("unmappedEntry");
	public static final IRI TOGETL_UNMAPPED_FIELD = togetl("unmappedField");
	public static final IRI TOGETL_AS_WRITTEN = togetl("asWritten");
	public static final IRI GENERAL_FILENAME = general("filename");
	
	// Domain predicates.
	public static final IRI GENERAL_NAME = general("name");
	public static final IRI GENERAL_TITLE = general("title");
	public static final IRI GENERAL_SHORT_DESCRIPTION = general("shortDescription");
	public static final IRI GENERAL_TAG = general("tag");
	public static final IRI GENERAL_KEYWORD = general("keyword");
	public static final IRI GENERAL_IS_MEMBER_OF = general("isMemberOf");
	public static final IRI GENERAL_MEMBER = general("member");
	public static final IRI GENERAL_SEE_ALSO = general("seeAlso");
	public static final IRI GENERAL_OBSOLETED_BY = general("obsoletedBy");
	public static final IRI GENERAL_FILE_LINK = general("file");
	public static final IRI GENERAL_IMAGE = general("image");
	public static final IRI GENERAL_PHOTO = general("photo");
	public static final IRI GENERAL_DOCUMENTED_BY = general("isDocumentedBy");
	public static final IRI GENERAL_DEMO = general("demo");
	public static final IRI GENERAL_MIRROR = general("mirror");
	public static final IRI GENERAL_ALIAS = general("alias");
	public static final IRI GENERAL_CREATED = general("created");
	public static final IRI GENERAL_SOURCE = general("source");
	public static final IRI GENERAL_PROJECT_HOMEPAGE = general("projectHomepage");
	public static final IRI GENERAL_SUBFORMAT_OF = general("subformatOf");
	public static final IRI GENERAL_CONTENT_TYPE = togetl("contentType");
	public static final IRI PARTS3D_OPENSCAD_RENDERING = parts3d("openscadRendering");
	public static final IRI PARTS3D_OPENSCAD_DESIGN = parts3d("openscadDesign");
	public static final IRI PARTS3D_STL_FILE = parts3d("stlFile");
	public static final IRI PARTS3D_CSG_FILE = parts3d("csgFile");
	
	private Namespaces() { }
	
	/**
	 * A TOGETLTSV alias table containing the standard namespace prefixes.
	 */
	public static AliasTable newAliasTable() {
		AliasTable aliases = new AliasTable();
		aliases.define("rdf:", RDF_NS);
		aliases.define("rdfs:", RDFS_NS);
		aliases.define("xsd:", XSD_NS);
		aliases.define("togetl:", TOGETL_NS);
		aliases.define("general:", GENERAL_NS);
		aliases.define("work:", WORK_NS);
		aliases.define("3dparts:", PARTS3D_NS);
		aliases.define("wsitem:", WSITEM_NS);
		aliases.define("tef:", TEF_NS);
		aliases.define("org:", ORG_NS);
		aliases.define("cc:", CC_NS);
		aliases.define("dc:", DC_NS);
		aliases.define("dcterms:", DCTERMS_NS);
		aliases.define("sosa:", SOSA_NS);
		aliases.define("prov:", PROV_NS);
		aliases.define("skos:", SKOS_NS);
		aliases.define("foaf:", FOAF_NS);
		aliases.define("schema:", SCHEMA_NS);
		aliases.define("sioc:", SIOC_NS);
		aliases.define("projbase:", PROJBASE_NS);
		aliases.define("m4909t:", M4909T_NS);
		aliases.define("notes:", NOTES_NS);
		aliases.define("prints:", PRINTS_NS);
		aliases.define("thingies:", THINGIES_NS);
		aliases.define("jarsb:", JARSB_NS);
		aliases.define("manifest:", MANIFEST_NS);
		return aliases;
	}
	
	public static IRI togetl(String localName) {
		return IRI.of(TOGETL_NS + localName);
	}
	
	public static IRI general(String localName) {
		return IRI.of(GENERAL_NS + localName);
	}
	
	public static IRI parts3d(String localName) {
		return IRI.of(PARTS3D_NS + localName);
	}
	
	public static IRI wsitem(String localName) {
		return IRI.of(WSITEM_NS + localName);
	}
	
	public static IRI tef(String localName) {
		return IRI.of(TEF_NS + localName);
	}
	
	public static IRI org(String localName) {
		return IRI.of(ORG_NS + localName);
	}
	
	public static IRI manifest(String localName) {
		return IRI.of(MANIFEST_NS + localName);
	}
}
