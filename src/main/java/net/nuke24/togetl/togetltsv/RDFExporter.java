package net.nuke24.togetl.togetltsv;

import java.io.IOException;
import java.io.Writer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.nuke24.togetl.Namespaces;
import net.nuke24.togetl.rdf.BlankNode;
import net.nuke24.togetl.rdf.IRI;
import net.nuke24.togetl.rdf.Location;
import net.nuke24.togetl.rdf.Literal;
import net.nuke24.togetl.rdf.Node;
import net.nuke24.togetl.rdf.Statement;

/**
 * Exports TOGETLTSV statements to standard RDF serializations so existing
 * tools (Oxigraph, Jena Fuseki, TopBraid, WebVOWL, ...) can load our streams
 * (S36CR-36).
 *
 * <p>Mapping rules: the TOGETLTSV source column becomes the named graph (it
 * is one: provenance-scoped statements per document import); "-"/empty source
 * goes to the default graph. Locations are not representable in RDF 1.1 and
 * are dropped. Media-typed literals (the S36CR-18 data: URI form) export as
 * IRIs — {@code data:text/org,...} is a legal IRI and the only lossless
 * standard form for them; plain literals map to "value"^^&lt;dt&gt;.</p>
 *
 * <p>The {@code ttl} format emits TriG when any named graph exists (TriG is
 * a Turtle superset: {@code GRAPH &lt;iri&gt; { ... }} blocks; plain Turtle
 * documents are valid TriG, so this stays loadable by Turtle-aware tools via
 * their trig parser).</p>
 */
public final class RDFExporter {
	public static final String NT = "nt";
	public static final String NQ = "nq";
	public static final String TTL = "ttl";
	/**
	 * OWL-shaped Turtle for schema visualizers (WebVOWL): keeps only statements
	 * about vocabulary terms (subjects typed rdfs:Class/rdf:Property, transitively
	 * through subClassOf/subPropertyOf), rewrites rdfs:Class -> owl:Class and
	 * rdf:Property -> owl:ObjectProperty, keeps hierarchy/annotation axioms.
	 */
	public static final String OWL = "owl";
	
	private final Writer out;
	private String format;
	private final AliasTable aliases;
	// Optional IRI rewrites applied to IRIs and @prefix namespaces (never to
	// literal text) - e.g. mapping tag: onto an http proxy so tools that
	// reject non-http schemes (WebVOWL's graph step) can still browse a
	// visualization-only copy; real streams keep their true IRIs.
	private final java.util.List<String[]> iriProxies;
	// true: dump every statement into the default graph (deduplicated) -
	// strict Turtle/OWL-API consumers (e.g. WebVOWL) reject TriG GRAPH
	// blocks; provenance stays in the source stream, the flattened export
	// is for browsing/visualization (S36CR-36).
	private boolean flattenGraphs;
	private final Map<String, List<Statement>> graphs = new LinkedHashMap<String, List<Statement>>();
	private final List<String> graphOrder = new ArrayList<String>();
	// TTL only: qname prefix -> namespace, collected as IRIs are used.
	private final Map<String, String> prefixes = new LinkedHashMap<String, String>();
	private final Set<String> prefixNamespaces = new LinkedHashSet<String>();
	// TTL only: stream alias name -> Turtle-legal prefix name (differs only for
	// names a PN_PREFIX rejects, e.g. "3dparts").
	private final Map<String, String> aliasLabels = new LinkedHashMap<String, String>();
	// TTL only: every qname label declared (alias-sanitized or auto-generated).
	private final Set<String> usedLabels = new LinkedHashSet<String>();
	
	public RDFExporter(Writer out, String format, AliasTable aliases) {
		this(out, format, aliases, false, java.util.Collections.<String[]>emptyList());
	}
	
	public RDFExporter(Writer out, String format, AliasTable aliases, boolean flattenGraphs) {
		this(out, format, aliases, flattenGraphs, java.util.Collections.<String[]>emptyList());
	}
	
	public RDFExporter(Writer out, String format, AliasTable aliases, boolean flattenGraphs,
			java.util.List<String[]> iriProxies) {
		if (out == null) throw new IllegalArgumentException("out must not be null");
		if (!NT.equals(format) && !NQ.equals(format) && !TTL.equals(format)
				&& !OWL.equals(format)) {
			throw new IllegalArgumentException("Unsupported export format: " + format);
		}
		this.out = out;
		this.format = format;
		this.aliases = aliases;
		this.flattenGraphs = flattenGraphs;
		this.iriProxies = iriProxies;
		for (String name : aliases.getAliases().keySet()) {
			String base = stripTrailingSeparator(name);
			String unique = sanitizePrefix(base);
			int n = 2;
			String candidate = unique;
			while (usedLabels.contains(candidate)) {
				candidate = unique + n;
				n++;
			}
			usedLabels.add(candidate);
			aliasLabels.put(name, candidate);
			if (!name.equals(base)) {
				aliasLabels.put(base, candidate);
			}
		}
	}
	
