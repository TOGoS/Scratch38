package net.nuke24.togetl.mapping;

import java.io.IOException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;

import net.nuke24.togetl.Namespaces;
import net.nuke24.togetl.etl.ImportReport;
import net.nuke24.togetl.etl.DocumentImport;
import net.nuke24.togetl.hash.BitprintScheme;
import net.nuke24.togetl.hash.SHA1Scheme;
import net.nuke24.togetl.ident.Identifiers;
import net.nuke24.togetl.rdf.IRI;
import net.nuke24.togetl.rdf.Literal;
import net.nuke24.togetl.rdf.Node;

/**
 * Value parsers named by mapping tables.
 */
public final class ValueParsers {
	// In the future we will probably want to choose a prefix based on source and file type.
	// The name should not really matter, it is more of a hint in case data from different domains
	// ends up hosted in different places.  That said, suggested domains:
	// - `music-files` for music-related things (including cover art, which are image files)
	// - `picture-files` for images in general
	// - `3dp-files` for STLs, G-code (but not renderings; those go in `picture-files`)
	// - `wherever-files` as a default for anything else
	// Wired up now: 3dp-files (stl) and picture-files (image suffixes).
	// music-files is chosen per-source via the registry file-host, not by suffix;
	// G-code can join `3dp-files` when such fileRefs appear.
	private static final String WHEREVER_GATEWAY_PREFIX = "http://wherever-files.nuke24.net/uri-res/raw/";
	private static final String THREEDP_GATEWAY_PREFIX = "http://3dp-files.nuke24.net/uri-res/raw/";
	private static final String PICTURE_GATEWAY_PREFIX = "http://picture-files.nuke24.net/uri-res/raw/";
	// File name suffixes that unambiguously denote an image.
	private static final String[] IMAGE_SUFFIXES = {
			".png", ".jpg", ".jpeg", ".gif", ".webp", ".svg", ".bmp", ".tif", ".tiff"
	};
	// Any uri-res gateway on nuke24.net counts as canonical, including
	// registry hosts not named below; hosts are validated at
	// registry load (SourceRegistry), so this need not enumerate them.
	private static final Pattern GATEWAY_URI_PATTERN = Pattern.compile(
			"^https?://[A-Za-z0-9_-]+\\.nuke24\\.net/uri-res/raw/.*");
	private static final Map<String, ValueParser> PARSERS = new LinkedHashMap<String, ValueParser>();
	
	static {
		PARSERS.put("plain", new PlainParser());
		PARSERS.put("iri", new IriParser());
		PARSERS.put("fileRef", new FileRefParser());
		PARSERS.put("csv", new CsvParser());
		PARSERS.put("csvPartRef", new CsvPartRefParser());
		PARSERS.put("partRef", new PartRefParser());
		PARSERS.put("number", new NumberParser());
		PARSERS.put("quantity", new QuantityParser());
		PARSERS.put("observation", new ObservationParser());
		PARSERS.put("refOrPlain", new RefOrPlainParser());
		PARSERS.put("slicerRef", new SlicerRefParser());
		PARSERS.put("bareItemRef", new BareItemRefParser());
		PARSERS.put("ignore", new IgnoreParser());
		PARSERS.put("coat", new CoatParser());
		PARSERS.put("operation", new OperationParser());
		PARSERS.put("timestamp", new TimestampParser());
		PARSERS.put("bool", new BoolParser());
		PARSERS.put("x-rdf-subject", new XRdfSubjectParser());
	}
	
	private ValueParsers() {
	}
	
	/**
	 * The uri-res gateway prefix for a filename: STLs
	 * belong on `3dp-files` and image files on `picture-files`; anything else
	 * defaults to `wherever-files`. A source document with a registered
	 * `file-host` overrides the suffix rules entirely: its whole
	 * corpus lives under one host.
	 */
	private static String fileGatewayPrefix(DocumentImport source, String filename) {
		String host = source == null ? null : source.getFileHost();
		if (host != null && !host.isEmpty()) {
			return "http://" + host + ".nuke24.net/uri-res/raw/";
		}
		String lower = filename.toLowerCase(Locale.ROOT);
		if (lower.endsWith(".stl")) {
			return THREEDP_GATEWAY_PREFIX;
		}
		for (String suffix : IMAGE_SUFFIXES) {
			if (lower.endsWith(suffix)) {
				return PICTURE_GATEWAY_PREFIX;
			}
		}
		return WHEREVER_GATEWAY_PREFIX;
	}
	
	private static boolean isFileGatewayUri(String uri) {
		return GATEWAY_URI_PATTERN.matcher(uri).matches();
	}
	
	public static ValueParser byName(String name) {
		ValueParser parser = PARSERS.get(name);
		if (parser == null) {
			throw new IllegalArgumentException(
					"Unknown value parser: " + name + " (known: " + PARSERS.keySet() + ")");
		}
		return parser;
	}
	
	public static boolean isKnown(String name) {
		return PARSERS.containsKey(name);
	}
	
	/** The names mapping tables may reference in the valueParser column. */
	public static Set<String> names() {
		return PARSERS.keySet();
	}
	
