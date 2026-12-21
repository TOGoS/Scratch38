package net.nuke24.togetl.etl;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Optional;

import net.nuke24.togetl.hash.BitprintDigest;
import net.nuke24.togetl.hash.BitprintScheme;
import net.nuke24.togetl.hash.SHA1Scheme;
import net.nuke24.togetl.ident.Identifiers;
import net.nuke24.togetl.util.Sink;

/**
 * What the bytes of a document make obvious: SHA-256, bitprint and SHA-1
 * URNs, length, and BOM presence - each a pure function of the content,
 * independent of any import. Carries the document's chosen identity URI
 * once the import resolves one (content-hash derived, or explicitly
 * assigned via --source-uri), so the blob answers "what am I" without
 * reference to how it was interpreted.
 */
public final class BlobInfo {
	private final String sha256;
	private final String bitprintUrn;
	private final String sha1Urn;
	private final long byteLength;
	private final boolean bom;
	private final String uri;
	private final String documentIri;
	
	private BlobInfo(
			String sha256, String bitprintUrn, String sha1Urn, long byteLength, boolean bom,
			String uri
	) {
		this.sha256 = sha256;
		this.bitprintUrn = bitprintUrn;
		this.sha1Urn = sha1Urn;
		this.byteLength = byteLength;
		this.bom = bom;
		this.uri = uri;
		this.documentIri = uri == null ? null : Identifiers.documentIri(uri);
	}
	
	public static BlobInfo of(byte[] bytes) {
		Digester digester = new Digester();
		digester.accept(Optional.of(bytes));
		digester.accept(Optional.<byte[]>empty());
		return digester.result();
	}
	
	/** Same byte facts under a chosen identity URI (content-hash or assigned). */
	public BlobInfo withUri(String uri) {
		return new BlobInfo(sha256, bitprintUrn, sha1Urn, byteLength, bom, uri);
	}
	
	public String getSha256() { return sha256; }
	public String getBitprintUri() { return bitprintUrn; }
	public String getSha1Uri() { return sha1Urn; }
	public long getByteLength() { return byteLength; }
	public boolean hasBom() { return bom; }
	/** The document's identity URI, once assigned; null before. */
	public String getUri() { return uri; }
	/** The minted document node IRI derived from the identity URI. */
	public String getDocumentIri() { return documentIri; }
	
	/** Accumulates byte-intrinsic facts from blocks as they stream past. */
	public static final class Digester implements Sink<byte[]> {
		private final MessageDigest sha256Digest;
		private final MessageDigest bitprintDigest = new BitprintDigest();
		private final MessageDigest sha1Digest = SHA1Scheme.instance.newDigest();
		private final byte[] head = new byte[3];
		private int headLength;
		private long byteLength;
		private BlobInfo result;
		
		public Digester() {
			try {
				sha256Digest = MessageDigest.getInstance("SHA-256");
			} catch (NoSuchAlgorithmException e) {
				throw new IllegalStateException("SHA-256 is unavailable", e);
			}
		}
		
		@Override
		public void accept(Optional<byte[]> item) {
			if (result != null) {
				throw new IllegalStateException("input already ended");
			}
			if (!item.isPresent()) {
				boolean bom = headLength == 3
						&& head[0] == (byte) 0xEF && head[1] == (byte) 0xBB && head[2] == (byte) 0xBF;
				result = new BlobInfo(
					Identifiers.hex(sha256Digest.digest()),
					BitprintScheme.instance.hashToUri(bitprintDigest.digest()),
					SHA1Scheme.instance.hashToUri(sha1Digest.digest()),
					byteLength, bom, null
				);
				return;
			}
			byte[] block = item.get();
			sha256Digest.update(block);
			bitprintDigest.update(block);
			sha1Digest.update(block);
			for (int i = 0; i < block.length && headLength < head.length; i++) {
				head[headLength++] = block[i];
			}
			byteLength += block.length;
		}
		
		/** Available once the end of input has been accepted. */
		public BlobInfo result() {
			if (result == null) {
				throw new IllegalStateException("input has not ended");
			}
			return result;
		}
	}
}
