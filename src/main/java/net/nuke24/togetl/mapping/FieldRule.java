package net.nuke24.togetl.mapping;

/**
 * One header-to-predicate mapping rule from a mapping table.
 */
public final class FieldRule {
	private final String entryType;
	private final String header;
	private final String predicate;
	private final String valueParser;
	private final String cardinality;
	private final String asWritten;
	// note "value=<literal>": fixed statement value, used by observation rows
	// whose header text encodes the claim (ideated -> status "conceived").
	private final String fixedResult;
	// note "operation=<alias:iri>": activity class minted by the operation
	// parser for this header's values (sanded -> work:SandingOperation).
	private final String operationClass;
	// Absolute IRI of a broader predicate (rdfs:subPropertyOf-style parent)
	// For observation rows: the valueParser applied to the qualified header's
	// value to build the sosa:hasSimpleResult literal (e.g. quantity for
	// dimensions, plain for notes). Null defaults to plain.
	// note "bare=observe": undecorated values still reify as observations
	// (TOGProjectOrg statuses, round 35); default rows passthrough to a
	// direct claim when result=plain and nothing decorates the value.
	private final boolean bareObserve;
	private final String resultParser;
	
	FieldRule(
			String entryType,
			String header,
			String predicate,
			String valueParser,
			String cardinality,
			String asWritten,
			boolean bareObserve,
			String resultParser,
			String fixedResult,
			String operationClass
	) {
		this.entryType = entryType;
		this.header = header;
		this.predicate = predicate;
		this.valueParser = valueParser;
		this.cardinality = cardinality;
		this.asWritten = asWritten;
		this.bareObserve = bareObserve;
		this.resultParser = resultParser;
		this.fixedResult = fixedResult;
		this.operationClass = operationClass;
	}
	
	public String getOperationClass() {
		return operationClass;
	}
	
	public String getFixedResult() {
		return fixedResult;
	}
	
	public String getEntryType() {
		return entryType;
	}
	
	public String getHeader() {
		return header;
	}
	
	public String getPredicate() {
		return predicate;
	}
	
	public String getValueParser() {
		return valueParser;
	}
	
	public String getCardinality() {
		return cardinality;
	}
	
	public String getAsWritten() {
		return asWritten;
	}
	
	/** true when the row carries the bare=observe note (round 35). */
	public boolean isBareObserve() {
		return bareObserve;
	}
	
	public String getResultParser() {
		return resultParser;
	}
}
