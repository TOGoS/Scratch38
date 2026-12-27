package net.nuke24.togetl.mapping;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.function.Function;

import net.nuke24.togetl.Namespaces;
import net.nuke24.togetl.etl.ImportReport;
import net.nuke24.togetl.ident.Identifiers;
import net.nuke24.togetl.rdf.IRI;
import net.nuke24.togetl.rdf.Literal;
import net.nuke24.togetl.util.Faction;

/**
 * The interpretation half of the tokenize-then-interpret pipeline for
 * structure-bearing TEF headers (see-also / members / result / stl-file and
 * friends): consumes a {@link ReflistesqueParser} tree and emits claims
 * through a {@link ValueParserContext}. Phrase recognition is supplied as a
 * {@code Function<String,List<IRI>>}: null means "not a reference" (the only
 * special case); a list of zero or more URIs means "these are what it refers
 * to," unioned into the emitted statements - one per URI, so a phrase
 * denoting two things splats into two edges (see
 * {@link #referenceCanonicalizer}'s contract) - so the reference grammar is
 * decided independently of the strict/prose policy:
 * {@link #CANONICAL_REFERENCE} is the shared default (alias-expanded IRIs,
 * print slugs, and {@link Identifiers}' short-name grammars), and callers can
 * extend or swap it (bare item numbers, slicer ids, ...) via
 * {@link #refsStrict(Function)}/{@link #refsOrProse(Function)}. The older
 * ad-hoc resolution in {@code resolveRefOrPlain} is slated to collapse onto
 * it.
 *
 * <p>Two registered policies, matching the shapes the corpus shows:</p>
 * <ul>
 * <li>{@link #REFS_STRICT} - structural edges ({@code see-also},
 * {@code members}, {@code subtask-of}, ...): every phrase must resolve. A
 * miss is a source defect: report it, and keep the phrase as a literal so
 * the claim survives ("the report is the fix list").</li>
 * <li>{@link #REFS_OR_PROSE} - result-style claims: all phrases resolve, or
 * the whole comment-free core becomes one prose literal with no report -
 * prose is a legitimate value for these, not a defect.</li>
 * </ul>
 *
 * <p>Lists of either separator kind flatten alike: the COMMA/SLASH
 * distinction is preserved in the tree for a future pairing-aware reader,
 * but neither policy interprets it yet. Semicolon tails are comments under
 * every policy and never claim text. Parentheticals are ignored when the
 * value resolves as references (owner ruling for see-also/result), but are
 * kept inside the literal when {@link #REFS_OR_PROSE} collapses a value to
 * prose - then they were part of the sentence.</p>
 */
