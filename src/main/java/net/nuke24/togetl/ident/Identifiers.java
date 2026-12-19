package net.nuke24.togetl.ident;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.nuke24.togetl.Namespaces;

/**
 * Mints the tag URIs used for instances and derived records.
 *
 * <p>The namespaces are fixed by {@link Namespaces}. Changing them would
 * silently re-identify every instance, so they are constants rather than
 * options.</p>
 */
public final class Identifiers {
	private static final char[] HEX = "0123456789abcdef".toCharArray();
	
	private Identifiers() {
	}
	
	/**
	 * Mints {@code tag:nuke24.net,2026-11:togetl:<type>:<key>}. The type is
	 * expected to be a lowercase slug; the key is percent-encoded outside
	 * {@code A-Za-z0-9-._~:}.
	 */
	public static String mint(String type, String key) {
		return mintNamespace(Namespaces.TOGETL_NS, type, key);
	}
		
	public static String mintNamespace(String namespace, String type, String key) {
		checkType(type);
		if (namespace == null || namespace.isEmpty()) {
			throw new IllegalArgumentException("Identifier namespace must not be empty");
		}
		if (key == null) {
			throw new IllegalArgumentException("Identifier key must not be null");
		}
		return namespace + type + ":" + encodeKey(key);
	}
	
	/**
	 * The document IRI is the source URI itself, so a document's identity is its
	 * source URI: the bitprint of its content when that is derived, or the URI
	 * given explicitly. The content hash is also recorded as {@code general:sha256}.
	 */
	public static String documentIri(String source) {
		if (source == null || source.isEmpty()) {
			throw new IllegalArgumentException("source must not be empty");
		}
		return source;
	}
	
	/** A deterministic identifier for one interpretation of one document. */
	public static String documentImportIri(
			String documentIri,
			String formatTag,
			String dialectName,
			String parserVersion,
			String vocabVersion
	) {
		if (documentIri == null || documentIri.isEmpty()) {
			throw new IllegalArgumentException("documentIri must not be empty");
		}
		if (formatTag == null || formatTag.isEmpty()) {
			throw new IllegalArgumentException("formatTag must not be empty");
		}
		if (parserVersion == null || parserVersion.isEmpty()) {
			throw new IllegalArgumentException("parserVersion must not be empty");
		}
		if (vocabVersion == null || vocabVersion.isEmpty()) {
			throw new IllegalArgumentException("vocabVersion must not be empty");
		}
		// An import node asserts togetl:dialect and togetl:format edges, so
		// both belong in its identity: one node can never claim two. A null
		// dialect (unrecorded) hashes through the empty-string sentinel.
		// Vocab version included: a reinterpretation change that crosses all
		// parsers must rotate import IDs even when no parser version string
		// changed.
		return mint(
				"document-imports",
				shortSha256((documentIri + "\n" + formatTag + "\n"
						+ (dialectName == null ? "" : dialectName) + "\n"
						+ parserVersion + "\n" + vocabVersion)
						.getBytes(StandardCharsets.UTF_8)));
	}
	
