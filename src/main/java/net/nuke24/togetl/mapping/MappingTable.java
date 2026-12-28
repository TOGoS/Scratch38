package net.nuke24.togetl.mapping;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import net.nuke24.togetl.Namespaces;
import net.nuke24.togetl.togetltsv.AliasTable;

/**
 * A TSV mapping table: entry-type rules followed by header rules.
 *
 * <pre>
 * #entry
 * entryType  subjectTemplate  type  note
 * #field
 * field  entryType  header  predicate  valueParser  cardinality  note
 * </pre>
 *
 * <p>A field rule with entry type {@code *} applies to every entry type that
 * does not have a more specific rule.</p>
 */
public final class MappingTable {
	private final String name;
	private final Map<String, EntryRule> entryRules = new LinkedHashMap<String, EntryRule>();
	private final Map<String, FieldRule> fieldRules = new LinkedHashMap<String, FieldRule>();
	private final Map<String, FieldRule> wildcardFieldRules = new LinkedHashMap<String, FieldRule>();
	
	private MappingTable(String name) {
		this.name = name;
	}
	
	public String getName() {
		return name;
	}
	
	public EntryRule entryRule(String entryType) {
		return entryRules.get(entryType);
	}
	
	public FieldRule fieldRule(String entryType, String header) {
		FieldRule rule = fieldRules.get(entryType + '\u0000' + header);
		if (rule != null) {
			return rule;
		}
		rule = wildcardFieldRules.get(header);
		if (rule != null) {
			return rule;
		}
		// Qualified-header fallback: a `base/*` rule matches any `base/<qual>`,
		// so `height/without-lid` resolves to the `height/*` observation rule
		// Only the first segment is keyed; deeper slashes
		// (variant/black/upc) still resolve via their base (`variant/*`) and
		// the parser sees the full remainder as the qualifier.
		int slash = header.indexOf('/');
		if (slash > 0) {
			String pattern = header.substring(0, slash) + "/*";
			rule = fieldRules.get(entryType + '\u0000' + pattern);
			if (rule != null) {
				return rule;
			}
			return wildcardFieldRules.get(pattern);
		}
		return null;
	}
	
	public Set<String> getUsedIris() {
		Set<String> iris = new TreeSet<String>();
		for (FieldRule rule : fieldRules.values()) {
			iris.add(rule.getPredicate());
		}
		for (FieldRule rule : wildcardFieldRules.values()) {
			iris.add(rule.getPredicate());
		}
		for (EntryRule rule : entryRules.values()) {
			if (rule.getTypeIri() != null) {
				iris.add(rule.getTypeIri());
			}
		}
		return Collections.unmodifiableSet(iris);
	}
	
	public List<EntryRule> getEntryRules() {
		return Collections.unmodifiableList(new ArrayList<EntryRule>(entryRules.values()));
	}
	
	public List<FieldRule> getFieldRules() {
		List<FieldRule> rules = new ArrayList<FieldRule>(fieldRules.values());
		rules.addAll(wildcardFieldRules.values());
		return Collections.unmodifiableList(rules);
	}
	
	public static MappingTable load(String nameOrPath) {
		Path path = resolve(nameOrPath);
		try {
			return parse(path.getFileName().toString(), Files.readAllLines(path, StandardCharsets.UTF_8));
		} catch (IOException e) {
			throw new IllegalArgumentException("Could not read mapping table " + path + ": " + e.getMessage(), e);
		}
	}
	
	public static List<Path> defaultFiles() throws IOException {
		Path directory = resolveDirectory();
		if (directory == null || !Files.isDirectory(directory)) {
			return Collections.emptyList();
		}
		List<Path> paths = new ArrayList<Path>();
		java.nio.file.DirectoryStream<Path> stream =
				Files.newDirectoryStream(directory, "*.tsv");
		try {
			for (Path path : stream) {
				paths.add(path);
			}
		} finally {
			stream.close();
		}
		Collections.sort(paths);
		return paths;
	}
	
