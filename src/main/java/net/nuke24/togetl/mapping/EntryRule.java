package net.nuke24.togetl.mapping;

import net.nuke24.togetl.Namespaces;
import net.nuke24.togetl.ident.Identifiers;
import net.nuke24.togetl.tef.TEFEntry;
import net.nuke24.togetl.tef.TEFHeader;

/**
 * One entry-type mapping rule from a mapping table.
 */
public final class EntryRule {
	private final String entryType;
	private final String subjectTemplate;
	private final String typeIri;
	private final String asWritten;
	// note "skip": deliberately emit nothing for this entry type and do NOT
	// report it (S36CR-34 round 13: owner wants `=available-ids` blocks and
	// similar editing scaffolding ignored entirely, not surfaced as noise).
	private final boolean skip;
	// note "content=<predicate>" (rounds 21-22, owner): which predicate the
	// entry's BODY text becomes - dcterms:description for object-shaped
	// entries, sioc:content (the body of a post-like resource) for log-ish
	// entries where the entry is a connector of text+fields rather than a
	// describable thing; the default stays rdfs:comment (pure annotation).
	// Literal media types are unchanged.
	private final String contentPredicate;
	
	EntryRule(String entryType, String subjectTemplate, String typeIri, String asWritten, boolean skip) {
		this(entryType, subjectTemplate, typeIri, asWritten, skip, null);
	}
	
	EntryRule(String entryType, String subjectTemplate, String typeIri, String asWritten, boolean skip,
			String contentPredicate) {
		this.entryType = entryType;
		this.subjectTemplate = subjectTemplate;
		this.typeIri = typeIri;
		this.asWritten = asWritten;
		this.skip = skip;
		this.contentPredicate = contentPredicate;
	}
	
	/** Predicate for entry body text; null means rdfs:comment. */
	public String getContentPredicate() {
		return contentPredicate;
	}
	
	public boolean isSkip() {
		return skip;
	}
	
	/**
	 * Splits the `&lt;id&gt; - &lt;title&gt;` inline idiom: returns
	 * {id, title} when the value has a " - " separator, else null. The caller
	 * is responsible for checking the pieces are well-formed.
	 */
	public static String[] splitInlineTitle(String value) {
		if (value == null) {
			return null;
		}
		int cut = value.indexOf(" - ");
		if (cut <= 0) {
			return null;
		}
		String head = value.substring(0, cut).trim();
		String tail = value.substring(cut + 3).trim();
		if (head.isEmpty() || tail.isEmpty()) {
			return null;
		}
		return new String[] { head, tail };
	}
	
	public String getEntryType() {
		return entryType;
	}
	
	public String getSubjectTemplate() {
		return subjectTemplate;
	}
	
	public String getTypeIri() {
		return typeIri;
	}
	
	public String getAsWritten() {
		return asWritten;
	}
	
	/**
	 * Expands {@code ${value}}, {@code ${valueEncoded}},
	 * {@code ${fullUri}}, {@code ${ordinal}}, {@code ${document}},
	 * {@code ${documentHash}}, and {@code ${header:name}}.
	 *
	 * <p>{@code ${fullUri}} resolves the entry value through
	 * {@link Identifiers#shortNameToUri(String)}, so that entry subjects use the
	 * same IRIs as references to those entries.</p>
	 *
	 * @return the subject IRI text, or null when the rule cannot produce one.
	 */
	public String buildSubject(
		TEFEntry entry,
		String documentIri,
		String documentHash,
		int ordinal
	) {
		return buildSubject(entry, documentIri, documentHash, ordinal, null);
	}
	