	// Hmm: The optional " p<page>" suffix supports a particular notebook ID + page
	// number syntax (e.g. "WSITEM-3424 p180") found in 3DPrintingData.tef.
	// If we decide we like the "#<page>" fragment URI, we might want to change to
	// simply allowing "#..." fragments after all our shorthand references, and update
	// the source in that particular case to say "WSITEM-3424#p180", since resolving
	// the reference would then be a direct expansion of the abbreviated part.
	// Open letter part: ANY WS+-letters+-+digits shares the
	// Workspool OID base; the prefix hints at the class, rdf:type refines it.
	static final Pattern   WSWHATEVER_PATTERN = Pattern.compile("^WS[A-Z]+-(\\d+)(?:\\s+(p\\d+))?$");
	// JARSB-<nnnn> (pickling jars) is its own OID arc (.262) under the same
	// Earthling Interactive enterprise number as the Workspool arcs.
	static final Pattern      JARSB_PATTERN = Pattern.compile("^JARSB-(\\d+)$");
	// Discouraged-but-accepted WS spellings -> canonical prefix (author
	// confirmed WSTYLE is a typo family of WSTYPE; importers warn on use).
	static final Map<String, String> WS_PREFIX_ALIASES;
	static {
		Map<String, String> wsAliases = new HashMap<String, String>();
		wsAliases.put("WSTYLE", "WSTYPE");
		wsAliases.put("WSIRDER", "WSORDER");
		WS_PREFIX_ALIASES = Collections.unmodifiableMap(wsAliases);
	}
	static final Pattern GFM_PARTNAME_PATTERN = Pattern.compile("^gfm(\\d+)$");
	static final Pattern  BT_PARTNAME_PATTERN = Pattern.compile( "^bt(\\d+)$");
	static final Pattern   P_PARTNAME_PATTERN = Pattern.compile(  "^p(\\d+)$");
	static final Pattern    M4909T_PATTERN = Pattern.compile("^M4909T-(\\d+)$");
	// p1215a / bt008a / p2186a8c / TGC211b style: letter prefix + digits +
	// open variant tail. Checked AFTER the exact part-base patterns, so
	// bare p1150/gfm008/bt008 stay parts.
	static final Pattern GCODE_VARIANT_PATTERN = Pattern.compile("^[A-Za-z]+\\d+[A-Za-z0-9]*$");
	static final Pattern SLICER_CONFIG_PATTERN = Pattern.compile("^S\\d+$");
	static final Pattern PART_BASE_PATTERN = Pattern.compile("^(?:p|gfm|bt)\\d+$");
	
	/** The canonical WS prefix when a shortName uses an alias spelling
	 *  (WSTYLE-42 -> "WSTYPE"), else null. URI minting is unaffected: all
	 *  WS* share one OID base; this feeds the importer's warning + class hint. */
	public static String wsAliasTarget(String shortName) {
		if (shortName == null) {
			return null;
		}
		int dash = shortName.indexOf('-');
		return dash > 0 ? WS_PREFIX_ALIASES.get(shortName.substring(0, dash)) : null;
	}
	
	/**
	 * Sources occasionally contain the long-form URN with enterprise number
	 * 44848: a typo of the IANA-registered 44868 (Earthling Interactive;
	 * owner confirmed 2026-12-02). Rewrites any urn:oid:1.3.6.1.4.1.44848.*
	 * to the canonical 44868 arc; callers report (ImportReport
	 * OID_ENTERPRISE_TYPO) when the value came back changed, so source
	 * documents get fixed too.
	 */
	public static String fixOidEnterpriseTypo(String iri) {
		final String legacy = "urn:oid:1.3.6.1.4.1.44848.";
		return iri.startsWith(legacy)
				? "urn:oid:1.3.6.1.4.1.44868." + iri.substring(legacy.length())
				: iri;
	}
	
	/**
	 * Recognizes the ID FORM of a heading key: org CUSTOM_IDs in
	 * the author's logs are sometimes not prose slugs but real entity ids -
	 * "if the custom ID matches the format for a print/item/part/slicing,
	 * the note is about that thing". Returns a kind token (item, batch,
	 * task, part, gcode, slicer-config, wsregistry) or null when the shape
	 * is not a recognizable id (prose anchor, dated slug, compound).
	 */
	public static String idKind(String key) {
		if( key == null ) {
			return null;
		}
		String k = key.trim();
		Matcher m;
		if( (m = WSWHATEVER_PATTERN.matcher(k)).matches() ) {
			String registry = k.substring(2, k.indexOf('-')).toLowerCase(java.util.Locale.ROOT);
			if( "type".equals(registry) || "event".equals(registry) ) {
				return "wsregistry";
			}
			return registry; // item, batch, task, ...
		}
		if( M4909T_PATTERN.matcher(k).matches() ) {
			return "m4909t";
		}
		if( SLICER_CONFIG_PATTERN.matcher(k).matches() ) {
			return "slicer-config";
		}
		if( PART_BASE_PATTERN.matcher(k).matches() ) {
			return "part";
		}
		if( GCODE_VARIANT_PATTERN.matcher(k).matches() ) {
			return "gcode";
		}
		return null;
	}
	