public final class ReflistesqueInterpreter
implements Faction<ReflistesqueNode, ValueParserContext, Void, IOException>
{
	protected enum Mode { REFS_STRICT, REFS_OR_PROSE }
	
	/**
	 * The central phrase→reference canonicalizer: delegates to
	 * {@link #referenceUris(String)}, so it answers "not a reference" (null)
	 * or one-to-many URIs - list/range shorthand splats via
	 * {@link Identifiers#shortNameToUris(String)} - never the recognized-void
	 * empty list, which is for grammars that know about deliberate
	 * none-values. Passed to {@link #refsStrict(Function)}/{@link
	 * #refsOrProse(Function)} to derive policy variants with extra or
	 * different grammars (bare item numbers, slicer ids, ...).
	 */
	public static final Function<String, List<IRI>> CANONICAL_REFERENCE =
		new Function<String, List<IRI>>() {
			@Override public List<IRI> apply(String phrase) {
				List<String> uris = referenceUris(phrase);
				if (uris == null) {
					return null;
				}
				List<IRI> out = new ArrayList<IRI>();
				for (String uri : uris) {
					out.add(IRI.of(uri));
				}
				return out;
			}
		};
	
	/** Structural edges: unresolved phrases report unparsed-value + literalize. */
	public static final ReflistesqueInterpreter REFS_STRICT   = refsStrict(CANONICAL_REFERENCE);
	
	/**
	 * Claim values: references if all phrases resolve, else silent prose.
	 * TODO: in headers like see-also and result, everything is semantically a
	 * reference - unresolvable text still points at a thing, we just can't
	 * mechanically look it up. The right model is a "prose reference": mint
	 * the target as an addressable placeholder node (e.g. a hash-minted
	 * staging individual carrying the text as its label, cf. thingies:), so
	 * the edge points at the referent instead of at a string. Deferred until
	 * we have a good way to express it; the silent literal collapse is
	 * "good enough for now".
	 */
	public static final ReflistesqueInterpreter REFS_OR_PROSE = refsOrProse(CANONICAL_REFERENCE);
	
	private final Mode mode;
	/**
	 * The injected phrase→references mapping. Null is the only special
	 * case; zero or more URIs are one answer - "these are the things it
	 * refers to" - unioned into the statements emitted:
	 * <ul>
	 * <li>{@code null} - "that's not a reference!" Falls through to policy
	 * miss handling (annotation tolerance, unparsed-value, prose collapse).</li>
	 * <li>{@code []} - "it refers to nothing!" The union of nothing is
	 * nothing: no statements, no defect report. (For grammars with
	 * deliberate void-values, e.g. {@code none}/{@code N/A} -
	 * {@link #CANONICAL_REFERENCE} never answers this way.)</li>
	 * <li>{@code [iri, ...]} - "it refers to these; splat one statement per
	 * URI," each sharing the context's subject and predicate -
	 * {@code subj pred obj0}, {@code subj pred obj1}. Multi-URI answers are
	 * how page lists ({@code WSITEM-3424 p180,190}) and {@code p1009..p1015}
	 * ranges will express themselves without touching the tokenizer or
	 * either policy.</li>
	 * </ul>
	 */
	private final Function<String, List<IRI>> referenceCanonicalizer;
	
	private ReflistesqueInterpreter(Mode mode, Function<String, List<IRI>> referenceCanonicalizer) {
		this.mode = mode;
		this.referenceCanonicalizer = referenceCanonicalizer;
	}
	
	/** Structural-edge policy over a caller's canonicalizer: per-phrase grammar
	 *  variations (bare item numbers, slicer-config ids, page lists) ride in
	 *  the function. */
	public static ReflistesqueInterpreter refsStrict(Function<String, List<IRI>> referenceCanonicalizer) {
		return new ReflistesqueInterpreter(Mode.REFS_STRICT, referenceCanonicalizer);
	}
	
	/** Claim-value policy over a caller's canonicalizer. */
	public static ReflistesqueInterpreter refsOrProse(Function<String, List<IRI>> referenceCanonicalizer) {
		return new ReflistesqueInterpreter(Mode.REFS_OR_PROSE, referenceCanonicalizer);
	}
	
	@Override public Void apply(ReflistesqueNode tree, ValueParserContext context) throws IOException {
		List<String> phrases = new ArrayList<String>();
		collectPhrases(tree, phrases);
		if (phrases.isEmpty()) {
			context.report(ImportReport.EMPTY_VALUE);
			return null;
		}
		List<List<IRI>> refs = new ArrayList<List<IRI>>();
		for (int i = 0; i < phrases.size(); i++) {
			String fixed = Identifiers.fixOidEnterpriseTypo(phrases.get(i));
			if (!fixed.equals(phrases.get(i))) {
				context.report(ImportReport.OID_ENTERPRISE_TYPO);
			}
			phrases.set(i, fixed);
			refs.add(referenceCanonicalizer.apply(fixed));
		}
		if (mode == Mode.REFS_STRICT) {
			for (int i = 0; i < refs.size(); i++) {
				List<IRI> denotations = refs.get(i);
				if (denotations != null) {
					// includes the recognized-void empty list: union of nothing
					// is nothing, and no miss was made
					emitDenotations(denotations, context);
					continue;
				}
				// Trailing-annotation tolerance ("WSTYPE-4007 lid"): resolve
				// the leading token, keep the full text asWritten, report.
				String[] tokens = phrases.get(i).split("\\s+", 2);
				List<IRI> head = tokens.length > 1 ? referenceCanonicalizer.apply(tokens[0]) : null;
				if (head != null) {
					emitDenotations(head, context);
					context.report(ImportReport.REFERENCE_ANNOTATION);
					context.emitRaw(context.getSubject(), Namespaces.TOGETL_AS_WRITTEN, Literal.of(phrases.get(i)));
				} else {
					context.report(ImportReport.UNPARSED_VALUE);
					context.emit(Literal.of(phrases.get(i)));
				}
			}
			return null;
		}
		// REFS_OR_PROSE: every phrase recognized (references splat; recognized
		// voids claim nothing) or the whole value is one silent prose literal.
		boolean allResolved = true;
		for (List<IRI> denotations : refs) {
			if (denotations == null) {
				allResolved = false;
				break;
			}
		}
		if (allResolved) {
			for (List<IRI> denotations : refs) {
				emitDenotations(denotations, context);
			}
		} else {
			// Collapsed prose: parentheticals stay IN the literal (when the
			// whole value is text, they're part of the text); the semicolon
			// tail remains a dropped comment.
			context.emit(Literal.of(renderCore(tree, true)));
		}
		return null;
	}
	
	/**
	 * Splat one phrase's denotations: one claim per distinct IRI, in first-seen
	 * order. A phrase that denotes the same thing more than once (overlapping
	 * ranges or repeated list members, e.g. {@code p1..3,2..4}) claims it once
	 * and reports {@link ImportReport#REFERENCE_OVERLAP} so the source can be
	 * tidied. The grammar layer returns the literal expansion; collapsing
	 * duplicates is emission policy, so it lives here where the report does.
	 */
	private static void emitDenotations(List<IRI> denotations, ValueParserContext context) throws IOException {
		LinkedHashSet<IRI> seen = new LinkedHashSet<IRI>();
		boolean overlapped = false;
		for (IRI ref : denotations) {
			if (seen.add(ref)) {
				context.emit(ref);
			} else {
				overlapped = true;
			}
		}
		if (overlapped) context.report(ImportReport.REFERENCE_OVERLAP);
	}
	
	/**
	 * Canonical form of a phrase that denotes a reference, or null. Recognized,
	 * in order: alias-expanded scheme-whitelisted IRIs (so {@code notes:slug}
	 * resolves to its tag URI), print-event slugs (into the prints: space),
	 * and the author's short-name grammars (item ids with page fragments,
	 * part names, urn:oids, ...). Never reports; typo fixes and defect
	 * reporting are the caller's.
	 */
	public static String referenceUri(String phrase) {
		List<String> uris = referenceUris(phrase);
		return uris == null || uris.isEmpty() ? null : uris.get(0);
	}
	
	/**
	 * The multi-valued view of {@link #referenceUri}: alias-expanded IRIs and
	 * print slugs answer with exactly one URI; short names consult
	 * {@link Identifiers#shortNameToUris(String)} first (so list/range
	 * shorthand like {@code p195,197} or {@code WSITEM-3408 p180..182} splats
	 * into many), falling back to the singular grammar for shapes the run
	 * syntax rejects (gcode variants, compound slugs). Null = not a
	 * reference; the list, when non-null, has at least one URI.
	 */
	public static List<String> referenceUris(String phrase) {
		String expanded = Namespaces.newAliasTable().expand(phrase);
		if (ValueParsers.isAcceptableIri(expanded)) {
			return Collections.singletonList(expanded);
		}
		if (Identifiers.isPrintSlug(phrase)) {
			return Collections.singletonList(Identifiers.printsIri(phrase));
		}
		List<String> fan = Identifiers.shortNameToUris(phrase);
		if (fan != null) {
			return fan;
		}
		try {
			return Collections.singletonList(Identifiers.shortNameToUri(phrase));
		} catch (IllegalArgumentException notARef) {
			return null;
		}
	}
	
	/** Phrase texts in document order; comment kinds carry no claims. */
	private static void collectPhrases(ReflistesqueNode node, List<String> into) {
		if (node.type == ReflistesqueNode.Type.PHRASE) {
			into.add(node.text);
			return;
		}
		if (node.type.isComment()) {
			return;
		}
		for (ReflistesqueNode child : node.children) {
			collectPhrases(child, into);
		}
	}
	
	/**
	 * The claim text as tokenized: phrases rejoined with the separators that
	 * produced their lists (children of one list came from a
	 * whitespace-normalized run, so the glue restores it verbatim). Comments
	 * are included when asked (prose collapse keeps its parentheticals) or
	 * dropped; the semicolon tail is a comment under every policy.
	 */
	private static String renderCore(ReflistesqueNode node, boolean keepComments) {
		if (node.type == ReflistesqueNode.Type.PHRASE) {
			return node.text;
		}
		if (node.type == ReflistesqueNode.Type.SEMI_COMMENT) {
			return "";
		}
		if (node.type == ReflistesqueNode.Type.PAREN_COMMENT) {
			return keepComments ? "(" + node.text + ")" : "";
		}
		String glue = " ";
		if (node.type == ReflistesqueNode.Type.COMMA_LIST) {
			glue = ", ";
		} else if (node.type == ReflistesqueNode.Type.SLASH_LIST) {
			glue = " / ";
		}
		StringBuilder sb = new StringBuilder();
		for (ReflistesqueNode child : node.children) {
			String part = renderCore(child, keepComments);
			if (part.isEmpty()) {
				continue;
			}
			if (sb.length() > 0) {
				sb.append(glue);
			}
			sb.append(part);
		}
		return sb.toString();
	}
}