	/**
	 * Only well-known URI schemes become IRIs. A value such as
	 * {@code ttp://example/} is kept as written and reported instead of being
	 * silently corrected.
	 */
	public static boolean isAcceptableIri(String value) {
		if (value == null || value.isEmpty() || containsWhitespace(value)) {
			return false;
		}
		int colon = value.indexOf(':');
		if (colon <= 0) {
			return false;
		}
		String scheme = value.substring(0, colon).toLowerCase(Locale.ROOT);
		return "http".equals(scheme)
				|| "https".equals(scheme)
				|| "urn".equals(scheme)
				|| "tag".equals(scheme)
				|| "file".equals(scheme)
				|| "ftp".equals(scheme)
				|| "mailto".equals(scheme)
				|| "data".equals(scheme)
				|| "x-git-object".equals(scheme)
				|| "doke-entry".equals(scheme);
	}
	
	private static boolean containsWhitespace(String value) {
		for (int i = 0; i < value.length(); i++) {
			if (Character.isWhitespace(value.charAt(i))) {
				return true;
			}
		}
		return false;
	}
	
	/**
	 * The reference part of a header value. A semicolon preceded by whitespace starts
	 * an annotation (e.g. {@code p2326 ; shorter and slimmer}), which is not part of the
	 * reference. A semicolon without preceding whitespace is part of the value.
	 * Slated to collapse onto {@link ReflistesqueParser} once its remaining callers
	 * ({@code iri}, {@code fileRef}, {@code timestamp}) take the shared tokenizer.
	 */
	private static String referenceValue(String value) {
		for (int i = 1; i < value.length(); ++i) {
			if (value.charAt(i) == ';' && Character.isWhitespace(value.charAt(i - 1))) {
				return value.substring(0, i).trim();
			}
		}
		return value;
	}
	
	/** Comma-split for literal lists ({@code csv}); its single-comma-per-paren
	 *  protection is weaker than {@link ReflistesqueParser}'s, slated to collapse
	 *  onto it when csv rows port. */
	private static String[] splitCsv(String value) {
		// commas inside parentheses annotate, they do not separate lists
		String[] raw = value.replaceAll("\\(([^)]*),([^)]*)\\)", "($1;$2)").split(",");
		int count = 0;
		String[] trimmed = new String[raw.length];
		for (String item : raw) {
			String candidate = item.trim();
			if (!candidate.isEmpty()) {
				trimmed[count++] = candidate;
			}
		}
		if (count == raw.length) {
			return trimmed;
		}
		String[] result = new String[count];
		System.arraycopy(trimmed, 0, result, 0, count);
		return result;
	}
	
	private static void emitIriOrAsWritten(ValueParserContext context, String value) throws IOException {
		// Alias (CURIE) expansion mirrors the predicate column: vocab files
		// may write `subproperty-of: dcterms:identifier` instead of spelling
		// out http://purl.org/dc/terms/ .
		String fixed = Identifiers.fixOidEnterpriseTypo(value);
		if (!fixed.equals(value)) {
			context.report(ImportReport.OID_ENTERPRISE_TYPO);
		}
		String expanded = Namespaces.newAliasTable().expand(fixed);
		if (isAcceptableIri(expanded)) {
			context.emit(IRI.of(expanded));
		} else {
			context.report(ImportReport.INVALID_IRI);
			context.emit(Literal.of(expanded));
			context.emitRaw(context.getSubject(), Namespaces.TOGETL_AS_WRITTEN, Literal.of(value));
		}
	}
	