	public String buildSubject(
		TEFEntry entry,
		String documentIri,
		String documentHash,
		int ordinal,
		String sourceName
	) {
		String result = subjectTemplate;
		String value = entry.getValue() == null ? "" : entry.getValue().trim();
		if (result.contains("${valueEncoded}")) {
			if (value.isEmpty()) {
				return null;
			}
			result = result.replace("${valueEncoded}", Identifiers.encodeKey(value));
		}
		if (result.contains("${fullUri}")) {
			if (value.isEmpty()) {
				return null;
			}
			try {
				result = result.replace("${fullUri}", Identifiers.shortNameToUri(value));
			} catch (IllegalArgumentException e) {
				// Inline-title idiom: `=project WSPROJECT-200279 - some title`
				// (Projects.tef). Resolve the leading id; mapEntry surfaces the
				// trailing text as dcterms:title.
				String[] split = splitInlineTitle(value);
				if (split == null) {
					return null;
				}
				try {
					result = result.replace("${fullUri}", Identifiers.shortNameToUri(split[0]));
				} catch (IllegalArgumentException stillBad) {
					return null;
				}
			}
		}
		// Dated log slugs (`=log 2025-11-13T20-woodmans-bins`) normalize to
		// the shared notes: entity space (S36CR-30 round 4/8), same in every
		// file that has =log entries.
		if (result.contains("${notesIri}")) {
			if (value.isEmpty()) {
				return null;
			}
			try {
				result = result.replace("${notesIri}", Identifiers.notesIri(value));
			} catch (IllegalArgumentException e) {
				return null;
			}
		}
		if (result.contains("${thingiesIri:")) {
			if (value.isEmpty()) {
				return null;
			}
			int open = result.indexOf("${thingiesIri:") + "${thingiesIri:".length();
			int close = result.indexOf('}', open);
			String kind = result.substring(open, close);
			result = result.replace("${thingiesIri:" + kind + "}",
					Namespaces.THINGIES_NS + kind + ":" + Identifiers.encodeKey(value));
		}
		if (result.contains("${anchorIri}")) {
			// Arbitrary org CUSTOM_ID anchors: staged in thingies:, pending
			// placement decisions (S36CR-34 round 7 instance-staging rule).
			// Round 34 (owner): the staging name is source-scoped -
			// anchor:<SourceName>:<slug> - because undated slugs are
			// file-local (URI-fragment semantics: tasks.tef#Slug names the
			// thing written MusicTasks:Slug). Same-named anchors in two
			// documents are two things; without a source-file identity
			// (stdin) the document hash stands in, staying stable across
			// re-imports of the same source URI.
			if (value.isEmpty()) return null;
			
			String fileScope =
				sourceName != null && !sourceName.isEmpty() ? sourceName :
				"doc-" + documentHash;
			result = result.replace(
				"${anchorIri}",
				Namespaces.THINGIES_NS + "anchor:" + fileScope + ":" + Identifiers.encodeKey(value)
		        );
		}
		if (result.contains("${printsIri}")) {
			if (value.isEmpty()) {
				return null;
			}
			try {
				result = result.replace("${printsIri}", Identifiers.printsIri(value));
			} catch (IllegalArgumentException e) {
				return null;
			}
		}
		if (result.contains("${value}")) {
			if (value.isEmpty()) {
				return null;
			}
			result = result.replace("${value}", value);
		}
		result = result.replace("${document}", documentIri);
		result = result.replace("${documentHash}", documentHash);
		result = result.replace("${ordinal}", Integer.toString(ordinal));
		int from = 0;
		while (true) {
			int start = result.indexOf("${header:", from);
			if (start < 0) {
				break;
			}
			int end = result.indexOf('}', start);
			if (end < 0) {
				return null;
			}
			String name = result.substring(start + "${header:".length(), end);
			String headerValue = firstHeaderValue(entry, name);
			if (headerValue == null) {
				return null;
			}
			result = result.substring(0, start) + headerValue + result.substring(end + 1);
			from = start + headerValue.length();
		}
		result = result.trim();
		if (result.isEmpty() || containsWhitespace(result)) {
			return null;
		}
		return result;
	}
	
	private static String firstHeaderValue(TEFEntry entry, String name) {
		for (TEFHeader header : entry.getHeaders()) {
			if (header.getKey().equals(name)) {
				return header.getValue().trim();
			}
		}
		return null;
	}
	
	private static boolean containsWhitespace(String text) {
		for (int i = 0; i < text.length(); i++) {
			if (Character.isWhitespace(text.charAt(i))) {
				return true;
			}
		}
		return false;
	}
}
