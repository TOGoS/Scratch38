package net.nuke24.togetl.mapping;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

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
 * through a {@link ValueParserContext}. This is the single place the question
 * "is this phrase a reference, and what does it denote?" gets answered; the
 * older ad-hoc resolution in {@code emitPartRef}/{@code resolveRefOrPlain}
 * is slated to collapse onto it.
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
	
	/** Structural edges: unresolved phrases report unparsed-value + literalize. */
	public static final ReflistesqueInterpreter REFS_STRICT   = new ReflistesqueInterpreter(Mode.REFS_STRICT);
	
	/** Claim values: references if all phrases resolve, else silent prose. */
	public static final ReflistesqueInterpreter REFS_OR_PROSE = new ReflistesqueInterpreter(Mode.REFS_OR_PROSE);
	
	private final Mode mode;

	// Hmm: I wonder if instead of baking in isAcceptableIri and isPrintSlug,
	// this should take a URI interpretation function as a parameter,
	// something like: {@code Function<String, IRI|null> referenceCanonicalizer}
	// (when it returns null, not a URI.
	private ReflistesqueInterpreter(Mode mode) {
		this.mode = mode;
	}
	
	@Override public Void apply(ReflistesqueNode tree, ValueParserContext context) throws IOException {
		List<String> phrases = new ArrayList<String>();
		collectPhrases(tree, phrases);
		if (phrases.isEmpty()) {
			context.report(ImportReport.EMPTY_VALUE);
			return null;
		}
		String[] uris = new String[phrases.size()];
		for (int i = 0; i < phrases.size(); i++) {
			String fixed = Identifiers.fixOidEnterpriseTypo(phrases.get(i));
			if (!fixed.equals(phrases.get(i))) {
				context.report(ImportReport.OID_ENTERPRISE_TYPO);
			}
			uris[i] = referenceUri(fixed);
			phrases.set(i, fixed);
		}
		if (mode == Mode.REFS_STRICT) {
			for (int i = 0; i < uris.length; i++) {
				if (uris[i] != null) {
					context.emit(IRI.of(uris[i]));
					continue;
				}
				// Trailing-annotation tolerance ("WSTYPE-4007 lid"): resolve
				// the leading token, keep the full text asWritten, report.
				String[] tokens = phrases.get(i).split("\\s+", 2);
				String headUri = tokens.length > 1 ? referenceUri(tokens[0]) : null;
				if (headUri != null) {
					context.emit(IRI.of(headUri));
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
		for (String uri : uris) {
			if (uri == null) {
				allResolved = false;
				break;
			}
		}
		if (allResolved) {
			for (String uri : uris) {
				context.emit(IRI.of(uri));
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
