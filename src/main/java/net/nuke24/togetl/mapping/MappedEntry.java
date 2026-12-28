package net.nuke24.togetl.mapping;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import net.nuke24.togetl.SourcePosition;

/**
 * One entry of the mapping IR - the format-neutral shape {@link MappingEngine}
 * interprets through a mapping table. TEF entries convert to this at the
 * front end; dialects for other formats build it directly, so no format
 * borrows another's syntax model to reach the shared mapping machinery.
 */
public final class MappedEntry {
	private final String type;
	private final String value;
	private final SourcePosition position;
	private final List<MappedField> fields;
	private final String content;
	/** Declared MIME type of {@link #content}, or null (media slot of the
	 *  content literal; TEF spells it with its tef:content-type header). */
	private final String contentMediaType;
	/** Class explicitly declared for the subject, replacing the entry rule's
	 *  inferred type; null when none was declared. Producers validate it. */
	private final String declaredSubjectType;
	
	public MappedEntry(
		String type,
		String value,
		SourcePosition position,
		List<MappedField> fields,
		String content,
		String contentMediaType,
		String declaredSubjectType
	) {
		this.type = type;
		this.value = value;
		this.position = position == null ? SourcePosition.none() : position;
		this.fields = Collections.unmodifiableList(
			new ArrayList<MappedField>(fields));
		this.content = content == null ? "" : content;
		this.contentMediaType = contentMediaType;
		this.declaredSubjectType = declaredSubjectType;
	}
	
	public String getType() {
		return type;
	}
	
	public String getValue() {
		return value;
	}
	
	public SourcePosition getPosition() {
		return position;
	}
	
	public List<MappedField> getFields() {
		return fields;
	}
	
	public String getContent() {
		return content;
	}
	
	public String getContentMediaType() {
		return contentMediaType;
	}
	
	public String getDeclaredSubjectType() {
		return declaredSubjectType;
	}
}
