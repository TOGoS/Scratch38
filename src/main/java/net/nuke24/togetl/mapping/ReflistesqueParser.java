package net.nuke24.togetl.mapping;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;

/**
 * Splits structured header values into {@link ReflistesqueNode} trees.
 * Syntax only: no reference recognition happens here.
 *
 * <p>The {@link Separator}s handed to the constructor define the nesting
 * levels of the tree, outermost first. What we see in the corpus differs only
 * in what separates list items: {@link #REF_LIST_PARSER} splits on
 * {@code ", "} and then on spaced {@code " / "}, so {@code tag:nuke24.net,2026-11:...}
 * URIs and {@code p195,197,198} shorthands survive as single phrases and
 * {@code WSITEM-3424 p180} keeps its significant inner space;
 * {@link #FILE_PARSER} splits on whitespace, so a {@code stl-file: name urn}
 * header arrives as tokens. The {@link Separator#WHITESPACE} separator doesn't
 * wrap its parts, letting the root {@link ReflistesqueNode.Type#VALUE}
 * enumerate them directly.</p>
 *
 * <p>Comment handling is shared across shapes: balanced parenthesized groups
 * are pulled out whole, and everything after the first <em>comment</em>
 * semicolon (at the start or preceded by whitespace - bare {@code ;} is a
 * legal URI character, so {@code path;v=2} never splits) is one uninterpreted
 * comment leaf; parens protect any separators or semicolons inside them.</p>
 */
public final class ReflistesqueParser implements Function<String, ReflistesqueNode> {
	
	/**
	 * One level of the tokenization: where a run splits, and what node the
	 * split parts collect into. A {@code null} {@link #listType} flattens
	 * its parts into the enclosing list rather than introducing a node.
	 */
	public enum Separator {
		/** {@code "," + whitespace}, or a trailing comma at end of value. */
		COMMA(ReflistesqueNode.Type.COMMA_LIST, ",\\s+|,\\s*$"),
		/** whitespace-both-sides slash, so {@code 5/16} and URLs survive. */
		SLASH(ReflistesqueNode.Type.SLASH_LIST, "\\s+/\\s+"),
		/** any whitespace run; parts join the enclosing list directly. */
		WHITESPACE(null, "\\s+");
		
		final ReflistesqueNode.Type listType; // null: flatten
		final String regex;
		
		Separator(ReflistesqueNode.Type listType, String regex) {
			this.listType = listType;
			this.regex = regex;
		}
	}
	
	/** see-also / members / result / status-style reference-list headers. */
	public static final ReflistesqueParser REF_LIST_PARSER =
		new ReflistesqueParser(Arrays.asList(Separator.COMMA, Separator.SLASH));
	
	/** file-ish headers ({@code name urn}, multi-file lists): whitespace-separated. */
	public static final ReflistesqueParser FILE_PARSER =
		new ReflistesqueParser(Arrays.asList(Separator.WHITESPACE));
	
	private final List<Separator> separators;
	
	/** The nesting levels, outermost first. */
	public ReflistesqueParser(List<Separator> separators) {
		if (separators.isEmpty()) {
			throw new IllegalArgumentException("needs at least one Separator");
		}
		this.separators = Collections.unmodifiableList(
			new ArrayList<Separator>(separators));
	}

	// TODO: Rewrite this and referenced methods as a proper character-by-character parser,
	// and preserve order of the parts (don't move all the parenComments to the end)
	@Override public ReflistesqueNode apply(String raw) {
		String text = raw == null ? "" : raw;
		// Split on the FIRST top-level semicolon that starts a comment: one at
		// the beginning, or preceded by whitespace. Bare ';' is a legal URI
		// character, so `http://x/path;v=2` must never split there.
		// Everything after the boundary is one uninterpreted comment (further
		// semantics are the interpreter's).
		int semi = commentSemicolon(text);
		String core = semi < 0 ? text : text.substring(0, semi);
		String tail = semi < 0 ? "" : text.substring(semi + 1);
		
		List<ReflistesqueNode> parenComments = new ArrayList<ReflistesqueNode>();
		String parenless = extractParens(core, parenComments);
		
		List<ReflistesqueNode> children = new ArrayList<ReflistesqueNode>();
		children.addAll(tokenizeLevel(parenless, 0));
		// Node order: core structure, then paren-comments, then the semicolon comment.
		children.addAll(parenComments);
		String tailText = collapse(tail);
		if (!tailText.isEmpty()) {
			children.add(ReflistesqueNode.leaf(
				ReflistesqueNode.Type.SEMI_COMMENT, tailText));
		}
		// The literal core rides on the root so a prose collapse emits it
		// directly - no re-scanning the source, no re-rendering the tree.
		return ReflistesqueNode.value(children, core.trim());
	}
	
