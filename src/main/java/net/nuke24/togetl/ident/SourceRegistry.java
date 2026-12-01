package net.nuke24.togetl.ident;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.Map;

import net.nuke24.togetl.tef.TEFDocument;
import net.nuke24.togetl.tef.TEFEntry;
import net.nuke24.togetl.tef.TEFHeader;
import net.nuke24.togetl.tef.TEFReadException;
import net.nuke24.togetl.tef.TEFReader;

/**
 * The registry of source-file entities (S36CR-026), read from
 * {@code vocab/sources.tef}.
 *
 * <p>Each {@code =source} entry declares a canonical URI for one source
 * file — the thing a document is a revision <em>of</em>. {@code alias:}
 * headers list former canonical URIs (renames) that resolve to the entry,
 * and {@code file-host:} declares where that file's bare filename references
 * are hosted, overriding the suffix heuristics in
 * {@link net.nuke24.togetl.mapping.ValueParsers}. A file's own
 * {@code togetl:file-id:} header should name a registered URI; unknown
 * declarations are warnings, not failures.</p>
 */
public final class SourceRegistry {
	private final Map<String, String> aliasToCanonical = new HashMap<String, String>();
	private final Map<String, String> fileHosts = new HashMap<String, String>();
	private final Map<String, Boolean> canonicals = new HashMap<String, Boolean>();
	
	public static SourceRegistry empty() {
		return new SourceRegistry();
	}
	
	/** Loads {@code vocab/sources.tef}; a missing file yields an empty registry. */
	public static SourceRegistry loadDefault() throws IOException {
		Path file = resolveRegistryFile();
		if (file == null) {
			return empty();
		}
		try {
			return load(file);
		} catch (TEFReadException e) {
			throw new IOException("bad " + file + ": " + e.getMessage(), e);
		}
	}
	
	public static SourceRegistry load(Path file) throws IOException, TEFReadException {
		byte[] bytes = Files.readAllBytes(file);
		String sourceUri = file.toAbsolutePath().normalize().toUri().toString();
		TEFDocument document = TEFReader.read(sourceUri, bytes);
		SourceRegistry registry = new SourceRegistry();
		for (TEFEntry entry : document.getEntries()) {
			if (!"source".equals(entry.getType())) {
				continue;
			}
			String canonical = entry.getValue() == null ? "" : entry.getValue().trim();
			if (canonical.isEmpty()) {
				continue;
			}
			registry.canonicals.put(canonical, Boolean.TRUE);
			registry.aliasToCanonical.put(canonical, canonical);
			for (TEFHeader header : entry.getHeaders()) {
				if ("alias".equals(header.getKey())) {
					String alias = header.getValue().trim();
					if (!alias.isEmpty()) {
						registry.aliasToCanonical.put(alias, canonical);
					}
				} else if ("file-host".equals(header.getKey())) {
					String host = header.getValue().trim();
					if (host.isEmpty()) {
						continue;
					}
					if (!host.matches("[A-Za-z0-9][A-Za-z0-9-]*")) {
						System.err.println("togetl: warning: invalid file-host '"
								+ host + "' on " + canonical + "; ignored");
						continue;
					}
					registry.fileHosts.put(canonical, host);
				}
			}
		}
		return registry;
	}
	
	private static Path resolveRegistryFile() {
		String root = System.getenv("TOGETL_ROOT");
		if (root != null && !root.isEmpty()) {
			Path fromRoot = Paths.get(root, "vocab", "sources.tef");
			if (Files.isRegularFile(fromRoot)) {
				return fromRoot;
			}
		}
		Path fromCwd = Paths.get("vocab", "sources.tef");
		return Files.isRegularFile(fromCwd) ? fromCwd : null;
	}
	
	/** The canonical URI for a declared or aliased URI, or null if unregistered. */
	public String canonicalize(String declared) {
		return declared == null ? null : aliasToCanonical.get(declared);
	}
	
	public boolean isKnown(String uri) {
		return uri != null && aliasToCanonical.containsKey(uri);
	}
	
	/** The registered gateway host for a source URI, or null. */
	public String getFileHost(String uri) {
		String canonical = canonicalize(uri);
		return canonical == null ? null : fileHosts.get(canonical);
	}
	
	public boolean isEmpty() {
		return canonicals.isEmpty();
	}
}
