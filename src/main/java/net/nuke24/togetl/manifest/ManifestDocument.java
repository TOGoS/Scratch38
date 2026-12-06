package net.nuke24.togetl.manifest;

import java.util.ArrayList;
import java.util.List;

/** A parsed TSVFileManifestV1 document: entries plus line diagnostics. */
public final class ManifestDocument {
	private final List<ManifestEntry> entries = new ArrayList<ManifestEntry>();
	private final List<String> diagnostics = new ArrayList<String>();
	
	public List<ManifestEntry> getEntries() {
		return entries;
	}
	
	/** Human-readable parse notes (malformed lines and the like). */
	public List<String> getDiagnostics() {
		return diagnostics;
	}
	
	void add(ManifestEntry entry) {
		entries.add(entry);
	}
	
	void diagnose(String message) {
		diagnostics.add(message);
	}
}
