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
import net.nuke24.togetl.rdf.Node;
import net.nuke24.togetl.util.Faction;

/**
 * The interpretation half of the tokenize-then-interpret pipeline for
 * structure-bearing TEF headers (see-also / members / result / stl-file and
 * friends): consumes a {@link ReflistesqueParser} tree and emits claims
 * through a {@link ValueParserContext}. Phrase recognition is an injected
 * {@code Function<String,List<IRI>>} (its contract lives on
 * {@link #referenceCanonicalizer}), so the reference grammar is decided
 * independently of the strict/prose policy: {@link #CANONICAL_REFERENCE} is
 * the shared default (alias-expanded IRIs, print slugs, and
 * {@link Identifiers}' short-name grammars), and callers can extend or swap
 * it (bare item numbers, slicer ids, ...) via
 * {@link #refsStrict(Function)}/{@link #refsOrProse(Function)}. Reifying
 * consumers that own their predicate wiring (the observation parser) take
 * {@link #claimNodes} instead of letting {@link #apply} emit.</p>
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
 * <p>Lists of either separator kind flatten alike (the COMMA/SLASH
 * distinction is preserved in the tree for a future pairing-aware reader, but
 * neither policy uses it yet). Semicolon tails are comments under every
 * policy and never claim text; parentheticals are ignored when the value
 * resolves as references, kept inside the literal when it collapses to
 * prose.</p>
 */
public final class ReflistesqueInterpreter
implements Faction<ReflistesqueNode, ValueParserContext, Void, IOException>
{
	protected enum Mode { REFS_STRICT, REFS_OR_PROSE }
	
	/**
	 * The default canonicalizer: delegates to {@link #referenceUris(String)},
	 * answering "not a reference" (null) or one-to-many URIs - list/range
	 * shorthand splats via {@link Identifiers#shortNameToUris(String)}. Passed
	 * to {@link #refsStrict(Function)}/{@link #refsOrProse(Function)} to
	 * derive variants with extra or different grammars.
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
	
	/** The standard prefixes, built once; expand() only reads it. */
	private static final net.nuke24.togetl.togetltsv.AliasTable DEFAULT_ALIASES =
		Namespaces.newAliasTable();
	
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
	 * The injected phrase→references mapping - the contract, stated once here:
	 * {@code null} = "not a reference," falls through to the policy's miss
	 * handling (strict reports unparsed-value + literalizes the phrase; {@link
	 * #REFS_OR_PROSE} collapses the whole value to one silent prose literal);
	 * {@code []} = recognized void, refers to nothing: no statements, no
	 * defect; {@code [iri, ...]} = refers to these, one statement per URI,
	 * the union over the value, so multi-URI answers ({@code WSITEM-3424
	 * p180,190}) splat into multiple edges.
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
	
	/**
	 * Interpret the tree into the nodes this policy claims, reporting as
	 * {@link #apply} does but emitting nothing: reifying consumers (the
	 * observation parser) place the results on their own edges. Null when the
	 * tree has no phrases - emptiness is the caller's call to report.
	 */
	public List<Node> claimNodes(ReflistesqueNode tree, ValueParserContext context)
	throws IOException {
		List<String> phrases = new ArrayList<String>();
		collectPhrases(tree, phrases);
		if (phrases.isEmpty()) {
			return null;
		}
		List<List<IRI>> refs = new ArrayList<List<IRI>>();
		for (int i = 0; i < phrases.size(); i++) {
			String fixed = Identifiers.fixOidEnterpriseTypo(phrases.get(i));
			if (!fixed.equals(phrases.get(i))) {
				context.report(ImportReport.OID_ENTERPRISE_TYPO);
			}
			if (Identifiers.isOverlongPartId(fixed)) {
				context.report(ImportReport.OVERLONG_PART_ID);
			}
			phrases.set(i, fixed);
			refs.add(referenceCanonicalizer.apply(fixed));
		}
		List<Node> out = new ArrayList<Node>();
		if (mode == Mode.REFS_STRICT) {
			for (int i = 0; i < refs.size(); i++) {
				List<IRI> denotations = refs.get(i);
				if (denotations == null) {
					context.report(ImportReport.UNPARSED_VALUE);
					out.add(Literal.of(phrases.get(i)));
				} else {
					out.addAll(denotations);
				}
			}
			return out;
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
				out.addAll(denotations);
			}
		} else {
			out.add(Literal.of(tree.text));
		}
		return out;
	}
	
	@Override public Void execute(ReflistesqueNode tree, ValueParserContext context) throws IOException {
		List<Node> nodes = claimNodes(tree, context);
		if (nodes == null) {
			context.report(ImportReport.EMPTY_VALUE);
			return null;
		}
		// Emission-side policy: dupes share a header-wide claimed set, so
		// overlapping ranges or repeated members (p1..3,2..4) claim the
		// overlap once and report REFERENCE_OVERLAP for the source author.
		LinkedHashSet<IRI> claimed = new LinkedHashSet<IRI>();
		for (Node node : nodes) {
			if (node instanceof IRI && !claimed.add((IRI) node)) {
				context.report(ImportReport.REFERENCE_OVERLAP);
			} else {
				context.emit(node);
			}
		}
		return null;
	}
	
	/**
	 * Resolve a phrase to the URIs it denotes: alias-expanded IRIs and
	 * print slugs answer with exactly one URI; short names consult
	 * {@link Identifiers#shortNameToUris(String)} first (so list/range
	 * shorthand like {@code p195,197} or {@code WSITEM-3408 p180..182} splats
	 * into many), falling back to the singular grammar for shapes the run
	 * syntax rejects (gcode variants, compound slugs). Null = not a
	 * reference; the list, when non-null, has at least one URI.
	 */
	public static List<String> referenceUris(String phrase) {
		String expanded = DEFAULT_ALIASES.expand(phrase);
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
		if( node.type == ReflistesqueNode.Type.PHRASE ) {
			into.add(node.text);
			return;
		}
		if( node.type.isComment ) return;
		for( ReflistesqueNode child : node.children ) {
			collectPhrases(child, into);
		}
	}
}