	public static MappingTable parse(String name, List<String> lines) {
		MappingTable table = new MappingTable(name);
		AliasTable aliases = Namespaces.newAliasTable();
		String section = "";
		int lineNumber = 0;
		
		for (String rawLine : lines) {
			lineNumber++;
			String line = rawLine;
			if (line.endsWith("\r")) {
				line = line.substring(0, line.length() - 1);
			}
			if (line.trim().isEmpty()) {
				continue;
			}
			if (line.startsWith("#")) {
				String directive = line.trim();
				if ("#entry".equals(directive)) {
					section = "entry";
				} else if ("#field".equals(directive)) {
					section = "field";
				}
				continue;
			}
			
			String[] parts = line.split("\t", -1);
			try {
				if ("entry".equals(section)) {
					parseEntry(table, aliases, parts);
				} else if ("field".equals(section)) {
					parseField(table, aliases, parts);
				} else {
					throw new IllegalArgumentException("row outside a section");
				}
			} catch (IllegalArgumentException e) {
				throw new IllegalArgumentException(
						name + " line " + lineNumber + ": " + e.getMessage(), e);
			}
		}
		return table;
	}
	
	private static void parseEntry(MappingTable table, AliasTable aliases, String[] parts) {
		if ("entryType".equals(parts[0])) {
			if (parts.length > 4) {
				throw new IllegalArgumentException(
					"entry header row has too many columns (" + parts.length + ", max 4)");
			}
			return;
		}
		if (parts.length < 3) {
			throw new IllegalArgumentException("entry row needs entryType, subjectTemplate, and type");
		}
		if (parts.length > 4) {
			throw new IllegalArgumentException(
				"entry row has too many columns (" + parts.length + ", expected 3 or 4)");
		}
		String entryType = parts[0].trim();
		String subjectTemplate = parts[1].trim();
		String type = parts[2].trim();
		String note = parts.length > 3 ? parts[3].trim() : "";
		requireKnownNoteOptions(note, "entry");
		boolean skip = parseNoteValue(note, "skip=") != null;
		if (entryType.isEmpty()) {
			throw new IllegalArgumentException("entry row has an empty entryType");
		}
		if (!skip && subjectTemplate.isEmpty()) {
			throw new IllegalArgumentException("entry row has an empty subjectTemplate (unless skip=)");
		}
		// content= takes a predicate (alias form, like parent=): the two
		// keywords are shorthands - description -> dcterms:description,
		// comment -> the rdfs:comment default.
		String contentMode = parseNoteValue(note, "content=");
		String contentPredicate;
		if (contentMode == null || "comment".equals(contentMode)) {
			contentPredicate = null; // rdfs:comment default
		} else if ("description".equals(contentMode)) {
			contentPredicate = net.nuke24.togetl.Namespaces.DCTERMS_NS + "description";
		} else {
			String expanded = aliases.expand(contentMode);
			if (!MappingTable.isAbsoluteIri(expanded)) {
				throw new IllegalArgumentException(
						"entry row content= must be description|comment|an absolute IRI or alias CURIE: " + contentMode);
			}
			contentPredicate = expanded;
		}
		table.entryRules.put(
				entryType,
				new EntryRule(
						entryType,
						subjectTemplate,
						type.isEmpty() ? null : aliases.expand(type),
						parseNoteValue(note, "asWritten="),
						skip,
						contentPredicate));
	}
	