	private static String stripTrailingSeparator(String alias) {
		if (alias.isEmpty()) {
			return alias;
		}
		char last = alias.charAt(alias.length() - 1);
		if (last == ':' || last == '#' || last == '/') {
			return alias.substring(0, alias.length() - 1);
		}
		return alias;
	}
	
	/** Coerce an alias/prefix label into a legal Turtle PN_PREFIX. */
	private static String sanitizePrefix(String raw) {
		StringBuilder cleaned = new StringBuilder();
		for (int i = 0; i < raw.length(); i++) {
			char c = raw.charAt(i);
			if (Character.isLetter(c) || Character.isDigit(c) || c == '-' || c == '_') {
				cleaned.append(c);
			}
		}
		if (cleaned.length() == 0) {
			return "p";
		}
		char first = cleaned.charAt(0);
		if (Character.isDigit(first) || first == '-') {
			cleaned.insert(0, "p-");
		}
		return cleaned.toString();
	}
	
	/**
	 * Whether a compressed remainder is safe to emit as a Turtle PN_LOCAL:
	 * only PN_CHARS, '.', ':' and '%' (PLX) are legal; first char may not be
	 * '-' or '.', last char may not be '.'.
	 */
	private static boolean localNameSafe(String local) {
		if (local.isEmpty()) {
			return false;
		}
		char first = local.charAt(0);
		if (first == '-' || first == '.') {
			return false;
		}
		if (local.charAt(local.length() - 1) == '.') {
			return false;
		}
		for (int i = 0; i < local.length(); i++) {
			char c = local.charAt(i);
			boolean ok = Character.isLetterOrDigit(c) || c == '_' || c == '-' || c == ':'
					|| c == '.' || c == '%';
			if (!ok) {
				return false;
			}
		}
		return true;
	}
	
	public void write(Statement statement) throws IOException {
		String graph = statement.getSource();
		if (graph == null || graph.isEmpty() || "-".equals(graph)) {
			graph = "";
		}
		List<Statement> bucket = graphs.get(graph);
		if (bucket == null) {
			bucket = new ArrayList<Statement>();
			graphs.put(graph, bucket);
			graphOrder.add(graph);
		}
		bucket.add(statement);
	}
	
	public void finish() throws IOException {
		if (OWL.equals(format)) {
			retainSchemaOnly();
			flattenGraphs = true;
			format = TTL;
		}
		if (flattenGraphs) {
			List<Statement> merged = new ArrayList<Statement>();
			Set<String> seen = new LinkedHashSet<String>();
			for (String graph : graphOrder) {
				for (Statement statement : graphs.get(graph)) {
					if (seen.add(statement.getSubject().toString() + "\u0000"
							+ statement.getPredicate().getValue() + "\u0000"
							+ statement.getObject().toString())) {
						merged.add(statement);
					}
				}
			}
			graphs.clear();
			graphs.put("", merged);
			graphOrder.clear();
			graphOrder.add("");
		}
		if (TTL.equals(format)) {
			// Pass 1: discover split-based prefixes so @prefix lines come first.
			for (String graph : graphOrder) {
				for (Statement statement : graphs.get(graph)) {
					noteIri(statement.getSubject());
					notePrefixOf(statement.getPredicate().getValue());
					noteIri(statement.getObject());
				}
				notePrefixOf(graph);
			}
			// The stream's alias table is authoritative for qnames; declare it.
			for (Map.Entry<String, String> entry : aliases.getAliases().entrySet()) {
				out.write("@prefix ");
				out.write(aliasLabels.get(entry.getKey()));
				out.write(": <");
				out.write(proxyIri(entry.getValue()));
				out.write("> .\n");
			}
			for (Map.Entry<String, String> entry : prefixes.entrySet()) {
				out.write("@prefix ");
				out.write(entry.getKey());
				out.write(": <");
				out.write(proxyIri(entry.getValue()));
				out.write("> .\n");
			}
			out.write("\n");
		}
		for (String graph : graphOrder) {
			boolean named = TTL.equals(format) && !graph.isEmpty();
			if (named) {
				out.write("GRAPH ");
				out.write(absoluteIri(graph));
				out.write(" {\n");
			}
			for (Statement statement : graphs.get(graph)) {
				if (TTL.equals(format)) {
					out.write(named ? "  " : "");
					out.write(ttlToken(statement.getSubject()));
					out.write(" ");
					out.write(ttlIri(statement.getPredicate().getValue()));
					out.write(" ");
					out.write(ttlToken(statement.getObject()));
					out.write(" .\n");
				} else {
					out.write(ntToken(statement.getSubject()));
					out.write(" ");
					out.write(absoluteIri(statement.getPredicate().getValue()));
					out.write(" ");
					out.write(ntToken(statement.getObject()));
					if (NQ.equals(format) && !graph.isEmpty()) {
						out.write(" ");
						out.write(absoluteIri(graph));
					}
					out.write(" .\n");
				}
			}
			if (named) {
				out.write("}\n");
			}
		}
		out.flush();
	}
	