	/**
	 * Interprets a source reference key. This is the single place where the
	 * provisional identifier scheme for project IDs is decided.
	 */
	public static String shortNameToUri(String shortName) {
		if( shortName == null ) {
			throw new IllegalArgumentException("Reference key must not be null");
		}
		assert( shortName.equals(shortName.trim()) );
		Matcher m;
		// Literal prefix only: unseen M####T- prefixes
		// must force their own arc decision, never borrow .257.
		if( (m = M4909T_PATTERN.matcher(shortName)).matches() ) {
			return Namespaces.M4909T_NS + m.group(1);
		}
		if( (m = JARSB_PATTERN.matcher(shortName)).matches() ) {
			return Namespaces.JARSB_NS + m.group(1);
		}
		if( (m = WSWHATEVER_PATTERN.matcher(shortName)).matches() ) {
			String page = m.group(2);
			return Namespaces.WSITEM_NS + m.group(1) + (page != null ? "#" + page : "");
		}
		// TODO: These should probably only really be assumed within the context of
		// certain files, since they're such short prefixes.
		if( (m = GFM_PARTNAME_PATTERN.matcher(shortName)).matches() ) {
			return Namespaces.PARTS3D_PARTS_NS + (500 + Integer.valueOf(m.group(1)));
		}
		if( (m =  BT_PARTNAME_PATTERN.matcher(shortName)).matches() ) {
			return Namespaces.PARTS3D_PARTS_NS + (600 + Integer.valueOf(m.group(1)));
		}
		if( (m =   P_PARTNAME_PATTERN.matcher(shortName)).matches() ) {
			return Namespaces.PARTS3D_PARTS_NS + (  0 + Integer.valueOf(m.group(1)));
		}
		// Slicer profiles (S0675) stage in the same thingies:slicer:print:
		// space the table rows and slicerRef parser emit (four-slot grammar).
		if( (m = SLICER_CONFIG_PATTERN.matcher(shortName)).matches() ) {
			return Namespaces.THINGIES_NS + "slicer:print:" + shortName;
		}
		// Variant gcode ids (p1610t, bt008a, p2186a8c, TGC211b, TGPA550e)
		// name a slicing output of a base part; staged as gcode entities
		// until the owner rules a real arc (shape deliberately generalized).
		if( (m = GCODE_VARIANT_PATTERN.matcher(shortName)).matches() ) {
			return Namespaces.THINGIES_NS + "gcode:" + shortName;
		}
		throw new IllegalArgumentException("Don't know how to URN-ify '"+shortName+"'");
	}
	
	/** A short hash of the document IRI, safe for use in blank node labels. */
	public static String documentHash(String documentIri) {
		if (documentIri == null || documentIri.isEmpty()) {
			throw new IllegalArgumentException("documentIri must not be empty");
		}
		return shortSha256(documentIri.getBytes(StandardCharsets.UTF_8));
	}
	
