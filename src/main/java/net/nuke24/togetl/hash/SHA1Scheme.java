package net.nuke24.togetl.hash;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * The {@code urn:sha1:} content-hash scheme: the URN is the scheme prefix
 * followed by the Base32-encoded SHA-1 digest, mirroring
 * {@link BitprintScheme}'s shape. {@code fileRef} values already accept this
 * URN form for gateway canonicalization; this scheme also backs
 * {@code --derive-source-uri=sha1} for documents.
 */
public final class SHA1Scheme implements HashURIScheme {
	public static final String SHA1URNPREFIX = "urn:sha1:";
	
	public static final SHA1Scheme instance = new SHA1Scheme();
	
	private SHA1Scheme() {}
	
	public @Override MessageDigest newDigest() {
		try {
			return MessageDigest.getInstance("SHA-1");
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException("SHA-1 is unavailable", e);
		}
	}
	
	public @Override String hashToUri(byte[] hash) {
		return SHA1URNPREFIX + Base32.encode(hash);
	}
}