	/**
	 * Keep only vocabulary-schema statements and recast them in OWL so
	 * schema visualizers (WebVOWL) find something to draw: rdfs:Class ->
	 * owl:Class, rdf:Property -> owl:ObjectProperty (no datatype info is
	 * carried in the stream, so properties render as object properties).
	 */
	private void retainSchemaOnly() {
		String RDF_TYPE = Namespaces.RDF_NS + "type";
		String RDFS_CLASS = Namespaces.RDFS_NS + "Class";
		String RDF_PROPERTY = Namespaces.RDF_NS + "Property";
		String OWL_CLASS = "http://www.w3.org/2002/07/owl#Class";
		String OWL_OBJECT_PROPERTY = "http://www.w3.org/2002/07/owl#ObjectProperty";
		String SUBCLASS = Namespaces.RDFS_NS + "subClassOf";
		String SUBPROP = Namespaces.RDFS_NS + "subPropertyOf";
		String DOMAIN = Namespaces.RDFS_NS + "domain";
		String RANGE = Namespaces.RDFS_NS + "range";
		String LABEL = Namespaces.RDFS_NS + "label";
		String COMMENT = Namespaces.RDFS_NS + "comment";
		java.util.Set<String> schema = new java.util.HashSet<String>();
		java.util.List<Statement> all = new java.util.ArrayList<Statement>();
		for (String graph : graphOrder) {
			all.addAll(graphs.get(graph));
		}
		for (Statement statement : all) {
			if (!RDF_TYPE.equals(statement.getPredicate().getValue())) {
				continue;
			}
			Node object = statement.getObject();
			if (object instanceof IRI) {
				String type = ((IRI) object).getValue();
				if (RDFS_CLASS.equals(type) || RDF_PROPERTY.equals(type)) {
					schema.add(statement.getSubject().toString());
				}
			}
		}
		// Grow through hierarchy/annotation axioms so declared-but-untyped
		// terms still appear when connected to schema nodes.
		boolean grew = true;
		while (grew) {
			grew = false;
			for (Statement statement : all) {
				String pred = statement.getPredicate().getValue();
				if (!SUBCLASS.equals(pred) && !SUBPROP.equals(pred)
						&& !DOMAIN.equals(pred) && !RANGE.equals(pred)) {
					continue;
				}
				String subj = statement.getSubject().toString();
				String obj = statement.getObject() instanceof IRI
						? ((IRI) statement.getObject()).getValue() : null;
				if ((schema.contains(subj) && obj != null) || (obj != null && schema.contains(obj))) {
					if (schema.add(subj)) grew = true;
					if (obj != null && schema.add(obj)) grew = true;
				}
			}
		}
		graphs.clear();
		graphOrder.clear();
		graphOrder.add("");
		java.util.List<Statement> kept = new java.util.ArrayList<Statement>();
		for (Statement statement : all) {
			String subj = statement.getSubject().toString();
			if (!schema.contains(subj)) {
				continue;
			}
			String pred = statement.getPredicate().getValue();
			Node object = statement.getObject();
			if (RDF_TYPE.equals(pred) && object instanceof IRI) {
				String type = ((IRI) object).getValue();
				if (RDFS_CLASS.equals(type)) {
					object = IRI.of(OWL_CLASS);
				} else if (RDF_PROPERTY.equals(type)) {
					object = IRI.of(OWL_OBJECT_PROPERTY);
				} else if (!OWL_CLASS.equals(type) && !OWL_OBJECT_PROPERTY.equals(type)) {
					continue; // togetl:Namespace / SourceFile bookkeeping etc.
				}
				kept.add(new Statement("-", statement.getLocation(), statement.getSubject(),
						statement.getPredicate(), object));
				continue;
			}
			if (SUBCLASS.equals(pred) || SUBPROP.equals(pred) || DOMAIN.equals(pred)
					|| RANGE.equals(pred) || LABEL.equals(pred) || COMMENT.equals(pred)) {
				kept.add(new Statement("-", statement.getLocation(), statement.getSubject(),
						statement.getPredicate(), object));
				continue;
			}
			// Vocab-internal metadata becomes OWL-visible annotation:
			// WebVOWL generators prune unlabeled, unconnected declarations.
			if (Namespaces.GENERAL_NS.equals(pred.substring(0, Math.min(pred.length(),
					Namespaces.GENERAL_NS.length())))) {
				String local = pred.substring(Namespaces.GENERAL_NS.length());
				if ("shortDescription".equals(local) && object instanceof Literal) {
					kept.add(new Statement("-", statement.getLocation(), statement.getSubject(),
							IRI.of(Namespaces.RDFS_NS + "comment"), object));
				} else if ("name".equals(local) && object instanceof Literal) {
					kept.add(new Statement("-", statement.getLocation(), statement.getSubject(),
							IRI.of(Namespaces.RDFS_NS + "label"), object));
				}
			}
		}
		kept.add(new Statement("-", Location.at(1, 1), BlankNode.of("owl-view"),
				Namespaces.RDF_TYPE, IRI.of("http://www.w3.org/2002/07/owl#Ontology")));
		graphs.put("", kept);
	}
	