	/**
	 * Legacy free-text `coat:` header -> a conservative, LOSSLESS reification: mints a hash-keyed workshop:CoatApplication
	 * activity (prov:Activity lineage) attached to the entry via
	 * workshop:appliedTo; extracts the leading substance phrase as a
	 * workshop:substanceName LITERAL (never guessed into a WSTYPE - no structure
	 * guessing); a cleanly extractable date becomes prov:atTime; the entire
	 * raw string is always preserved as togetl:asWritten. Parentheticals
	 * (method/location/count,
	 * ~94% dates per corpus analysis) are NOT parsed into structure yet -
	 * deliberately, pending owner review of the taxonomy.
	 */
	private static final class CoatParser implements ValueParser {
		@Override
		public void parse(ValueParserContext context) throws IOException {
			String raw = context.getHeader().getValue().trim();
			if (raw.isEmpty()) {
				context.report(ImportReport.EMPTY_VALUE);
				return;
			}
			String item = context.getSubject().toString();
			String activity = Identifiers.mint("activities",
					Identifiers.shortSha256(
							(item + "\n" + raw).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
			IRI actIri = IRI.of(activity);
			IRI coatClass = IRI.of(Namespaces.WORKSHOP_NS + "CoatApplication");
			context.emitRaw(actIri, Namespaces.RDF_TYPE, coatClass);
			context.emitRaw(actIri, Namespaces.RDF_TYPE, Namespaces.PROV_ACTIVITY);
			context.emitRaw(actIri, IRI.of(Namespaces.WORKSHOP_NS + "appliedTo"), context.getSubject());
			context.emitRaw(actIri, Namespaces.TOGETL_AS_WRITTEN, Literal.of(raw));
			// leading substance: cut at first " (", " @", or trailing date-only
			String substance = raw;
			int cut = substance.indexOf(" (");
			int at = substance.indexOf(" @");
			if (cut < 0 || (at >= 0 && at < cut)) {
				cut = at;
			}
			if (cut > 0) {
				substance = substance.substring(0, cut).trim();
			}
			if (!substance.isEmpty()) {
				context.emitRaw(actIri, IRI.of(Namespaces.WORKSHOP_NS + "substanceName"), Literal.of(substance));
			}
			// date anywhere in the string: only adopt when unambiguous (a
			// standalone yyyy[-mm[-dd][Thh...]] token), else asWritten covers it
			java.util.regex.Matcher m = java.util.regex.Pattern
					.compile("(?<!\\d)(\\d{4}(?:-\\d{2}(?:-\\d{2})?)?(?:T\\d{2}(?::\\d{2}(?::\\d{2})?)?)?)(?!\\d)")
					.matcher(raw);
			if (m.find()) {
				Literal atTime = parseTemporalLiteral(m.group(1));
				if (atTime != null) {
					context.emitRaw(actIri, IRI.of(Namespaces.PROV_NS + "atTime"), atTime);
				}
			}
			context.report(ImportReport.AS_WRITTEN_FIELD);
		}
	}
	
	private static final class PlainParser implements ValueParser {
		@Override
		public void parse(ValueParserContext context) throws IOException {
			context.emit(Literal.of(context.getHeader().getValue()));
		}
	}
	
	private static final class IriParser implements ValueParser {
		@Override
		public void parse(ValueParserContext context) throws IOException {
			emitIriOrAsWritten(context, referenceValue(context.getHeader().getValue()).trim());
		}
	}
	
	private static final class FileRefParser implements ValueParser {
		@Override
		public void parse(ValueParserContext context) throws IOException {
			FileRef ref = parseFileRef(referenceValue(context.getHeader().getValue()));
			if (ref.uri == null && ref.name == null) {
				// Nothing to describe: emit no dangling file node;
				// The empty value itself is the reportable fact.
				context.report(ImportReport.EMPTY_VALUE);
				return;
			}
			boolean hasHashUri = ref.uri != null
					&& (ref.uri.startsWith(BitprintScheme.BITPRINTURNPREFIX)
							|| ref.uri.startsWith(SHA1Scheme.SHA1URNPREFIX));
			boolean hasName = ref.name != null && !ref.name.isEmpty();
			Node object;
			if (ref.uri != null && isAcceptableIri(ref.uri)) {
				object = IRI.of(hasName && hasHashUri
						? gatewayUri(context.getSource(), ref)
						: ref.uri);
			} else {
				object = context.blankNode("file", 0);
			}
			context.emit(object);
			boolean isCanonicalGatewayResource =
					(object instanceof IRI)
					&& isFileGatewayUri(object.toString());
			if (!isCanonicalGatewayResource
					&& ref.name != null
					&& !ref.name.isEmpty()) {
				context.emitRaw(object, Namespaces.GENERAL_FILENAME, Literal.of(ref.name));
			}
			if (!isCanonicalGatewayResource) {
				context.emitRaw(object, Namespaces.RDF_TYPE, Namespaces.TOGETL_FILE);
			}
			if (ref.uri != null && !isAcceptableIri(ref.uri)) {
				context.report(ImportReport.INVALID_IRI);
				context.emitRaw(context.getSubject(), Namespaces.TOGETL_AS_WRITTEN, Literal.of(ref.uri));
			}
		}
		
		private static String gatewayUri(DocumentImport source, FileRef ref) {
			return fileGatewayPrefix(source, ref.name)
					+ Identifiers.encodeKey(ref.uri)
					+ "/"
					+ Identifiers.encodeKey(ref.name);
		}
	}
	
	private static final class CsvParser implements ValueParser {
		@Override
		public void parse(ValueParserContext context) throws IOException {
			String[] values = splitCsv(context.getHeader().getValue());
			if (values.length == 0) {
				context.emit(Literal.of(""));
				return;
			}
			for (String value : values) {
				context.emit(Literal.of(value));
			}
		}
	}
	
	/**
	 * see-also / members / member-of / related-to / applied-to and friends: a
	 * reference list. Routed through the tokenize-then-interpret pipeline -
	 * {@link ReflistesqueParser#REF_LIST_PARSER} splits on {@code ", "} and
	 * spaced {@code " / "} (so tag-URI commas and item+page idioms survive),
	 * then {@link ReflistesqueInterpreter#REFS_STRICT} requires every phrase
	 * to resolve, reporting + literalizing any miss. Comment leaves are
	 * ignored (owner ruling for see-also-style headers).
	 */
	private static final class CsvPartRefParser implements ValueParser {
		@Override
		public void parse(ValueParserContext context) throws IOException {
			ReflistesqueInterpreter.REFS_STRICT.apply(
				ReflistesqueParser.REF_LIST_PARSER.apply(context.getHeader().getValue()),
				context);
		}
	}
	
	/**
	 * Single-reference headers (stacks-on, nests-inside, subject, stl ids):
	 * the same strict pipeline as csvPartRef - values that were always single
	 * behave identically, and the ones that quietly weren't (comma'd rows) now
	 * read as the lists they are.
	 */
	private static final class PartRefParser implements ValueParser {
		@Override
		public void parse(ValueParserContext context) throws IOException {
			ReflistesqueInterpreter.REFS_STRICT.apply(
				ReflistesqueParser.REF_LIST_PARSER.apply(context.getHeader().getValue()),
				context);
		}
	}
	
	private static final class NumberParser implements ValueParser {
		@Override
		public void parse(ValueParserContext context) throws IOException {
			String value = context.getHeader().getValue().trim();
			if (value.matches("-?\\d+")) {
				context.emit(Literal.of(value, Namespaces.XSD_INTEGER));
			} else if (value.matches("-?\\d+\\.\\d+")) {
				context.emit(Literal.of(value, Namespaces.XSD_DECIMAL));
			} else {
				context.report(ImportReport.UNPARSED_VALUE);
				context.emit(Literal.of(value));
			}
		}
	}
	
	/**
	 * Measurement values kept as compact {@code togetl:quantity}-typed
	 * literals (mixed fractions, units, hedges and all): the stream carries
	 * exactly what was written; parsing to value+unit is the loader's job.
	 * Empty values report like other parsers instead of typing
	 * an empty quantity.
	 */
	/** Trims " ; aside" / " (aside)" from a value, reporting asWritten when either was present. */
	/** Core value plus its aside fragments; see splitAsides. */
	private static final class Asides {
		String core = "";
		final java.util.List<String> parts = new java.util.ArrayList<String>();
		boolean stripped;
	}
	
	/**
	 * Decomposes decorated claim values: `done (2022-12)`,
	 * `done (a; 2023-07-08) ; though more could be done` - every parenthesized
	 * group and every top-level semicolon segment beyond the first is an
	 * aside; parts are returned in source order. Asides are classified by
	 * callers (date -> claim time, hedge -> asWritten, else comment), so
	 * `status: done (D)` and `status/D: done` mint the SAME observation node.
	 */
	private static Asides splitAsides(String raw) {
		Asides out = new Asides();
		// NB: raw here, unlike referenceValue()'s legacy drop-the-semicolon-
		// tail behavior - that tail IS information (a comment).
		String value = raw.trim();
		out.stripped = !value.equals(raw);
		java.util.List<String> parenParts = new java.util.ArrayList<String>();
		java.util.regex.Matcher m = PAREN_GROUP.matcher(value);
		StringBuffer rest = new StringBuffer();
		while (m.find()) {
			for (String part : m.group(1).trim().split("\\s*;\\s*")) {
				if (!part.trim().isEmpty()) {
					parenParts.add(part.trim());
				}
			}
			out.stripped = true;
			m.appendReplacement(rest, "");
		}
		m.appendTail(rest);
		String[] segments = rest.toString().split("\\s*;\\s*");
		StringBuilder kept = new StringBuilder();
		for (int i = 0; i < segments.length; i++) {
			String segment = segments[i].trim();
			if (segment.isEmpty()) {
				continue;
			}
			if (kept.length() == 0) {
				kept.append(segment);
			} else {
				out.parts.add(segment);
				out.stripped = true;
			}
		}
		// in-paren fragments keep the position of their group; trailing
		// semicolon segments follow them
		java.util.List<String> trailing = new java.util.ArrayList<String>(out.parts);
		out.parts.clear();
		out.parts.addAll(parenParts);
		out.parts.addAll(trailing);
		out.core = kept.toString().trim();
		if (out.core.isEmpty()) {
			out.core = value; // nothing separable survived; keep raw behavior
			out.parts.clear();
		}
		return out;
	}
	
	private static final java.util.regex.Pattern PAREN_GROUP =
		java.util.regex.Pattern.compile(" ?\\(([^()]*)\\)");
	
	/**
	 * Parses text that must be a whole date/time/period into a typed
	 * literal, or returns null when it is not one. Shape recognition is
	 * Identifiers.parseDatedSlug; this is the emission gate that applies
	 * calendar and range checks and picks the datatype.
	 */
	public static Literal parseTemporalLiteral(String text) {
		Identifiers.DatedSlug slug = Identifiers.parseDatedSlug(text);
		if (slug == null || slug.hasSuffix()) {
			return null;
		}
		String isoDateString = slug.toIso8601String();
		switch (slug.precision) {
		case YEAR:
			return Literal.of(slug.getDatePart(), Namespaces.XSD_GYEAR);
		case MONTH:
			if (!Identifiers.isIso8601DateStringValid(isoDateString)) return null;
			return Literal.of(isoDateString, Namespaces.XSD_GYEAR_MONTH);
		case WEEK:
			if (!isRealWeek(slug.getDatePart())) return null;
			return Literal.of(slug.getDatePart(), Namespaces.TOGETL_WEEK);
		case QUARTER:
			if (!isRealQuarter(slug.getDatePart())) return null;
			return Literal.of(slug.getDatePart(), Namespaces.TOGETL_QUARTER);
		case DAY:
			if (!Identifiers.isIso8601DateStringValid(isoDateString)) return null;
			return Literal.of(isoDateString, Namespaces.XSD_DATE);
		case HOUR:
			if (!Identifiers.isIso8601DateStringValid(isoDateString)) return null;
			return Literal.of(isoDateString, Namespaces.TOGETL_HOUR_DATE_TIME);
		case MINUTE:
		case SECOND:
			if (!Identifiers.isIso8601DateStringValid(isoDateString)) return null;
			return Literal.of(isoDateString, Namespaces.XSD_DATE_TIME);
		default:
			throw new IllegalStateException("Unhandled precision: " + slug.precision);
		}
	}
	
	private static boolean isRealWeek(String canonicalWeek) {
		int week = Integer.parseInt(canonicalWeek.substring(canonicalWeek.indexOf('W') + 1));
		return week >= 1 && week <= 53;
	}
	
	private static boolean isRealQuarter(String canonicalQuarter) {
		int quarter = canonicalQuarter.charAt(canonicalQuarter.length() - 1) - '0';
		return quarter >= 1 && quarter <= 4;
	}
	
	/** Tail token marking a hedge aside ("big~ish", "done?", "3d~"). */
	private static final Pattern HEDGE_TOKEN_PAT = Pattern.compile("(?:ish|[?~])");
	private static final Pattern HEDGE_TOKEN_AT_END_PAT = Pattern.compile(HEDGE_TOKEN_PAT.pattern() + "$");
	
	/** True for hedge tokens ("ish", "~", "?") - asWritten territory, not comment. */
	private static boolean isHedgeAside(String part) {
		return HEDGE_TOKEN_PAT.matcher(part).matches();
	}
	
	private static String stripAsides(ValueParserContext context, String raw) throws IOException {
		String value = referenceValue(raw).trim();
		boolean cut = !value.equals(raw);
		int paren = value.indexOf(" (");
		if (paren > 0 && value.endsWith(")")) {
			value = value.substring(0, paren).trim();
			cut = true;
		}
		String unhedged = HEDGE_TOKEN_AT_END_PAT.matcher(value).replaceAll("");
		if (!unhedged.equals(value)) {
			value = unhedged;
			cut = true;
		}
		if (cut) {
			context.report(ImportReport.AS_WRITTEN_FIELD);
			context.emitRaw(context.getSubject(), Namespaces.TOGETL_AS_WRITTEN, Literal.of(raw));
		}
		return value;
	}
	
	/** Silent drop (owner: "ignore the shit out of" certain fields): no statements, no report. */
	private static final class IgnoreParser implements ValueParser {
		@Override
		public void parse(ValueParserContext context) throws IOException {
		}
	}
	
	/**
	 * Lifecycle-verb headers reify like the `coat:` pattern:
	 * `sanded: 220 grit with palm sander (2018-11-28)` becomes
	 * `item workshop:sanded <activity>` with <activity> typed by the row's
	 * `operation=` note (workshop:SandingOperation), a prov:atTime when the
	 * value contains an unambiguous date, and the full as-written text
	 * preserved. Tool/grit prose is NOT split (no guessing).
	 */
	private static final class OperationParser implements ValueParser {
		@Override
		public void parse(ValueParserContext context) throws IOException {
			String raw = context.getHeader().getValue().trim();
			String item = context.getSubject().toString();
			String opClass = context.getRule().getOperationClass();
			if (opClass == null) {
				throw new IllegalArgumentException("operation parser row lacks operation= note");
			}
			if (raw.isEmpty()) {
				context.report(ImportReport.EMPTY_VALUE);
				return;
			}
			String activity = Identifiers.mint("activities", Identifiers.shortSha256(
					(item + "\n" + opClass + "\n" + raw).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
			IRI actIri = IRI.of(activity);
			context.emit(actIri); // subject-predicate -> activity, e.g. item workshop:sanded act
			context.emitRaw(actIri, Namespaces.RDF_TYPE, IRI.of(opClass));
			context.emitRaw(actIri, Namespaces.RDF_TYPE, Namespaces.PROV_ACTIVITY);
			context.emitRaw(actIri, Namespaces.TOGETL_AS_WRITTEN, Literal.of(raw));
			java.util.regex.Matcher m = java.util.regex.Pattern
					.compile("(?<!\\d)(\\d{4}(?:-\\d{2}(?:-\\d{2})?)?(?:T\\d{2}(?::\\d{2}(?::\\d{2})?)?)?)(?!\\d)")
					.matcher(raw);
			if (m.find()) {
				Literal atTime = parseTemporalLiteral(m.group(1));
				if (atTime != null) {
					context.emitRaw(actIri, Namespaces.PROV_AT_TIME, atTime);
				}
			}
			context.report(ImportReport.AS_WRITTEN_FIELD);
		}
	}
	
	private static final class QuantityParser implements ValueParser {
		@Override
		public void parse(ValueParserContext context) throws IOException {
			String value = context.getHeader().getValue().trim();
			if (value.isEmpty()) {
				context.report(ImportReport.EMPTY_VALUE);
				return;
			}
			context.emit(Literal.of(value, Namespaces.TOGETL_QUANTITY));
		}
	}
	
	/** S#### slicer-profile ids -> thingies:slicer:print:<id> staging slots
	 *  (four-slot grammar; the print-settings slot is what these registry
	 *  columns and GCODE drawer notes reference). The one narrow grammar is
	 *  just a canonicalizer: same interpreter, same tree, only the phrase→IRI
	 *  function allows nothing but S ids. Declared inside the parser class,
	 *  before its use: the PARSERS static block runs while ValueParsers is
	 *  still initializing, so outer-class fields aren't assigned yet. */
	private static final class SlicerRefParser implements ValueParser {
		private static final Function<String, List<IRI>> SLICER_PROFILE_IDS =
			new Function<String, List<IRI>>() {
				@Override public List<IRI> apply(String phrase) {
					return phrase.matches("S\\d+")
						? Collections.singletonList(IRI.of(Namespaces.THINGIES_NS + "slicer:print:" + phrase))
						: null;
				}
			};
		
		private static final ReflistesqueInterpreter SLICER_REFS =
			ReflistesqueInterpreter.refsStrict(SLICER_PROFILE_IDS);
		
		@Override
		public void parse(ValueParserContext context) throws IOException {
			SLICER_REFS.apply(
				ReflistesqueParser.REF_LIST_PARSER.apply(context.getHeader().getValue()),
				context);
		}
	}
	
	/** Bare Workspool numbers -> wsitem: IRIs; lists thereof; prose collapses silently. */
	private static final class BareItemRefParser implements ValueParser {
		/** refOrPlain's grammar plus the bare-number rule: spool ids and batch
		 *  item numbers in tables are wsitem: references without a WSITEM- prefix. */
		private static final Function<String, List<IRI>> BARE_ITEM_REFERENCE =
			new Function<String, List<IRI>>() {
				@Override public List<IRI> apply(String phrase) {
					if (phrase.matches("\\d{4,8}")) {
						return Collections.singletonList(IRI.of(Namespaces.WSITEM_NS + phrase));
					}
					return ReflistesqueInterpreter.CANONICAL_REFERENCE.apply(phrase);
				}
			};
		
		private static final ReflistesqueInterpreter BARE_ITEM_REFS =
			ReflistesqueInterpreter.refsOrProse(BARE_ITEM_REFERENCE);
		
		@Override
		public void parse(ValueParserContext context) throws IOException {
			BARE_ITEM_REFS.apply(
				ReflistesqueParser.REF_LIST_PARSER.apply(context.getHeader().getValue()),
				context);
		}
	}
	
	/**
	 * A value that is EITHER resolvable reference(s) (short names, absolute
	 * IRIs, comma/slash lists of them) OR prose ({@code result: WSITEM-100874}
	 * vs {@code result: taped the seam and it held}). References emit quietly;
	 * any miss makes the whole value one silent literal - prose is a
	 * legitimate form, and the semantic sloppiness gets its TODO on
	 * {@link ReflistesqueInterpreter#REFS_OR_PROSE}.
	 */
	private static final class RefOrPlainParser implements ValueParser {
		@Override
		public void parse(ValueParserContext context) throws IOException {
			ReflistesqueInterpreter.REFS_OR_PROSE.apply(
				ReflistesqueParser.REF_LIST_PARSER.apply(context.getHeader().getValue()),
				context);
		}
	}
	
	private static Node resolveRefOrPlain(ValueParserContext context, String value) {
		if (value.isEmpty()) {
			context.report(ImportReport.EMPTY_VALUE);
			return Literal.of("");
		}
		String fixed = Identifiers.fixOidEnterpriseTypo(value);
		if (!fixed.equals(value)) {
			context.report(ImportReport.OID_ENTERPRISE_TYPO);
		}
		if (Identifiers.isOverlongPartId(fixed)) {
			context.report(ImportReport.OVERLONG_PART_ID);
		}
		if (isAcceptableIri(fixed) && fixed.indexOf(' ') < 0) {
			return IRI.of(Namespaces.newAliasTable().expand(fixed));
		}
		// Single-token short names only; multi-word prose is never partRef'd.
		if (!fixed.matches("\\S+")) {
			return Literal.of(value);
		}
		// print-event slugs (2024-02-19T22:00-E3, or basic 20240219T2200-E3)
		// resolve into prints:
		if (Identifiers.isPrintSlug(fixed)) {
			return IRI.of(Identifiers.printsIri(fixed));
		}
		try {
			return IRI.of(Identifiers.shortNameToUri(fixed));
		} catch (IllegalArgumentException notARef) {
			return Literal.of(value);
		}
	}
	
	/**
	 * Reifies a qualified header as a {@code sosa:Observation} node
	 * `width/without-lid: 20 inch` becomes a deterministically
	 * minted {@code togetl:observations:<hash>} standing between the entry
	 * (hasFeatureOfInterest), the property (observedProperty = the row predicate,
	 * the two-roles pun in action) and the value (hasSimpleResult, parsed via
	 * the row's `result=` parser). Qualifier classification is the hardcoded
	 * list agreed in place of any mini-language:
	 *   ISO date(/time) prefix -> sosa:resultTime (trailing suffix reported and
	 *     preserved as togetl:asWritten);
	 *   plain kebab slug (without-lid) -> sosa:usedProcedure -> a reusable
	 *     thingies:procedure:<slug> individual typed sosa:Procedure;
	 *   anything else -> observation kept, qualifier warned.
	 * Rows declare a `base/*` header pattern with this parser; unqualified
	 * headers still go to the direct two-role predicate rows.
	 */
	private static final class ObservationParser implements ValueParser {
		@Override
		public void parse(ValueParserContext context) throws IOException {
			String key = context.getHeader().getKey();
			String value = context.getHeader().getValue().trim();
			int slash = key.indexOf('/');
			String keyQualifier = slash < 0 ? "" : key.substring(slash + 1).trim();
			String property = context.getRule().getPredicate();
			String subject = context.getSubject().toString();
			String fixed = context.getRule().getValueLiteral();
			
			// Value decorations split into dates (claim time),
			// hedges (asWritten), and comments (rdfs:comment on the record).
			Asides aside = splitAsides(value);
			StringBuilder asideDate = new StringBuilder();
			java.util.List<Literal> extraDates = new java.util.ArrayList<Literal>();
			java.util.List<String> comments = new java.util.ArrayList<String>();
			boolean hedged = false;
			for (String part : aside.parts) {
				Literal date = parseTemporalLiteral(part.trim());
				if (date != null) {
					if (asideDate.length() == 0) {
						asideDate.append(part);
					} else {
						extraDates.add(date);
					}
				} else if (isHedgeAside(part)) {
					hedged = true;
				} else {
					comments.add(part);
				}
			}
			// status: done (2022-12-28) == status/2022-12-28: done; a header
			// qualifier keeps precedence for the identity seed, an aside
			// date only fills an absent one.
			String qualifier = keyQualifier.isEmpty() ? asideDate.toString() : keyQualifier;
			// result=plain marks attribute-style rows (bare status): undecorated
			// values stay direct claims. Rows with result=quantity/refOrPlain
			// (measured durations) reify even without decorations.
			String rpGate = context.getRule().getResultParser();
			boolean bareUndecorated = fixed == null && slash < 0 && qualifier.isEmpty()
					&& comments.isEmpty() && !hedged && "plain".equals(rpGate)
					&& !context.getRule().isBareObserve();
			if (bareUndecorated) {
				// Bare, undecorated status stays a DIRECT claim.
				if (value.isEmpty()) {
					context.report(ImportReport.EMPTY_VALUE);
					return;
				}
				String rp0 = context.getRule().getResultParser();
				context.emit("refOrPlain".equals(rp0)
						? resolveRefOrPlain(context, value)
						: Literal.of(aside.core));
				return;
			}
			String obs = Identifiers.observationIri(subject, property, qualifier, aside.core);
			IRI obsIri = IRI.of(obs);
			// The entry subject OBSERVES this node - without emitting the
			// main predicate link the whole observation cluster floats
			// unconnected.
			context.emit(obsIri);
			context.emitRaw(obsIri, Namespaces.RDF_TYPE, Namespaces.SOSA_OBSERVATION);
			context.emitRaw(obsIri, Namespaces.SOSA_HAS_FEATURE_OF_INTEREST, context.getSubject());
			context.emitRaw(obsIri, Namespaces.SOSA_OBSERVED_PROPERTY, IRI.of(property));
			if (hedged) {
				context.report(ImportReport.AS_WRITTEN_FIELD);
				context.emitRaw(context.getSubject(), Namespaces.TOGETL_AS_WRITTEN, Literal.of(value));
			}
			for (String comment : comments) {
				context.emitRaw(obsIri, Namespaces.RDFS_COMMENT, Literal.of(comment));
			}
			if (fixed != null) {
				// `ideated: 2022-06-03 (aside)` style: the VALUE is the time,
				// the claim is the row's value= token (status "conceived").
				Literal asideTime = parseTemporalLiteral(aside.core);
				if (asideTime == null) {
					context.report(ImportReport.UNPARSED_VALUE);
					context.emitRaw(obsIri, Namespaces.SOSA_HAS_SIMPLE_RESULT, Literal.of(value));
				} else {
					context.emitRaw(obsIri, Namespaces.SOSA_HAS_SIMPLE_RESULT, Literal.of(fixed));
					context.emitRaw(obsIri, Namespaces.SOSA_RESULT_TIME, asideTime);
				}
				return;
			}
			if (aside.core.isEmpty()) {
				context.report(ImportReport.EMPTY_VALUE);
			} else {
				String rp = context.getRule().getResultParser();
				Node result = "quantity".equals(rp)
						? Literal.of(aside.core, Namespaces.TOGETL_QUANTITY)
						: "refOrPlain".equals(rp)
								? resolveRefOrPlain(context, aside.core)
								: Literal.of(aside.core);
				context.emitRaw(obsIri, Namespaces.SOSA_HAS_SIMPLE_RESULT, result);
			}
			// A date both in the header and in an aside: accept both, warn
			// same-ISO duplicates collapse in the set.
			for (Literal extra : extraDates) {
				context.report(ImportReport.ASIDE_DATE_CONFLICT);
				context.emitRaw(obsIri, Namespaces.SOSA_RESULT_TIME, extra);
			}
			if (!keyQualifier.isEmpty() && asideDate.length() > 0) {
				Literal keyDate = parseTemporalLiteral(keyQualifier);
				Literal asideLit = parseTemporalLiteral(asideDate.toString());
				if (keyDate != null && asideLit != null && !keyDate.equals(asideLit)) {
					context.report(ImportReport.ASIDE_DATE_CONFLICT);
					// the aside date also gets its claim (both accepted)
					context.emitRaw(obsIri, Namespaces.SOSA_RESULT_TIME, asideLit);
				}
			}
			if (qualifier.isEmpty()) {
				return;
			}
			Literal qualifierDate = parseTemporalLiteral(qualifier);
			if (qualifierDate != null) {
				context.emitRaw(obsIri, Namespaces.SOSA_RESULT_TIME, qualifierDate);
				// A non-canonical spelling (basic form, space-separated time)
				// keeps its asWritten; the full qualifier stays in the
				// deterministic IRI. A qualifier that is neither date nor
				// clean slug is reported below.
				Identifiers.DatedSlug slug = Identifiers.parseDatedSlug(qualifier);
				String isoDateString = slug == null ? null : slug.toIso8601String();
				if (isoDateString != null && !isoDateString.equals(qualifier)) {
					context.emitRaw(obsIri, Namespaces.TOGETL_AS_WRITTEN, Literal.of(key));
				}
			} else if (qualifier.matches("^[a-z0-9][a-z0-9-]*$") && qualifier.matches(".*[a-z].*")) {
				String proc = Identifiers.procedureIri(qualifier);
				context.emitRaw(obsIri, Namespaces.SOSA_USED_PROCEDURE, IRI.of(proc));
				context.emitRaw(IRI.of(proc), Namespaces.RDF_TYPE, Namespaces.SOSA_PROCEDURE);
			} else {
				context.report(ImportReport.UNPARSED_VALUE);
				context.emitRaw(obsIri, Namespaces.TOGETL_AS_WRITTEN, Literal.of(key));
			}
		}
	}
	
	private static final class TimestampParser implements ValueParser {
		@Override
		public void parse(ValueParserContext context) throws IOException {
			String raw = context.getHeader().getValue().trim();
			String value = stripAsides(context, raw);
			if (value.isEmpty()) {
				context.report(ImportReport.EMPTY_VALUE);
				return;
			}
			Literal typed = parseTemporalLiteral(value);
			if (typed != null) {
				context.emit(typed);
			} else {
				context.report(ImportReport.UNPARSED_VALUE);
				context.emit(Literal.of(value));
			}
		}
	}
	
	private static final class BoolParser implements ValueParser {
		@Override
		public void parse(ValueParserContext context) throws IOException {
			String value = context.getHeader().getValue().trim().toLowerCase(Locale.ROOT);
			if ("true".equals(value) || "yes".equals(value) || "1".equals(value)) {
				context.emit(Literal.of("true", Namespaces.XSD_BOOLEAN));
			} else if ("false".equals(value) || "no".equals(value) || "0".equals(value)) {
				context.emit(Literal.of("false", Namespaces.XSD_BOOLEAN));
			} else {
				context.report(ImportReport.UNPARSED_VALUE);
				context.emit(Literal.of(context.getHeader().getValue()));
			}
		}
	}
	
	private static final class XRdfSubjectParser implements ValueParser {
		@Override
		public void parse(ValueParserContext context) throws IOException {
			String value = referenceValue(context.getHeader().getValue()).trim();
			String prefix = "x-rdf-subject:";
			if (value.startsWith(prefix)) {
				value = value.substring(prefix.length()).trim();
			}
			emitIriOrAsWritten(context, value);
		}
	}
	
	private static FileRef parseFileRef(String raw) {
		int tab = raw.indexOf('\t');
		if (tab >= 0) {
			return new FileRef(raw.substring(0, tab).trim(), raw.substring(tab + 1).trim());
		}
		String trimmed = raw.trim();
		int space = firstWhitespace(trimmed);
		if (space > 0) {
			String first = trimmed.substring(0, space).trim();
			String second = trimmed.substring(space + 1).trim();
			if (looksLikeUri(second) && !looksLikeUri(first)) {
				return new FileRef(first, second);
			}
			if (looksLikeUri(first)) {
				return new FileRef(null, first);
			}
		}
		if (looksLikeUri(trimmed)) {
			return new FileRef(null, trimmed);
		}
		return new FileRef(trimmed.isEmpty() ? null : trimmed, null);
	}
	
	private static int firstWhitespace(String value) {
		for (int i = 0; i < value.length(); i++) {
			if (Character.isWhitespace(value.charAt(i))) {
				return i;
			}
		}
		return -1;
	}
	
	private static boolean looksLikeUri(String value) {
		int colon = value.indexOf(':');
		return colon > 0 && !containsWhitespace(value);
	}
	
	private static final class FileRef {
		final String name;
		final String uri;
		
		FileRef(String name, String uri) {
			this.name = name;
			this.uri = uri;
		}
	}
}
