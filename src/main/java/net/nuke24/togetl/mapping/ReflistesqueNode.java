package net.nuke24.togetl.mapping;

import java.util.Collections;
import java.util.List;

/**
 * One node of a tokenized structured header value - the tree produced by
 * {@link ReflistesqueParser} before any reference interpretation happens.
 *
 * <p>The tokenizer knows only syntax (separators, parenthesized and
 * semicolon'd comments); whether a {@link Type#PHRASE} is a reference, and
 * what it canonically denotes, is the interpreter's business. That keeps the
 * reference grammar (short names, alias IRIs, ranges) swappable in one place
 * without re-touching tokenization, and vice versa.</p>
 *
 * <p>Tree shape conventions:</p>
 * <ul>
 * <li>{@link Type#VALUE} - the root: the whole header value, its children
 * being the core structure followed by the comments found in it.</li>
 * <li>{@link Type#COMMA_LIST} / {@link Type#SLASH_LIST} - two-or-more
 * siblings that were separated by {@code ", "} / {@code " / "} respectively.
 * The separator type is preserved in the node: a slash-group asserts a
 * looser "these belong together" relation than a comma, which a later
 * interpreter may care about.</li>
 * <li>{@link Type#PHRASE} - an indivisible run of text: prose, or a
 * reference to be interpreted (e.g. {@code p1009..1015},
 * {@code WSITEM-3424 p180}, {@code some gridbeams}).</li>
 * <li>{@link Type#PAREN_COMMENT} / {@link Type#SEMI_COMMENT} - comment
 * decorations; content kept as written (minus outer parens for the former),
 * including any nested parens, so an interpreter may recursively re-tokenize
 * it. A semicolon comment starts at the first {@code ;} that begins a
 * comment - at the start or preceded by whitespace, since bare {@code ;} is
 * a legal URI character - and runs to the end: one uninterpreted block,
 * however many semicolons it contains. What to do
 * with comments (store, warn, ignore) is per-header policy.</li>
 * </ul>
 */
public final class ReflistesqueNode {
	public enum Type {
		VALUE(true), COMMA_LIST(true), SLASH_LIST(true),
		PHRASE(false), PAREN_COMMENT(false), SEMI_COMMENT(false);
		
		private final boolean takesChildren;
		
		Type(boolean takesChildren) {
			this.takesChildren = takesChildren;
		}
		
		/** Whether nodes of this type carry children (the list kinds) or text. */
		public boolean takesChildren() { return takesChildren; }
		
		/** The comment kinds, whose content is decoration rather than claim. */
		public boolean isComment() { return this == PAREN_COMMENT || this == SEMI_COMMENT; }
	}
	
	public final Type type;
	/** Children for the container kinds; empty for leaves. */
	public final List<ReflistesqueNode> children;
	/** Text for the leaf kinds (PHRASE and comments); null for containers. */
	public final String text;
	
	private ReflistesqueNode(Type type, List<ReflistesqueNode> children, String text) {
		if (type == null) {
			throw new IllegalArgumentException("type must not be null");
		}
		this.type = type;
		// Each type knows its own shape: the list kinds carry children,
		// the phrase and comment kinds carry text.
		if (type.takesChildren()) {
			if (children == null) throw new IllegalArgumentException(type + " requires children");
			if (text != null) throw new IllegalArgumentException(type + " carries no text");
			this.children = Collections.unmodifiableList(children);
			this.text = null;
		} else {
			if (text == null) throw new IllegalArgumentException(type + " requires text");
			if (children != null) throw new IllegalArgumentException(type + " carries no children");
			this.children = Collections.emptyList();
			this.text = text;
		}
	}
	
	public static ReflistesqueNode container(Type type, List<ReflistesqueNode> children) {
		return new ReflistesqueNode(type, children, null);
	}
	
	public static ReflistesqueNode leaf(Type type, String text) {
		return new ReflistesqueNode(type, null, text);
	}
	
	public boolean isComment() { return type.isComment(); }
	
	/** Compact structural rendering, for test pins and debugging. */
	@Override public String toString() {
		if (text != null) return type + "(\"" + text + "\")";
		StringBuilder sb = new StringBuilder(type.toString()).append('[');
		for (int i = 0; i < children.size(); i++) {
			if (i > 0) sb.append(", ");
			sb.append(children.get(i));
		}
		return sb.append(']').toString();
	}
}