	private String absoluteIri(String value) {
		return "<" + sanitizeIriChars(proxyIri(value)) + ">";
	}
	
	private String proxyIri(String value) {
		for (String[] pair : iriProxies) {
			if (value.startsWith(pair[0])) {
				return pair[1] + value.substring(pair[0].length());
			}
		}
		return value;
	}
	
	/**
	 * Percent-encode characters invalid inside an IRI reference: the set
	 * excluded by the N-Triples grammar plus any {@code #} beyond the first
	 * (RFC 3987 allows only one fragment separator; the importer has minted
	 * compound IRIs like {@code x-git-object:<sha>#<path>#<param>}).
	 */
	static String sanitizeIriChars(String iri) {
		StringBuilder out = new StringBuilder(iri.length());
		boolean seenFragment = false;
		for (int i = 0; i < iri.length(); i++) {
			char c = iri.charAt(i);
			String enc = null;
			switch (c) {
				case ' ': enc = "%20"; break;
				case '"': enc = "%22"; break;
				case '<': enc = "%3C"; break;
				case '>': enc = "%3E"; break;
				case '\\': enc = "%5C"; break;
				case '^': enc = "%5E"; break;
				case '`': enc = "%60"; break;
				case '{': enc = "%7B"; break;
				case '|': enc = "%7C"; break;
				case '}': enc = "%7D"; break;
				case '#':
					if (seenFragment) {
						enc = "%23";
					} else {
						seenFragment = true;
					}
					break;
				default:
					if (c < 0x21 || c == 0x7F) {
						enc = String.format("%%%02X", (int) c);
					}
			}
			if (enc != null) {
				out.append(enc);
			} else {
				out.append(c);
			}
		}
		return out.toString();
	}
	
	private String ntToken(Node node) {
		if (node instanceof IRI) {
			return absoluteIri(((IRI) node).getValue());
		}
		if (node instanceof BlankNode) {
			return node.toString();
		}
		return literalText((Literal) node, false);
	}
	
	private String ttlToken(Node node) {
		if (node instanceof IRI) {
			return ttlIri(((IRI) node).getValue());
		}
		if (node instanceof BlankNode) {
			return node.toString();
		}
		return literalText((Literal) node, true);
	}
	
	private String literalText(Literal literal, boolean useQnames) {
		if (literal.getContentType() != null) {
			String dataUri = literal.getDataUri();
			return useQnames ? ttlIri(dataUri) : absoluteIri(dataUri);
		}
		StringBuilder text = new StringBuilder("\"");
		String value = literal.getValue();
		for (int i = 0; i < value.length(); i++) {
			char c = value.charAt(i);
			switch (c) {
				case '\\': text.append("\\\\"); break;
				case '"': text.append("\\\""); break;
				case '\n': text.append("\\n"); break;
				case '\r': text.append("\\r"); break;
				case '\t': text.append("\\t"); break;
				default: text.append(c);
			}
		}
		text.append('"');
		if (literal.getDatatype() != null) {
			text.append("^^");
			text.append(useQnames
					? ttlIri(literal.getDatatype().getValue())
					: absoluteIri(literal.getDatatype().getValue()));
		}
		return text.toString();
	}
	
