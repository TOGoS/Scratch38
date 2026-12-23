package net.nuke24.togetl.mapping;

import java.io.IOException;
import java.util.ArrayList;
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
 * {@code Function<String,IRI>} (null return = "not a reference") so the
 * reference grammar is decided independently of the strict/prose policy:
 * {@link #CANONICAL_REFERENCE} is the shared default (alias-expanded IRIs,
 * print slugs, and {@link Identifiers}' short-name grammars), and callers can
 * extend or swap it (bare item numbers, slicer ids, ...) via
 * {@link #refsStrict(Function)}/{@link #refsOrProse(Function)}. The older
 * ad-hoc resolution in {@code emitPartRef}/{@code resolveRefOrPlain} is slated
 * to collapse onto it.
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
 * but neither policy interprets it yet. Comment leaves are ignored by both
 * policies (owner ruling for see-also/result); callers that must store or
 * warn about them can walk the tree themselves.</p>
 */
public final class ReflistesqueInterpreter
implements Faction<ReflistesqueNode, ValueParserContext, Void, IOException>
{
	protected enum Mode { REFS_STRICT, REFS_OR_PROSE }
	
	/**
	 * The central phrase→reference canonicalizer: delegates to
	 * {@link #referenceUri(String)} and boxes the result. Passed to
	 * {@link #refsStrict(Function)}/{@link #refsOrProse(Function)} to derive
	 * policy variants with extra or different grammars (bare item numbers,
	 * slicer ids, ...).
	 */
	public static final Function<String, IRI> CANONICAL_REFERENCE =
			new Function<String, IRI>() {
				@Override public IRI apply(String phrase) {
					String uri = referenceUri(phrase);
					return uri == null ? null : IRI.of(uri);
				}
			};
	
	/** Structural edges: unresolved phrases report unparsed-value + literalize. */
	public static final ReflistesqueInterpreter REFS_STRICT   = refsStrict(CANONICAL_REFERENCE);
	
	/** Claim values: references if all phrases resolve, else silent prose. */
	public static final ReflistesqueInterpreter REFS_OR_PROSE = refsOrProse(CANONICAL_REFERENCE);
	
	private final Mode mode;
	private final Function<String, IRI> canonicalizeReference;
	
	private ReflistesqueInterpreter(Mode mode, Function<String, IRI> canonicalizeReference) {
		this.mode = mode;
		this.canonicalizeReference = canonicalizeReference;
	}
	
	/** Structural-edge policy over a caller's canonicalizer: per-phrase grammar
	 *  variations (bare item numbers, slicer-config ids) ride in the function. */
	public static ReflistesqueInterpreter refsStrict(Function<String, IRI> canonicalizeReference) {
		return new ReflistesqueInterpreter(Mode.REFS_STRICT, canonicalizeReference);
	}
	
	/** Claim-value policy over a caller's canonicalizer. */
	public static ReflistesqueInterpreter refsOrProse(Function<String, IRI> canonicalizeReference) {
		return new ReflistesqueInterpreter(Mode.REFS_OR_PROSE, canonicalizeReference);
	}
	
	@Override public Void apply(ReflistesqueNode tree, ValueParserContext context) throws IOException {
		List<String> phrases = new ArrayList<String>();
		collectPhrases(tree, phrases);
		if (phrases.isEmpty()) {
			context.report(ImportReport.EMPTY_VALUE);
			return null;
		}
		IRI[] refs = new IRI[phrases.size()];
		for (int i = 0; i < phrases.size(); i++) {
			String fixed = Identifiers.fixOidEnterpriseTypo(phrases.get(i));
			if (!fixed.equals(phrases.get(i))) {
				context.report(ImportReport.OID_ENTERPRISE_TYPO);
			}
			refs[i] = canonicalizeReference.apply(fixed);
			phrases.set(i, fixed);
		}
		if (mode == Mode.REFS_STRICT) {
			for (int i = 0; i < refs.length; i++) {
				if (refs[i] != null) {
					context.emit(refs[i]);
					continue;
				}
				// Trailing-annotation tolerance ("WSTYPE-4007 lid"): resolve
				// the leading token, keep the full text asWritten, report.
				String[] tokens = phrases.get(i).split("\\s+", 2);
				IRI head = tokens.length > 1 ? canonicalizeReference.apply(tokens[0]) : null;
				if (head != null) {
					context.emit(head);
					context.report(ImportReport.REFERENCE_ANNOTATION);
					context.emitRaw(context.getSubject(),
							Namespaces.TOGETL_AS_WRITTEN, Literal.of(phrases.get(i)));
				} else {
					context.report(ImportReport.UNPARSED_VALUE);
					context.emit(Literal.of(phrases.get(i)));
				}
			}
			return null;
		}
		// REFS_OR_PROSE: all references or one silent prose literal.
		boolean allResolved = true;
		for (IRI ref : refs) {
			if (ref == null) {
				allResolved = false;
				break;
			}
		}
		if (allResolved) {
			for (IRI ref : refs) {
				context.emit(ref);
			}
		} else {
			context.emit(Literal.of(renderCore(tree)));
		}
		return null;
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
		String expanded = Namespaces.newAliasTable().expand(phrase);
		if (ValueParsers.isAcceptableIri(expanded)) {
			return expanded;
		}
		if (Identifiers.isPrintSlug(phrase)) {
			return Identifiers.printsIri(phrase);
		}
		try {
			return Identifiers.shortNameToUri(phrase);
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
	 * The claim text as tokenized, comments dropped: phrases rejoined with
	 * the separators that produced their lists (children of one list came
	 * from a whitespace-normalized run, so the glue restores it verbatim).
	 */
	private static String renderCore(ReflistesqueNode node) {
		if (node.type == ReflistesqueNode.Type.PHRASE) {
			return node.text;
		}
		if (node.type.isComment()) {
			return "";
		}
		String glue = " ";
		if (node.type == ReflistesqueNode.Type.COMMA_LIST) {
			glue = ", ";
		} else if (node.type == ReflistesqueNode.Type.SLASH_LIST) {
			glue = " / ";
		}
		StringBuilder sb = new StringBuilder();
		for (ReflistesqueNode child : node.children) {
			String part = renderCore(child);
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