	private static void parseField(MappingTable table, AliasTable aliases, String[] parts) {
		if (parts.length >= 2 && "field".equals(parts[0]) && "entryType".equals(parts[1])) {
			if (parts.length > 7) {
				throw new IllegalArgumentException(
					"field header row has too many columns (" + parts.length + ", max 7)");
			}
			return;
		}
		if (parts.length < 6) {
			throw new IllegalArgumentException(
				"field row needs field, entryType, header, predicate, valueParser, cardinality");
		}
		if (parts.length > 7) {
			throw new IllegalArgumentException(
				"field row has too many columns (" + parts.length + ", expected 6 or 7)");
		}
		String entryType = parts[1].trim();
		String header = parts[2].trim();
		String predicate = parts[3].trim();
		String valueParser = parts[4].trim();
		String cardinality = parts[5].trim();
		String note = parts.length > 6 ? parts[6].trim() : "";
		requireKnownNoteOptions(note, "field");
		if (entryType.isEmpty() || header.isEmpty() || predicate.isEmpty() || valueParser.isEmpty()) {
			throw new IllegalArgumentException("field row has an empty required column");
		}
		if (!"1".equals(cardinality) && !"?".equals(cardinality) && !"*".equals(cardinality)) {
			throw new IllegalArgumentException("invalid cardinality: " + cardinality);
		}
		if (MappingTEFDialect.CONTENT_TYPE_HEADER.equals(header)) {
			throw new IllegalArgumentException(
					"tef:content-type is consumed by mapped dialects as the body"
					+ " literal's media type; this row would be silently dead");
		}
		if (!ValueParsers.isKnown(valueParser)) {
			throw new IllegalArgumentException(
					"unknown valueParser: " + valueParser + " (known: " + ValueParsers.names() + ")");
		}
		String resultParser = parseNoteValue(note, "result=");
		if (resultParser != null && !ValueParsers.isKnown(resultParser)) {
			throw new IllegalArgumentException(
					"unknown result= parser: " + resultParser + " (known: " + ValueParsers.names() + ")");
		}
		String operation = parseNoteValue(note, "operation=");
		if (operation != null && !isAbsoluteIri(aliases.expand(operation))) {
			throw new IllegalArgumentException("operation= must resolve to an absolute IRI: " + operation);
		}
		FieldRule rule = new FieldRule(
				entryType,
				header,
				aliases.expand(predicate),
				valueParser,
				cardinality,
				parseNoteValue(note, "asWritten="),
				"observe".equals(parseNoteValue(note, "bare=")),
				parseNoteValue(note, "result="),
				parseNoteValue(note, "value="),
				operation == null ? null : aliases.expand(operation));
		if ("*".equals(entryType)) {
			table.wildcardFieldRules.put(header, rule);
		} else {
			table.fieldRules.put(entryType + '\u0000' + header, rule);
		}
	}
	
	private static void requireKnownNoteOptions(String note, String context) {
		// Unknown key= tokens (a mistyped "bares=", a "bare-observe") would
		// be invisible at emit time - the whole point of a note option is
		// that it changes behavior, so a typo must fail the table load.
		// Plain prose tokens (no '=') remain free-form commentary.
		java.util.Set<String> known = "entry".equals(context) ? ENTRY_NOTE_OPTIONS : FIELD_NOTE_OPTIONS;
		for (String token : note.split("\\s+")) {
			int eq = token.indexOf('=');
			if (eq > 0 && !known.contains(token.substring(0, eq + 1))) {
				throw new IllegalArgumentException("unknown note option \"" + token
						+ "\" on " + context + " row (known: " + known + ")");
			}
		}
	}
	
	private static final java.util.Set<String> ENTRY_NOTE_OPTIONS =
			new java.util.HashSet<String>(java.util.Arrays.asList("skip=", "content=", "asWritten="));
	private static final java.util.Set<String> FIELD_NOTE_OPTIONS =
			new java.util.HashSet<String>(java.util.Arrays.asList(
					"asWritten=", "bare=", "operation=", "result=", "value="));
	
	/** Whitespace-separated key= tokens in the note column. */
	private static String parseNoteValue(String note, String key) {
		for (String token : note.split("\\s+")) {
			if (token.startsWith(key)) {
				return token.substring(key.length());
			}
		}
		return null;
	}
	
	
	static boolean isAbsoluteIri(String value) {
		return value.matches("^[A-Za-z][A-Za-z0-9+.-]*:.*");
	}
	
	private static Path resolve(String nameOrPath) {
		Path direct = Paths.get(nameOrPath);
		if (Files.isRegularFile(direct)) {
			return direct;
		}
		String fileName = nameOrPath.endsWith(".tsv") ? nameOrPath : nameOrPath + ".tsv";
		Path directory = resolveDirectory();
		if (directory != null) {
			Path fromDirectory = directory.resolve(fileName);
			if (Files.isRegularFile(fromDirectory)) {
				return fromDirectory;
			}
		}
		throw new IllegalArgumentException("Mapping table not found: " + nameOrPath);
	}
	
	private static Path resolveDirectory() {
		String root = System.getenv("TOGETL_ROOT");
		if (root != null && !root.isEmpty()) {
			Path fromRoot = Paths.get(root, "mappings");
			if (Files.isDirectory(fromRoot)) {
				return fromRoot;
			}
		}
		Path fromCwd = Paths.get("mappings");
		if (Files.isDirectory(fromCwd)) {
			return fromCwd;
		}
		return null;
	}
}
