package net.nuke24.togetl.hash;

import java.security.MessageDigest;

/**
 * A content-hash scheme that maps digest bytes to a URI namespace (one of
 * our conceptual model's load-bearing ideas: documents and files are named
 * by their content under a particular scheme). Keeping this as an interface
 * states that "the hash scheme" is a swappable concept, even while bitprint
 * is the only implementation we need today (owner decision, 2026-12-01).
 */
public interface HashURIScheme {
	/** A fresh, initialized digest instance for this scheme. */
	public MessageDigest newDigest();
	
	/** The scheme's URI for the given full digest bytes. */
	public String hashToUri(byte[] hash);
}
