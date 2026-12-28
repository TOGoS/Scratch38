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
	
	private Identifiers() { throw new RuntimeException("Don't instantiate me, bro!"); }
	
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
	
	// Open letter part: ANY WS+-letters+-+digits shares the
	// Workspool OID base; the prefix hints at the class, rdf:type refines it.
	// ("ID p180"-style page suffixes are shorthand, expanded upstream by
	// shortNameToUris - this grammar knows single ids only.)
	static final Pattern   WSWHATEVER_PATTERN = Pattern.compile("^WS[A-Z]+-(\\d+)$");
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
	static final Pattern GFM_PARTNAME_PATTERN = Pattern.compile("^gfm(\\d{1,5})$");
	static final Pattern  BT_PARTNAME_PATTERN = Pattern.compile( "^bt(\\d{1,5})$");
	static final Pattern   P_PARTNAME_PATTERN = Pattern.compile(  "^p(\\d{1,5})$");
	static final Pattern    M4909T_PATTERN = Pattern.compile("^M4909T-(\\d+)$");
	// Checked AFTER the bare part patterns: p1150 is a part, p1150a its gcode
	// variant (lowercase-led tail). Five digits warns; it's been all typos.
	private static final String PART_HEAD = "(?:p|gfm|bt)";
	private static final String PART_NUMBER = "\\d{1,5}";
	static final Pattern GCODE_VARIANT_PATTERN =
		Pattern.compile("^" + PART_HEAD + PART_NUMBER + "[a-z][a-z0-9]{0,2}$");
	static final Pattern SLICER_CONFIG_PATTERN = Pattern.compile("^S\\d+$");
	static final Pattern  PART_BASE_PATTERN = Pattern.compile("^" + PART_HEAD + PART_NUMBER + "$");
	// TGx-family part/G-code IDs — TGC211, TGC211b, TGC11Hi, TGE111y, TGPA550e —
	// deliberately loose; part/gcode/version roles are not distinguished, so
	// the whole family shares one provisional namespace (Namespaces.TOGRIDPILE_NS).
	static final Pattern TOGRIDPILE_PATTERN =
		Pattern.compile("^TG[A-Z]{1,2}\\d{2}[0-9A-Za-z]{1,2}$");
	
	/** Part ids over four digits parse (up to five) but are all typos so far: warn. */
	private static final Pattern OVERLONG_PART_ID =
		Pattern.compile("^" + PART_HEAD + "\\d{5}");
	public static boolean isOverlongPartId(String shortName) {
		return shortName != null && OVERLONG_PART_ID.matcher(shortName).lookingAt();
	}
	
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
		if( TOGRIDPILE_PATTERN.matcher(k).matches() ) {
			return "gcode"; // series ids and their tails share one staging kind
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
			return Namespaces.WSITEM_NS + m.group(1);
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
		// TGx-family ids, bare or tailed, share one staging namespace.
		if( TOGRIDPILE_PATTERN.matcher(shortName).matches() ) {
			return Namespaces.TOGRIDPILE_NS + shortName;
		}
		// Slicer profiles (S0675) stage in the same thingies:slicer:print:
		// space the table rows and slicerRef parser emit (four-slot grammar).
		if( (m = SLICER_CONFIG_PATTERN.matcher(shortName)).matches() ) {
			return Namespaces.THINGIES_NS + "slicer:print:" + shortName;
		}
		// Variant gcode ids (p1610t, bt008a, p2186a8c) name a slicing output
		// of a base part; staged as gcode entities until the owner rules a
		// real arc.
		if( (m = GCODE_VARIANT_PATTERN.matcher(shortName)).matches() ) {
			return Namespaces.THINGIES_NS + "gcode:" + shortName;
		}
		throw new IllegalArgumentException("Don't know how to URN-ify '"+shortName+"'");
	}
	
	/**
	 * The plural of {@link #shortNameToUri}, accepting the author's
	 * list/range shorthand in the numeric part of a prefix-style id:
	 * comma-separated numbers ({@code WSITEM-1234,567}, {@code p195,197}),
	 * two-dot inclusive ranges ({@code p1009..1015}), and mixtures
	 * ({@code p1001,1005..1009} - the range binds tighter than the comma).
	 * A trailing space-separated page part takes the same syntax and
	 * multiplies over the ids: {@code WSITEM-1234,567 p76,78} reads
	 * "documented on pages 76 and 78 of each" - the page list iterates
	 * over whatever the id list returned. A plain (non-shorthand) name
	 * yields the one-element answer; null means nothing in the expansion
	 * parses as a short name (including descending or over-cap ranges:
	 * typos are miss-parsed, not fanned out).
	 */
	public static java.util.List<String> shortNameToUris(String shortName) {
		if (shortName == null) {
			return null;
		}
		String name = shortName.trim();
		if (name.isEmpty()) {
			return null;
		}
		// An id part, then optionally " p<pageRun>" (only page lists follow
		// whitespace; ids themselves contain none).
		String idPart = name;
		String pageRun = null;
		int sp = name.indexOf(' ');
		if (sp >= 0) {
			idPart = name.substring(0, sp);
			String tail = name.substring(sp + 1).trim();
			if (!tail.startsWith("p")) {
				return null;
			}
			pageRun = tail.substring(1);
			if (!NUM_RUN_PATTERN.matcher(pageRun).matches()) {
				return null;
			}
		}
		// Split the id into its prefix (through the first digit) and the run.
		Matcher m = PREFIXED_RUN_PATTERN.matcher(idPart);
		if (!m.matches()) {
			return null;
		}
		java.util.List<String> ids = new java.util.ArrayList<String>();
		java.util.List<String> numbers = expandRun(m.group(2));
		if (numbers == null) {
			return null;
		}
		for (String num : numbers) {
			ids.add(m.group(1) + num);
		}
		java.util.List<String> pages = new java.util.ArrayList<String>();
		pages.add(null);
		if (pageRun != null) {
			pages.clear();
			java.util.List<String> pageNumbers = expandRun(pageRun);
			if (pageNumbers == null) {
				return null;
			}
			pages.addAll(pageNumbers);
		}
		if ((long) ids.size() * pages.size() > SHORTNAME_EXPANSION_LIMIT) {
			return null;
		}
		java.util.List<String> uris = new java.util.ArrayList<String>();
		for (String id : ids) {
			String base;
			try {
				base = shortNameToUri(id);
			} catch (IllegalArgumentException notAnId) {
				return null; // reject whole: a half-expanding list is a typo
			}
			for (String page : pages) {
				uris.add(page == null ? base : base + "#p" + page);
			}
		}
		return uris;
	}
	
	/** Cap on list/range fan-out: bigger is a typo (or a bomb), not an id list. */
	public static final int SHORTNAME_EXPANSION_LIMIT = 100;
	
	/** One id's numeric part: bare numbers and lo..hi spans, comma-separated. */
	private static final String RUN_SYNTAX = "\\d+(?:\\.\\.\\d+)?(?:,\\d+(?:\\.\\.\\d+)?)*";
	private static final Pattern NUM_RUN_PATTERN =
		Pattern.compile("^(" + RUN_SYNTAX + ")$");
	private static final Pattern PREFIXED_RUN_PATTERN =
		Pattern.compile("^([A-Za-z][A-Za-z0-9-]*?)(" + RUN_SYNTAX + ")$");
	
	/**
	 * Expands one run to its member numbers, as written (single tokens keep
	 * their exact spelling, incl. zero padding; spans fill inclusively,
	 * padding to the wider endpoint). Returns {@code null} on a descending
	 * span or when the member count would exceed
	 * {@link #SHORTNAME_EXPANSION_LIMIT}; never returns more than that many
	 * elements.
	 */
	private static java.util.List<String> expandRun(String run) {
		java.util.List<String> out = new java.util.ArrayList<String>();
		for (String item : run.split(",")) {
			int dots = item.indexOf("..");
			if (dots < 0) {
				out.add(item);
			} else {
				String loText = item.substring(0, dots);
				String hiText = item.substring(dots + 2);
				long lo;
				long hi;
				try {
					lo = Long.parseLong(loText);
					hi = Long.parseLong(hiText);
				} catch (NumberFormatException bogus) {
					return null;
				}
				// hi - lo (not hi - lo + 1) so a lo=0, hi=Long.MAX_VALUE
				// span can't overflow the count into passing the cap.
				if (hi < lo || hi - lo >= SHORTNAME_EXPANSION_LIMIT) {
					return null;
				}
				// "042..045" stays zero-padded; "1009..1015" stays plain.
				boolean pad = (loText.length() > 1 && loText.charAt(0) == '0')
					|| (hiText.length() > 1 && hiText.charAt(0) == '0');
				int width = Math.max(loText.length(), hiText.length());
				for (long n = lo; n <= hi; n++) {
					out.add(pad ? String.format("%0" + width + "d", n) : Long.toString(n));
				}
			}
			// Cumulative cap: a run of many small spans must not add up past
			// the limit any more than one big span may.
			if (out.size() > SHORTNAME_EXPANSION_LIMIT) {
				return null;
			}
		}
		return out;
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
	// (not one mega-regex) keeps numeric suffixes from being mistaken for
	// date parts; calendar validity is decided at typing, not here.
	//
	// HMM: Could we maybe do all this with one regex, dashes optional? -- TOG/2026-12-20T13
	private static final Pattern DASHED_DATE = Pattern.compile("^(\\d{4})-(\\d{2})-(\\d{2})");
	private static final Pattern RUNON_DATE = Pattern.compile("^(\\d{4})(\\d{2})(\\d{2})(?!\\d)");
	private static final Pattern WEEK_PERIOD = Pattern.compile("^(\\d{4})-?[Ww](\\d{1,2})(?!\\d)");
	private static final Pattern QUARTER_PERIOD = Pattern.compile("^(\\d{4})-?[Qq](\\d)(?!\\d)");
	private static final Pattern MONTH_PERIOD = Pattern.compile("^(\\d{4})-?(\\d{2})(?!-?\\d)");
	private static final Pattern BARE_YEAR = Pattern.compile("^(\\d{4})(?!\\d)");
	private static final Pattern TIME = Pattern.compile("^(\\d{2})(?::?(\\d{2})(?::?(\\d{2})(\\.\\d+)?)?)?");
	// Org/RFC weekday word decorating a day date ("2026-11-03 Tue 14:22");
	// a required gap plus the trailing lookahead keep glued words
	// ("Sundyke", "20261103Sun") and dash-notes ("Tue-rewrite") unread.
	private static final Pattern WEEKDAY_LEAD = Pattern.compile(
		"^\\s+(Mon|Monday|Tue|Tues|Tuesday|Wed|Wednes|Wednesday|Thu|Thurs|Thursday"
		+ "|Fri|Friday|Sat|Satur|Saturday|Sun|Sunday)(?![-A-Za-z])",
		Pattern.CASE_INSENSITIVE);
	
	/**
	 * Temporal precision of a recognized date-like slug, coarsest to
	 * finest. The finest component present wins: a slug with a time is
	 * HOUR, MINUTE, or SECOND, and {@link DatedSlug#getDatePart} is still
	 * the day that time falls in.
	 */
	public enum Precision { YEAR, MONTH, WEEK, QUARTER, DAY, HOUR, MINUTE, SECOND }
	
	/**
	 * A date-like slug parsed by shape alone: canonical date+time and an
	 * optional note suffix. `2024-13-45` is as much a DAY slug as
	 * `2024-12-06`; whether a value may be <i>typed</i> as an xsd date is a
	 * separate, stricter decision (see isIso8601DateStringValid).
	 */
	public static final class DatedSlug {
		/** Finest precision present in this slug. */
		public final Precision precision;
		/** Canonical date+time: 20241206, 2026W05, 20261206T1430. */
		public final String dateTime;
		/** Verbatim text after the first '-', without the dash; "" when absent. */
		public final String suffix;
		
		DatedSlug(Precision precision, String dateTime, String suffix) {
			this.precision = precision;
			this.dateTime = dateTime;
			this.suffix = suffix;
		}
		
		public boolean hasSuffix() {
			return !suffix.isEmpty();
		}
		
		/** Date part only: 20241206, 2026W05, 202512, 2024. */
		public String getDatePart() {
			switch (precision) {
			case YEAR: return dateTime.substring(0, 4);
			case MONTH:
			case QUARTER: return dateTime.substring(0, 6);
			case WEEK: return dateTime.substring(0, 7);
			default: return dateTime.substring(0, 8);
			}
		}
		
		/** Time part, "" or "hh[mm[ss[.fff]]]". */
		public String getTimePart() {
			String rest = dateTime.substring(getDatePart().length());
			return rest.isEmpty() ? rest : rest.substring(1); // drop the 'T'
		}
		
		/**
		 * Extended-form rendering: 2024, 2024-12, 2024-W50, 2024-12-06,
		 * 2024-12-06T14, ... (quarter, which ISO 8601 does not define,
		 * renders as 2024-Q2). Unlike {@link #toCanonicalSlug} this is the
		 * human/xsd spelling.
		 */
		public String toIso8601String() {
			switch (precision) {
			case YEAR:
				return dateTime;
			case MONTH:
				return dateTime.substring(0, 4) + "-" + dateTime.substring(4, 6);
			case WEEK:
				return dateTime.substring(0, 4) + "-W" + dateTime.substring(5, 7);
			case QUARTER:
				return dateTime.substring(0, 4) + "-Q" + dateTime.substring(5, 6);
			default:
				String dayStr = dateTime.substring(0, 4) + "-"
				              + dateTime.substring(4, 6) + "-"
				              + dateTime.substring(6, 8);
				switch( precision ) {
				case DAY   : return dayStr                     ;
				case HOUR  : return dayStr                     + "T"
				                  + dateTime.substring( 9, 11) ;
				case MINUTE: return dayStr                     + "T"
				                  + dateTime.substring( 9, 11) + ":"
				                  + dateTime.substring(11, 13) ;
				case SECOND: return dayStr                     + "T"
				                  + dateTime.substring( 9, 11) + ":"
				                  + dateTime.substring(11, 13) + ":"
				                  + dateTime.substring(13    ) ;
				default: throw new IllegalArgumentException("Unrecognised precision: "+precision);
				}
			}
		}
		
		/** Fixed-width, chronologically sortable: dateTime[-suffix]. */
		public String toCanonicalSlug() {
			return dateTime + (suffix.isEmpty() ? "" : "-" + suffix);
		}
		
		public @Override String toString() {
			return "DatedSlug{" + toCanonicalSlug() + "}";
		}
		
		public @Override boolean equals(Object other) {
			if( !(other instanceof DatedSlug) ) return false;
			DatedSlug that = (DatedSlug)other;
			return precision == that.precision    &&
			       dateTime.equals(that.dateTime) &&
			       suffix  .equals(that.suffix)   ;
		}
		
		public @Override int hashCode() {
			return java.util.Objects.hash(precision, dateTime, suffix);
		}
	}
	
	private static final class PeriodMatch {
		final Precision precision;
		final String date;
		final String remainder;
		
		PeriodMatch(Precision precision, String date, String remainder) {
			this.precision = precision;
			this.date = date;
			this.remainder = remainder;
		}
	}
	
	/**
	 * The shared date-like grammar, anchored at the start of text, most
	 * specific period first, extended or basic spelling. Null when the
	 * text does not begin date-like.
	 */
	private static PeriodMatch matchPeriod(String text) {
		Matcher m = DASHED_DATE.matcher(text);
		if( m.find() ) return new PeriodMatch(
		        Precision.DAY,
			m.group(1) + m.group(2) + m.group(3),
			text.substring(m.end())
		);
		if( (m = RUNON_DATE.matcher(text)).find() ) return new PeriodMatch(
			Precision.DAY,
			m.group(1) + m.group(2) + m.group(3),
			text.substring(m.end())
		);
		if( (m = WEEK_PERIOD.matcher(text)).find() ) return new PeriodMatch(
			Precision.WEEK,
			m.group(1) + "W" + pad2(m.group(2)),
			text.substring(m.end())
	        );
		if( (m = QUARTER_PERIOD.matcher(text)).find() ) return new PeriodMatch(
			Precision.QUARTER,
			m.group(1) + "Q" + m.group(2),
			text.substring(m.end())
	        );
		if( (m = MONTH_PERIOD.matcher(text)).find() ) return new PeriodMatch(
			Precision.MONTH,
			m.group(1) + m.group(2),
			text.substring(m.end())
	        );
		if( (m = BARE_YEAR.matcher(text)).find() ) return new PeriodMatch(
		        Precision.YEAR,
			m.group(1),
			text.substring(m.end())
		);
		return null;
	}
	
	
	/**
	 * Canonical text for identity seeds: the slug rules when the input
	 * reads date-like, the input as written otherwise.
	 */
	public static String canonicalizePeriod(String raw) {
		DatedSlug slug = parseDatedSlug(raw);
		if (slug == null) {
			slug = parseDate(raw);
		}
		return slug != null ? slug.toCanonicalSlug() : raw;
	}
	
	/**
	 * Parses a date-prefixed slug into its parts
	 * (`(YYYY|YYYYMM|YYYYWww|YYYYQq|YYYYMMDD[Thh[mm[ss]]])[-note]`).
	 * Recognition is by shape only; calendar validity is the typing
	 * decision's job (isIso8601DateStringValid). Returns null when the input
	 * does not begin with a recognizable ISO-shaped period, or carries
	 * text that is neither an optional time nor a '-note'.
	 */
	public static DatedSlug parseDatedSlug(String raw) {
		return parseDatedSlug(raw, true, false);
	}
	
	/**
	 * Parses a whole written *date or period* — `2026-11-03`, `2026-W50`,
	 * with an optional org/RFC weekday word and time on day-level dates
	 * (`2026-11-03 Tue 14:22`).
	 * Neighbour of {@link #parseDatedSlug}, deliberately wider and
	 * narrower: wider because a date spelling carries the weekday word a
	 * slug never does; narrower because a date carries no note suffix —
	 * anything but a complete date/time is null, not a slug in disguise.
	 * Notation wrappers ({@code [...]} / {@code <...>}) belong to the
	 * producing format: its parser strips them before calling.
	 */
	public static DatedSlug parseDate(String text) {
		DatedSlug slug = parseDatedSlug(text, true, true);
		return slug != null && !slug.hasSuffix() ? slug : null;
	}
	
	/**
	 * The first date-like run in text, or null. Unlike {@link #parseDatedSlug}
	 * the run need not be the whole text - prose may follow - so this is the
	 * search form used for document time scopes. A day-level time is consumed
	 * when present; a trailing '-note' is not part of the result.
	 */
	public static DatedSlug findDatedSlug(String text) {
		if( text == null ) return null;
		for( int i = 0; i < text.length(); i++ ) {
			if( !Character.isDigit(text.charAt(i)) ) continue;
			DatedSlug slug = parseDatedSlug(text.substring(i), false, false);
			if( slug != null ) return slug;
		}
		return null;
	}
	
	private static DatedSlug parseDatedSlug(String raw, boolean requireEnd, boolean dateForm) {
		if (raw == null) {
			return null;
		}
		String s = raw.trim();
		while (!s.isEmpty() && ".,;:!)>]}\"'".indexOf(s.charAt(s.length() - 1)) >= 0) {
			s = s.substring(0, s.length() - 1); // trailing prose junk
		}
		
		PeriodMatch match = matchPeriod(s);
		if (match == null) {
			return null;
		}
		s = match.remainder;
		Precision precision = match.precision;
		String time = "";
		
		// The date form (never the slug form) tolerates an org/RFC weekday
		// word decorating a day-level date: "2026-11-03 Tue 14:22".
		if (dateForm && precision == Precision.DAY) {
			Matcher w = WEEKDAY_LEAD.matcher(s);
			if (w.lookingAt()) {
				s = s.substring(w.end());
			}
		}
		
		// Optional time, introduced by 'T' or whitespace, day level only.
		if (precision == Precision.DAY && !s.isEmpty() && (s.charAt(0) == 'T' || s.charAt(0) == ' ')) {
			String rest = s.substring(1);
			Matcher tm = TIME.matcher(rest);
			if (tm.find()) {
				StringBuilder t = new StringBuilder("T").append(tm.group(1));
				if (tm.group(2) != null) t.append(tm.group(2));
				if (tm.group(3) != null) t.append(tm.group(3));
				if (tm.group(4) != null) t.append(tm.group(4));
				time = t.toString();
				precision =
					tm.group(3) != null ? Precision.SECOND :
					tm.group(2) != null ? Precision.MINUTE :
					                     Precision.HOUR   ;
				s = rest.substring(tm.end());
			}
		}
		
		// Optional note: everything after the first '-', verbatim. In search
		// mode whatever follows the period/time is prose and is ignored.
		String suffix = "";
		if (requireEnd) {
			if (s.startsWith("-")) {
				suffix = s.substring(1);
			} else if (!s.isEmpty()) {
				return null; // leftover garbage after the date/time; not a clean slug
			}
		}
		return new DatedSlug(precision, match.date + time, suffix);
	}
	
	private static String pad2(String digits) {
		return digits.length() < 2 ? "0" + digits : digits;
	}
	
	/** notes: namespace IRI for a dated slug; throws when not date-prefixed. */
	public static String notesIri(String rawSlug) {
		return datedSlugIri(Namespaces.NOTES_NS, rawSlug);
	}
	
	/**
	 * Whether value is a calendar-valid ISO 8601 date string safe to type as
	 * xsd:date / xsd:gYearMonth / xsd:dateTime (hour-only times included).
	 * Guards against regex-only acceptance of `2025-02-30` or
	 * `2025-07-02T14, 2025-07-03T10` reaching typed literals: a mis-typed
	 * literal is worse than a reported-unparsed one.
	 */
	public static boolean isIso8601DateStringValid(String value) {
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
	
	private static boolean isPrinterCode(String suffix) {
		return suffix.matches("[A-Z][A-Z0-9]");
	}
	
	/**
	 * Extract printer code from print slug,
	 * e.g. `2024-09-28T19:52-KM` => `KM`.
	 * Null when raw is not a print slug or carries no code.
	 */
	public static String extractPrinterCodeFromSlug(String raw) {
		DatedSlug slug = parseDatedSlug(raw);
		return (
			slug != null &&
			!slug.getTimePart().isEmpty() &&
			isPrinterCode(slug.suffix)
		) ? slug.suffix : null;
	}
	
	/**
	 * Whether raw is a print-event slug, i.e. date+time + `-` + printer code.
	 * Accepts expanded and compact spellings, e.g. `2024-09-28T19:52-KM` and `20240928T1952-KM`.
	 */
	public static boolean isPrintSlug(String raw) {
		return extractPrinterCodeFromSlug(raw) != null;
	}
	
	private static String datedSlugIri(String namespace, String rawSlug) {
		DatedSlug slug = parseDatedSlug(rawSlug);
		if (slug == null) {
			throw new IllegalArgumentException("Not a dated slug: '" + rawSlug + "'");
		}
		return namespace + encodeKey(slug.toCanonicalSlug());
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
