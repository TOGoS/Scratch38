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
 * being the core structure followed by the comments found in it, and its
 * {@link #text} the literal core (what a prose collapse emits).</li>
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
		VALUE(         true, true,false),
		COMMA_LIST(    true,false,false),
		SLASH_LIST(    true,false,false),
		PHRASE(       false, true,false),
		PAREN_COMMENT(false, true, true),
		SEMI_COMMENT( false, true, true);
		
		public final boolean takesChildren;
		public final boolean takesText;
		public final boolean isComment;
		
		Type(boolean takesChildren, boolean takesText, boolean isComment) {
			this.takesChildren = takesChildren;
			this.takesText     = takesText;
			this.isComment     = isComment;
		}
	}
	
	public final Type type;
	/** Children for the container kinds; empty for leaves. */
	public final List<ReflistesqueNode> children;
	/**
	 * Literal source text of this node: the phrase/comment content for the leaf
	 * kinds, the literal core for the {@link Type#VALUE} root (the value up to
	 * the comment semicolon, parentheticals in place, whitespace as written,
	 * ends trimmed); null for the list kinds, which are pure structure. A prose
	 * collapse emits the root's text directly rather than re-deriving it from
	 * the (lossy) tree.
	 */
	public final String text;
	
	private ReflistesqueNode(Type type, List<ReflistesqueNode> children, String text) {
		if (type == null) throw new IllegalArgumentException("type must not be null");
		this.type = type;
		if( type.takesChildren ) {
			if( children == null ) throw new IllegalArgumentException(type + " requires children");
		} else {
			if( children != null ) throw new IllegalArgumentException(type + " carries no children");
		}
		if( type.takesText ) {
			if( text == null ) throw new IllegalArgumentException(type + " requires text");
		} else {
			if( text != null ) throw new IllegalArgumentException(type + " carries no text");
		}
		
		this.children = children == null
			? Collections.<ReflistesqueNode>emptyList()
			: Collections.unmodifiableList(children);
		this.text = text;
	}
	
	public static ReflistesqueNode container(Type type, List<ReflistesqueNode> children) {
		return new ReflistesqueNode(type, children, null);
	}
	
	public static ReflistesqueNode leaf(Type type, String text) {
		return new ReflistesqueNode(type, null, text);
	}
	
	/** The VALUE root: its children plus the literal core text it was parsed from. */
	public static ReflistesqueNode value(List<ReflistesqueNode> children, String text) {
		return new ReflistesqueNode(Type.VALUE, children, text);
	}
	
	/**
	 * The value as authored once decoration is dropped: phrases verbatim,
	 * lists rejoined with their separator string, comments omitted. Unlike
	 * joining collected phrases, this preserves list commas and slashes, so
	 * non-reference text (statuses, quantities) round-trips unchanged.
	 */
	public String coreText() {
		if (type == Type.PHRASE) return text;
		if (type.isComment) return "";
		String sep = type == Type.COMMA_LIST ? ", " : type == Type.SLASH_LIST ? " / " : " ";
		StringBuilder sb = new StringBuilder();
		for (ReflistesqueNode child : children) {
			String part = child.coreText();
			if (part.isEmpty()) continue;
			if (sb.length() > 0) sb.append(sep);
			sb.append(part);
		}
		return sb.toString();
	}
	
	/** Compact structural rendering, for test pins and debugging. */
	@Override public String toString() {
		if( !type.takesChildren ) return type + "(\"" + text + "\")";
		StringBuilder sb = new StringBuilder(type.toString()).append('[');
		for( int i = 0; i < children.size(); i++ ) {
			if( i > 0 ) sb.append(", ");
			sb.append(children.get(i));
		}
		// We could include text in here, too, if there is any
		return sb.append(']').toString();
	}
}
