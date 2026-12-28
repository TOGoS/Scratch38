package net.nuke24.togetl.mapping;

import java.io.IOException;

import net.nuke24.togetl.dialect.DialectSupport;
import net.nuke24.togetl.etl.ImportReport;
import net.nuke24.togetl.etl.DocumentImport;
import net.nuke24.togetl.ident.Identifiers;
import net.nuke24.togetl.rdf.BlankNode;
import net.nuke24.togetl.rdf.IRI;
import net.nuke24.togetl.SourcePosition;
import net.nuke24.togetl.rdf.Node;
import net.nuke24.togetl.rdf.StatementConsumer;

/**
 * Everything a value parser needs to emit statements for one field.
 */
public final class ValueParserContext {
	private final DocumentImport source;
	private final String documentHash;
	private final String entryType;
	private final int entryIndex;
	private final IRI subject;
	private final FieldRule rule;
	private final MappedField field;
	private final int fieldIndex;
	private final StatementConsumer out;
	private final ImportReport report;
	private final ValueEmitter emitter;
	
	public ValueParserContext(
		DocumentImport source,
		String entryType,
		int entryIndex,
		IRI subject,
		FieldRule rule,
		MappedField field,
		int fieldIndex,
		StatementConsumer out,
		ImportReport report,
		ValueEmitter emitter
	) {
		this.source = source;
		this.documentHash = Identifiers.documentHash(source.getDocumentIri());
		this.entryType = entryType;
		this.entryIndex = entryIndex;
		this.subject = subject;
		this.rule = rule;
		this.field = field;
		this.fieldIndex = fieldIndex;
		this.out = out;
		this.report = report;
		this.emitter = emitter;
	}
	
	public DocumentImport getSource() {
		return source;
	}
	
	public String getEntryType() {
		return entryType;
	}
	
	public IRI getSubject() {
		return subject;
	}
	
	public FieldRule getRule() {
		return rule;
	}
	
	public MappedField getField() {
		return field;
	}
	
	public String getKey() {
		return field.getKey();
	}
	
	public String getValue() {
		return field.getValue();
	}
	
	public SourcePosition getPosition() {
		return field.getPosition();
	}
	
	/** Emits through the dialect's cardinality and conflict handling. */
	public void emit(Node object) throws IOException {
		emitter.emit(this, object);
	}
	
	/** Emits a supporting statement without cardinality handling. */
	public void emitRaw(IRI subjectIri, IRI predicate, Node object) throws IOException {
		DialectSupport.emit(source, out, getPosition(), subjectIri, predicate, object);
	}
	
	/** Emits a supporting statement about any node (an IRI or blank node). */
	public void emitRaw(Node subjectNode, IRI predicate, Node object) throws IOException {
		DialectSupport.emit(source, out, getPosition(), subjectNode, predicate, object);
	}
	
	public BlankNode blankNode(String kind, int index) {
		return BlankNode.of(
			kind + "-" + documentHash + "-" + entryIndex + "-" + fieldIndex + "-" + index);
	}
	
	public void report(String kind) {
		report.record(kind, entryType, rule.getHeader(), getPosition());
	}
}