	// A date+note slug:
	//   <ISO-8601-period>[-<note>]
	// where the period is an obvious ISO 8601 date, in extended (dashed)
	// or basic form: YYYY-MM-DD/YYYYMMDD (optionally + Thh[mm[ss]]),
	// YYYY-Www/YYYYWww, YYYY-Qq/YYYYQq, YYYY-MM/YYYYMM, or a bare year.
	// The canonical form smashes every period/time separator (basic form only),
	// so the dashed and undashed spellings of one note are one entity;
	// the note text after the first '-' is kept verbatim.
	// No repair smarts: hedge markers glued to a date (`2024ish-11-30-poopy-butts`)
	// block recognition entirely (an accepted casualty of simple rules),
	// and times are meaningless on sub-day precisions. Structural parsing
	// (not one mega-regex) so we can reject impossible month/day and stop
	// numeric suffixes from being mistaken for date parts.
	private static final Pattern DASHED_DATE = Pattern.compile("^(\\d{4})-(\\d{2})-(\\d{2})");
	private static final Pattern RUNON_DATE = Pattern.compile("^(\\d{4})(\\d{2})(\\d{2})(?!\\d)");
	private static final Pattern WEEK_PERIOD = Pattern.compile("^(\\d{4})-?[Ww](\\d{1,2})(?!\\d)");
	private static final Pattern QUARTER_PERIOD = Pattern.compile("^(\\d{4})-?[Qq](\\d)(?!\\d)");
	private static final Pattern MONTH_PERIOD = Pattern.compile("^(\\d{4})-?(\\d{2})(?!-?\\d)");
	private static final Pattern BARE_YEAR = Pattern.compile("^(\\d{4})(?!\\d)");
	private static final Pattern TIME = Pattern.compile("^(\\d{2})(?::?(\\d{2})(?::?(\\d{2}))?)?");
	
	/** Granularity of a recognized date-like period. */
	public enum PeriodKind { DAY, WEEK, QUARTER, MONTH, YEAR }
	
	/**
	 * A date-like period recognized by digit shape alone: `2024-13-45` is
	 * as much a DAY as `2024-12-06`. Recognition is not calendar parsing -
	 * whether a value may be <i>typed</i> as an xsd date is a separate,
	 * stricter decision (see isIsoTypedValueValid), made at emission.
	 */
	public static final class ISO8601Period {
		public final PeriodKind kind;
		/** ISO basic form, padded: 20241206, 2026W05, 2025Q2, 202512, 2024. */
		public final String canonical;
		/** Text following the period, unmodified. */
		public final String remainder;
		
		ISO8601Period(PeriodKind kind, String canonical, String remainder) {
			this.kind = kind;
			this.canonical = canonical;
			this.remainder = remainder;
		}
	}
	
	/**
	 * The shared date-like grammar, anchored at the start of text, most
	 * specific period first, extended or basic spelling. Null when the
	 * text does not begin date-like. Slug canonicalization builds on
	 * this; extraction from prose (document time scopes, value asides)
	 * searches with the same shapes.
	 */
	public static ISO8601Period parseIsoPeriod(String text) {
		if (text == null) {
			throw new IllegalArgumentException("text must not be null");
		}
		Matcher m = DASHED_DATE.matcher(text);
		if (m.find()) {
			return new ISO8601Period(PeriodKind.DAY,
					m.group(1) + m.group(2) + m.group(3), text.substring(m.end()));
		}
		if ((m = RUNON_DATE.matcher(text)).find()) {
			return new ISO8601Period(PeriodKind.DAY,
					m.group(1) + m.group(2) + m.group(3), text.substring(m.end()));
		}
		if ((m = WEEK_PERIOD.matcher(text)).find()) {
			return new ISO8601Period(PeriodKind.WEEK,
					m.group(1) + "W" + pad2(m.group(2)), text.substring(m.end()));
		}
		if ((m = QUARTER_PERIOD.matcher(text)).find()) {
			return new ISO8601Period(PeriodKind.QUARTER,
					m.group(1) + "Q" + m.group(2), text.substring(m.end()));
		}
		if ((m = MONTH_PERIOD.matcher(text)).find()) {
			return new ISO8601Period(PeriodKind.MONTH,
					m.group(1) + m.group(2), text.substring(m.end()));
		}
		if ((m = BARE_YEAR.matcher(text)).find()) {
			return new ISO8601Period(PeriodKind.YEAR, m.group(1), text.substring(m.end()));
		}
		return null;
	}
	
	/**
	 * Canonical text for identity seeds: the slug rules when the input
	 * reads date-like, the input as written otherwise.
	 */
	public static String canonicalizePeriod(String raw) {
		String slug = parseDatedSlug(raw);
		return slug != null ? slug : raw;
	}
	