	private void noteIri(Node node) {
		if (node instanceof IRI) {
			notePrefixOf(((IRI) node).getValue());
		} else if (node instanceof Literal) {
			Literal literal = (Literal) node;
			if (literal.getContentType() != null) {
				// data: URI-as-IRI: no useful prefix to split.
				return;
			}
			if (literal.getDatatype() != null) {
				notePrefixOf(literal.getDatatype().getValue());
			}
		}
	}
	
	private void notePrefixOf(String value) {
		if (value.isEmpty() || value.startsWith("_:") || value.startsWith("data:")) {
			return;
		}
		String compressed = aliases.compress(value);
		if (!compressed.equals(value) && compressed.indexOf('/') < 0) {
			return; // alias table already declares it
		}
		int slash = value.lastIndexOf('/');
		int hash = value.lastIndexOf('#');
		int cut = Math.max(slash + 1, hash + 1);
		if (cut <= 0 || cut >= value.length()) {
			return;
		}
		String namespace = value.substring(0, cut);
		if (!localNameSafe(value.substring(cut))) {
			return; // no usable qname form; will emit the absolute IRI
		}
		if (prefixNamespaces.contains(namespace)) {
			return;
		}
		prefixNamespaces.add(namespace);
		String base = qnameBase(namespace);
		String name = base;
		int n = 2;
		while (prefixes.containsKey(name) || aliasLabels.containsValue(name)) {
			name = base + n;
			n++;
		}
		prefixes.put(name, namespace);
	}
	
	private static String qnameBase(String namespace) {
		String bare = namespace;
		while (bare.endsWith("/") || bare.endsWith("#")) {
			bare = bare.substring(0, bare.length() - 1);
		}
		int cut = Math.max(bare.lastIndexOf('/'), bare.lastIndexOf(':'));
		String candidate = (cut >= 0 ? bare.substring(cut + 1) : bare).toLowerCase();
		candidate = candidate.replaceAll("[^a-z0-9-]", "");
		if (candidate.isEmpty()) {
			return "p";
		}
		// Turtle PN_PREFIX cannot start with a digit.
		if (Character.isDigit(candidate.charAt(0))) {
			candidate = "ns-" + candidate;
		}
		return candidate;
	}
	
	private String ttlIri(String value) {
		String compressed = compressWithLegalAlias(value);
		if (compressed != null) {
			return compressed;
		}
		for (Map.Entry<String, String> entry : prefixes.entrySet()) {
			if (value.startsWith(entry.getValue()) && localNameSafe(value.substring(entry.getValue().length()))) {
				return entry.getKey() + ":" + value.substring(entry.getValue().length());
			}
		}
		return absoluteIri(value);
	}
	
	/**
	 * Compress via the stream alias table, but only when the result is a
	 * Turtle-legal qname (sanitized prefix, safe local name); null otherwise.
	 * Deliberately does not use {@link AliasTable#compress}: alias keys like
	 * {@code urn:} can swallow a colon of the local part, whose qname would
	 * re-expand wrongly, so the exact matching alias is resolved here.
	 */
	private String compressWithLegalAlias(String value) {
		String bestAlias = null;
		String bestTarget = null;
		for (Map.Entry<String, String> entry : aliases.getAliases().entrySet()) {
			String alias = entry.getKey();
			String target = entry.getValue();
			if (value.equals(target)) {
				// Bare prefix as qname would have an empty (illegal) local part.
				return null;
			}
			boolean namespaceLike = !alias.isEmpty()
					&& ":#/".indexOf(alias.charAt(alias.length() - 1)) >= 0;
			if (namespaceLike && value.startsWith(target)
					&& (bestTarget == null || target.length() > bestTarget.length())) {
				bestAlias = alias;
				bestTarget = value;
				bestTarget = target;
			}
		}
		if (bestAlias == null) {
			return null;
		}
		String local = value.substring(bestTarget.length());
		if (!localNameSafe(local)) {
			return null;
		}
		String label = aliasLabels.get(bestAlias);
		if (label == null) {
			return null;
		}
		return label + ":" + local;
	}
	
}