	/**
	 * Index of the semicolon that begins the value's comment: the first one at
	 * the start or after whitespace, skipping comment-introducing paren groups
	 * (whose semicolons are data, and which hoist to a space, so the group's
	 * successor counts as whitespace-preceded). Returns -1 when there is none.
	 */
	private static int commentSemicolon(String text) {
		boolean afterWhitespace = true; // start of value
		int i = 0;
		while (i < text.length()) {
			char c = text.charAt(i);
			if (c == '(' && opensComment(text, i)) {
				int close = matchParen(text, i);
				if (close > 0) {
					i = close + 1;
					afterWhitespace = true; // the group hoists to a space
					continue;
				}
			}
			if (c == ';' && afterWhitespace) {
				return i;
			}
			afterWhitespace = Character.isWhitespace(c);
			i++;
		}
		return -1;
	}
	
	/**
	 * Tokenizes {@code text} at nesting level {@code level} of this parser's
	 * separator list: split on this level's separator, recurse on the rest,
	 * and wrap in the separator's list node when more than one part and the
	 * separator introduces one.
	 */
	private List<ReflistesqueNode> tokenizeLevel(String text, int level) {
		if (level == separators.size()) {
			List<ReflistesqueNode> phrase = new ArrayList<ReflistesqueNode>();
			if (!text.isEmpty()) { // splitParts collapsed and dropped empties already
				phrase.add(ReflistesqueNode.leaf(ReflistesqueNode.Type.PHRASE, text));
			}
			return phrase;
		}
		Separator sep = separators.get(level);
		List<ReflistesqueNode> out = new ArrayList<ReflistesqueNode>();
		for (String part : splitParts(text, sep.regex)) {
			out.addAll(tokenizeLevel(part, level + 1));
		}
		if (sep.listType != null && out.size() > 1) {
			List<ReflistesqueNode> wrapped = new ArrayList<ReflistesqueNode>();
			wrapped.add(ReflistesqueNode.container(sep.listType, out));
			return wrapped;
		}
		return out;
	}
	
	/**
	 * Hoist comment-introducing parenthesized groups into leaves; returns the
	 * core text. A '(' opens a comment only at the start or after whitespace -
	 * bare parens are legal URI characters, so {@code wiki/Grid_beam_(construction)}
	 * stays whole. Balanced non-comment groups are copied verbatim; an
	 * unbalanced '(' is ordinary text.
	 */
	private static String extractParens(String text, List<ReflistesqueNode> into) {
		StringBuilder out = new StringBuilder();
		int i = 0;
		while (i < text.length()) {
			if (text.charAt(i) == '(' && opensComment(text, i)) {
				int close = matchParen(text, i);
				if (close > 0) {
					into.add(ReflistesqueNode.leaf(ReflistesqueNode.Type.PAREN_COMMENT,
						collapse(text.substring(i + 1, close))));
					out.append(' ');
					i = close + 1;
					continue;
				}
			}
			out.append(text.charAt(i));
			i++;
		}
		return out.toString();
	}
	
	/** Start-of-value or whitespace-before: the gate both paren comments and
	 *  comment semicolons use to tell decoration from URI punctuation. */
	private static boolean opensComment(String text, int at) {
		return at == 0 || Character.isWhitespace(text.charAt(at - 1));
	}
	
	/** Index of the ')' closing the '(' at {@code open}, or -1 if unbalanced. */
	private static int matchParen(String text, int open) {
		int depth = 0;
		for (int i = open; i < text.length(); i++) {
			char c = text.charAt(i);
			if (c == '(') {
				depth++;
			} else if (c == ')') {
				depth--;
				if (depth == 0) return i;
			}
		}
		return -1;
	}
	
	private static List<String> splitParts(String text, String delimiterRegex) {
		List<String> out = new ArrayList<String>();
		for (String part : text.split(delimiterRegex)) {
			String collapsed = collapse(part);
			if (!collapsed.isEmpty()) {
				out.add(collapsed);
			}
		}
		return out;
	}
	
	private static String collapse(String text) {
		return text.trim().replaceAll("\\s+", " ");
	}
}