	/**
	 * Canonicalizes a date-prefixed log slug to ISO 8601 basic form
	 * (`(YYYY|YYYYMM|YYYYWww|YYYYQq|YYYYMMDD[Thh[mm[ss]]])[-note]`):
	 * fixed-width,
	 * chronologically sortable, and the first '-' after the period
	 * unambiguous between period and note. Returns null when the input
	 * does not begin with a recognizable ISO-shaped period (callers then
	 * mint per the round-3 identity rule and warn).
	 */
	public static String parseDatedSlug(String raw) {
		if (raw == null) {
			return null;
		}
		String s = raw.trim();
		while (!s.isEmpty() && ".,;:!)]}\"'".indexOf(s.charAt(s.length() - 1)) >= 0) {
			s = s.substring(0, s.length() - 1); // trailing prose junk
		}
		
		ISO8601Period period = parseIsoPeriod(s);
		if (period == null) {
			return null;
		}
		StringBuilder norm = new StringBuilder(period.canonical);
		s = period.remainder;
		boolean dayLevel = period.kind == PeriodKind.DAY;
		
		// Optional time, introduced by 'T' or whitespace, day level only.
		if (dayLevel && !s.isEmpty() && (s.charAt(0) == 'T' || s.charAt(0) == ' ')) {
			String rest = s.substring(1);
			Matcher tm = TIME.matcher(rest);
			if (tm.find()) {
				norm.append('T').append(tm.group(1));
				if (tm.group(2) != null) norm.append(tm.group(2));
				if (tm.group(3) != null) norm.append(tm.group(3));
				s = rest.substring(tm.end());
			}
		}
		
		// Optional note: everything after the first '-'.
		if (s.startsWith("-")) {
			if (s.length() > 1) {
				norm.append(s); // verbatim; interior dashes are part of the note
			}
		} else if (!s.isEmpty()) {
			return null; // leftover garbage after the period/time; not a clean slug
		}
		return norm.toString();
	}
	
	private static String pad2(String digits) {
		return digits.length() < 2 ? "0" + digits : digits;
	}
	
	/** notes: namespace IRI for a dated slug; throws when not date-prefixed. */
	public static String notesIri(String rawSlug) {
		return datedSlugIri(Namespaces.NOTES_NS, rawSlug);
	}
	
	/**
	 * Whether value is a calendar-valid ISO lexical form safe to type as
	 * xsd:date / xsd:gYearMonth / xsd:dateTime (hour-only times included).
	 * Guards against regex-only acceptance of `2025-02-30` or
	 * `2025-07-02T14, 2025-07-03T10` reaching typed literals: a mis-typed
	 * literal is worse than a reported-unparsed one.
	 */
	public static boolean isIsoTypedValueValid(String value) {
		try {
			if (value.matches("\\d{4}-\\d{2}-\\d{2}")) {
				java.time.LocalDate.parse(value);
				return true;
			}
			if (value.matches("\\d{4}-\\d{2}")) {
				java.time.YearMonth.parse(value);
				return true;
			}
			if (value.matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}")) {
				java.time.LocalDate.parse(value.substring(0, 10));
				return Integer.parseInt(value.substring(11)) <= 23;
			}
			if (value.matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}")) {
				java.time.LocalDateTime.parse(value + ":00");
				return true;
			}
			if (value.matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?")) {
				java.time.LocalDateTime.parse(value);
				return true;
			}
			return false;
		} catch (java.time.format.DateTimeParseException bad) {
			return false;
		}
	}
	
	private static final Pattern DATE_QUALIFIER =
			Pattern.compile("^(\\d{4})-(\\d{2})-(\\d{2})(?:T(\\d{2})(?::?(\\d{2})(?::?(\\d{2}))?)?)?");
	private static final Pattern RUNON_DATE_QUALIFIER = Pattern.compile(
			"^(\\d{4})(\\d{2})(\\d{2})(?!\\d)(?:T(\\d{2})(?::?(\\d{2})(?::?(\\d{2}))?)?)?(?!\\d)");
	private static final Pattern MONTH_QUALIFIER =
			Pattern.compile("^(\\d{4})-?(\\d{2})(?!-?\\d)");
	
	/**
	 * If a qualified-header qualifier (`.../2025-11-13`, `.../2025-11-13-16426A60`,
	 * or basic form `.../20251113`) begins with a valid ISO date(/time) down to
	 * month precision, returns the dashed ISO prefix (so it can become a
	 * `sosa:resultTime` typed literal); else null. Trailing text after the
	 * date(/time) (an id/note suffix) is ignored for the resultTime but does
	 * NOT block recognition. Weeks and quarters stay on their own caller
	 * branches (they carry togetl:* datatypes, not xsd).
	 */
	public static String isoDateTimeFromQualifier(String qualifier) {
		if (qualifier == null) {
			return null;
		}
		String t = qualifier.trim();
		if (t.matches("\\d{4}") && Integer.parseInt(t) >= 1) {
			return t;
		}
		Matcher m = DATE_QUALIFIER.matcher(t);
		if (m.lookingAt()) {
			String out = m.group(1) + "-" + m.group(2) + "-" + m.group(3);
			if (m.group(4) != null) {
				out += "T" + m.group(4)
						+ (m.group(5) != null ? ":" + m.group(5) : "")
						+ (m.group(6) != null ? ":" + m.group(6) : "");
			}
			if (isIsoTypedValueValid(out)) {
				return out;
			}
		}
		m = RUNON_DATE_QUALIFIER.matcher(t);
		if (m.lookingAt()) {
			String out = m.group(1) + "-" + m.group(2) + "-" + m.group(3);
			if (m.group(4) != null) {
				out += "T" + m.group(4)
						+ (m.group(5) != null ? ":" + m.group(5) : "")
						+ (m.group(6) != null ? ":" + m.group(6) : "");
			}
			if (isIsoTypedValueValid(out)) {
				return out;
			}
		}
		m = MONTH_QUALIFIER.matcher(t);
		if (m.lookingAt()) {
			String out = m.group(1) + "-" + m.group(2);
			try {
				java.time.YearMonth.parse(out);
				return out;
			} catch (java.time.format.DateTimeParseException badMonth) {
				return null;
			}
		}
		return null;
	}
	
	/**
	 * Deterministic `togetl:observation:<hash>` identity:
	 * hashed from the observation's feature, property, qualifier and raw value,
	 * so re-imports re-derive the same node and the loader upserts idempotently
	 * (no blank-node re-anonymization).
	 */
	public static String observationIri(String feature, String property,
			String qualifier, String rawValue) {
		// The qualifier hashes in canonical period form, so `2026-W50` and
		// `2026W50` re-derive the same node; non-period qualifiers (like
		// procedure slugs) pass through as written.
		String seed = String.join("\n",
				feature == null ? "" : feature,
				property == null ? "" : property,
				qualifier == null ? "" : canonicalizePeriod(qualifier),
				rawValue == null ? "" : rawValue);
		return mint("observations", shortSha256(seed.getBytes(StandardCharsets.UTF_8)));
	}
	
	/**
	 * Reusable measurement-procedure individual (e.g. "without-lid"). Staged in
	 * thingies: (instance space) typed sosa:Procedure; deterministic from the
	 * slug so the same procedure across bins/notes is one individual, promotable
	 * later without touching observation statements.
	 */
	public static String procedureIri(String slug) {
		String clean = slug == null ? "" : slug.trim().replaceAll("\\s+", "-");
		if (clean.isEmpty()) {
			throw new IllegalArgumentException("Procedure slug must not be empty");
		}
		return Namespaces.THINGIES_NS + "procedure:" + encodeKey(clean.toLowerCase(java.util.Locale.ROOT));
	}
	
	/** prints: namespace IRI for a dated slug; throws when not date-prefixed. */
	public static String printsIri(String rawSlug) {
		return datedSlugIri(Namespaces.PRINTS_NS, rawSlug);
	}
	
	private static final Pattern PRINT_CANON =
			Pattern.compile("^\\d{8}T\\d{2}(\\d{2})?(\\d{2})?(-[A-Z][A-Z0-9])?$");
	
	/**
	 * Whether raw is a print-event date+note slug: day-level period plus
	 * time, optional machine-code suffix. Decided on the canonical form, so
	 * the extended and basic spellings (`2024-09-28T19:52-KM` and
	 * `20240928T1952-KM`) always agree on both classification and IRI.
	 */
	public static boolean isPrintSlug(String raw) {
		String canon = parseDatedSlug(raw);
		return canon != null && PRINT_CANON.matcher(canon).matches();
	}
	
	/**
	 * The machine code of a print slug (`KM` from `2024-09-28T19:52-KM`),
	 * read off the canonical form so every separator spelling agrees.
	 * Null when raw is not a print slug or carries no code.
	 */
	public static String printerCode(String raw) {
		String canon = parseDatedSlug(raw);
		if (canon == null || !PRINT_CANON.matcher(canon).matches()) {
			return null;
		}
		int dash = canon.lastIndexOf('-');
		return dash < 0 ? null : canon.substring(dash + 1);
	}
	
	private static String datedSlugIri(String namespace, String rawSlug) {
		String normalized = parseDatedSlug(rawSlug);
		if (normalized == null) {
			throw new IllegalArgumentException("Not a dated slug: '" + rawSlug + "'");
		}
		return namespace + encodeKey(normalized);
	}
	
	public static String sha256(byte[] bytes) {
		if (bytes == null) {
			throw new IllegalArgumentException("bytes must not be null");
		}
		MessageDigest digest;
		try {
			digest = MessageDigest.getInstance("SHA-256");
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("SHA-256 is unavailable", e);
		}
		return hex(digest.digest(bytes));
	}
	
	public static String shortSha256(byte[] bytes) {
		return sha256(bytes).substring(0, 16);
	}
	
	/**
	 * Percent-encodes a key segment. Colons are kept because they are legal in
	 * a tag URI key and make nested identities readable.
	 */
	public static String encodeKey(String key) {
		byte[] bytes = key.getBytes(StandardCharsets.UTF_8);
		StringBuilder out = new StringBuilder(bytes.length);
		for (byte b : bytes) {
			int c = b & 0xFF;
			if (isKeySafe(c)) {
				out.append((char) c);
			} else {
				out.append('%');
				out.append(HEX[c >>> 4]);
				out.append(HEX[c & 0x0F]);
			}
		}
		return out.toString();
	}
	
	private static boolean isKeySafe(int c) {
		if (c >= 'A' && c <= 'Z') return true;
		if (c >= 'a' && c <= 'z') return true;
		if (c >= '0' && c <= '9') return true;
		switch (c) {
			case '-': case '.': case '_': case '~': case ':':
				return true;
			default:
				return false;
		}
	}
	
	private static void checkType(String type) {
		if (type == null || type.isEmpty()) {
			throw new IllegalArgumentException("Identifier type must not be empty");
		}
		char first = type.charAt(0);
		if (first < 'a' || first > 'z') {
			throw new IllegalArgumentException("Identifier type must start with a lowercase letter: " + type);
		}
		for (int i = 1; i < type.length(); i++) {
			char c = type.charAt(i);
			if (!((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '-')) {
				throw new IllegalArgumentException("Identifier type must be a lowercase slug: " + type);
			}
		}
	}
	
	public static String hex(byte[] bytes) {
		char[] chars = new char[bytes.length * 2];
		for (int i = 0; i < bytes.length; i++) {
			int b = bytes[i] & 0xFF;
			chars[i * 2] = HEX[b >>> 4];
			chars[i * 2 + 1] = HEX[b & 0x0F];
		}
		return new String(chars);
	}
}
