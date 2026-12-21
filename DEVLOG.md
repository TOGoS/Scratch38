# TOGETL DevLog


## 2026-12-10 - import --report=- (stderr) - Master Qwen

`-` now means "the appropriate standard stream for this option": input
`-` = stdin (was), `-o -` = stdout (was), and `--report -` = stderr
(new). Lets a run pipe pure TOGETLTSV to stdout while the report lands
on stderr: `togetl import - -o - --report=- < in.tef > stream.togetltsv`.
While the report occupies stderr, run chatter ("Imported ...", warnings)
is `# `-prefixed per the owner's comment convention, so stderr stays
parseable by anything that skips `#` lines. The old behavior wrote a
literal file named `-` (one was committed by accident on Dec 3;
removed in 99e52b8). Guarded by a file-test.

A space for contributors to dump notes,
so that we have a place for such things that isn't the README.
Only rarely should you need to refer to anything in here,
e.g. when in-progress work by one agent is to be handed off to another.

I'll start with an example entry to set the tone.

## 2026-11-13 - First devlog entry - TOGoS

I had Reviewer Beam clean up the documentation.
The orignal plan author, Big Pickle, would probably say we removed too much.
But I am the one in charge, and anyway, I found that specifying too much
mostly led to agents thinking that things were set in stone that actually
were not.

I'll be the primary editor of the docs from now on.
Only edit them to make necessary corrections of if I ask you to, thanks.
(But as per the paragraph at the top of this file, I don't actually
expect anyone to read this message!  It's duplicating principles
alredy specified in CONTRIBUTING.md, anyway.)

## 2026-11-13 - Deleting the pickle branch - TOGoS

Deleting subtrees/s0036/20261111-pickle,
which was pointing at 15131fa0a709369f9ba9da4aff34ed0232827efa,
since agents kept thinking it had unmerged work (it did not;
it had been rebased into master).

Noting here on the off chance there's any value in remembering
that alternate history.

## 2026-11-13 - Syntax errors in source documents - Master Haiku

A scan of the source documents with the current parser found the
following problems. The TEF parser will treat them as fatal once the
streaming refactor lands, so they need fixing in the source documents.
Line numbers refer to `fixtures/upstream/`.

3DPrintingData.tef:
- L457: no blank line between the `=part p1422` header block and the
  content `You'll want to print two of these.`
- L449, L456: `openscad-rendering-ref: ttp://...` should be `http://`.

music.txt:
- L49, 55, 59, 72, 80, 87, 90, 94, 101: indented items under `=category`
  lines with no blank line before them.
- L1574: `x-rdf-subject:urn:...` is missing the space after the colon.

3DPrintingLog.org:
- Unclosed drawers (no `:END:`) at L10455 (`:extra_width_at_corners:`),
  L13941 (`:editorial:`), and `:PROPERTIES:` at L11726, 12317, 13865,
  14954, 20368.
- Duplicate `CUSTOM_ID`s at L11024, 11675, 18471, 20711, 20723.

namespaces.tef and vocab/*.tef are clean.

## 2026-11-13 - Document identity is the bitprint of its content - Master Beam

Documents are now identified by the bitprint of their content rather than a hash
of their source URL. The source URL is still recorded as togetl:sourceUrl.
A document entity ID is still undefined; see the TODO in Identifiers.

## 2026-11-13 - Decisions for next steps - Master Haiku

Answers from TOGoS on the open questions:

- Error recovery: a processor may continue after a problem, but must report it.
  Don't add code just to recover; fail fast when that is simpler.
- Org importer: hand-written Java mapping. Don't try to reuse the declarative
  TEF mapping tables for it.
- Music: reuse terms from the historical music ontology (see the note at the
  top of vocab/external.tef).

## 2026-11-24 - Shorthand reference fragments (`WSITEM-3424 p180`) - Gemini 4 Argon

`Identifiers.shortNameToUri` currently matches an optional ` p<page>` suffix on
`WSITEM-*` references (to handle `see-also: WSITEM-3424 p180` in
`3DPrintingData.tef`) and maps it to a `#p<page>` fragment on the item URI.
If we settle on `#` fragments for sub-item/page URIs, we may want to allow
`#...` fragments on all shorthand references and write `WSITEM-3424#p180` in
source documents so reference resolution is a direct prefix/base expansion.

## 2026-11-30 - S36CR-012 doc sync: wsitem is an OID instance namespace - Master Qwen

The importer side of S36CR-012 landed earlier (`Namespaces.WSITEM_NS` is
`urn:oid:1.3.6.1.4.1.44848.260.`). `vocab/domain.tef` still declared the
stale `tag:nuke24.net,2026-11:wsitem:` namespace, which no term uses;
it now declares the OID base instead, describing it as the expansion
target of all `WS*-` shorthand references. AGENTS.md's phrase
"`wsitem:*` terms" was updated to match: `wsitem:` is a TOGETLTSV alias
for an instance namespace, not a vocabulary-term namespace.

## 2026-11-30 - S36CR-20: STL links on 3dp-files - Master Qwen

`fileRef` canonicalization now picks the uri-res gateway host by file
extension: `.stl` -> `3dp-files.nuke24.net`, everything else still
`wherever-files.nuke24.net`. The comment in `ValueParsers` still lists
`gcode` as intended for `3dp-files` and images/renderings for
`picture-files`; those hosts are not wired up until such refs appear in
sources. The demo import moves 960 STL links; the 5 remaining
wherever-files links are `.csg`, `.scad`, and two `.png`.

## 2026-11-30 - S36CR-18: content-type rides in the literal's data: URI - Master Qwen

A TEF entry's `tef:content-type` header describes the entry's lexical
*body* (the payload after the headers), not the domain subject. The mapped
dialects (parts, namespaces) now consume that header and attach the value
as the MIME type of the body literal, so `rdfs:comment` is emitted as
`data:text/org,...` rather than `data:,...`. The old `togetl:contentType`
statement-on-the-subject mappings were removed from both mapping tables.

`Literal` gained an optional content type, serialized in the data URI's
native media-type slot; `TOGETLTSVReader` reads it back. The writer already
used `getDataUri()` and the reader already split on the first comma, so the
on-the-wire TOGETLTSV 202601 shape is unchanged (no format IRI bump): we
started *populating* a field the reader already parsed. PercentCoder
encodes literal commas to `%2C`, so the first comma is always the
media/value separator and round-trips cleanly.

The `togetl:contentType` vocab term is kept (still useful when talking
about a source resource's own content type) and is now simply "unused" in
the vocab report. Invalid media types are reported as `unparsed-value`;
differing values on one entry are a `conflict` (first valid value wins, no
silent last-write-win).

## 2026-11-30 - S36CR-016 harvest: org rules from C15005, severities, exit 2 - Master Qwen

Ported the classification rules proven in Scratchier46-C15005 into the
Java OrgParser, adapted to a read-only data extractor:

- Affiliated keywords `#+NAME`/`#+TBLNAME` (legacy synonym; spelling stays
  visible in the directives list)/`#+CAPTION`/`#+LABEL`/`#+ATTR_*` attach
  only to a table starting on the immediately adjacent line; a blank line
  or other content breaks the run. Previously pending survived blank lines
  and unrecognized affiliated keywords cleared it.
- `#+TBLFM` attaches backward to the adjacent preceding table and
  consecutive lines chain (new `OrgTable.getFormulas()`); a table row
  after a TBLFM line starts a new table.
- `:END:` now closes drawers case-insensitively (`:eND:`); other drawers
  than :PROPERTIES: still keep content verbatim-ish.
- A line inside :PROPERTIES: that isn't ':key: value' is an error: it
  ends the drawer (real org behavior per C15005's notes) and an
  OrgDiagnostic is recorded instead of silently swallowing or aborting.
  A stray `:END:` with no open drawer is prose, not a drawer opener.

Design fork settled with TOGoS: error and give-up are orthogonal.
`OrgDiagnostic` gained WARNING/ERROR severity; `finish()` records unclosed
blocks/drawers as ERROR and delivers the document, so `OrgSyntaxException`
was deleted (nothing aborts org parsing now). CONTRIBUTING.md's
"recovery is a non-goal" directive was revised to match: keep parsing when
the continuation is obvious and costs a line or two, mainly so one run
surfaces every problem worth fixing in the source docs.

Import exit codes: 0 clean-or-warnings, 2 wrote output but source had
syntax errors (INVALID_IRI / UNPARSED_VALUE / EMPTY_VALUE rows in the
ImportReport; see `ImportReport.getSyntaxErrorCount()`), 1 could not
complete (usage, I/O, TEF syntax errors still abort -- no output).

Deliberately NOT ported from C15005: warning annotation nodes with spans,
verbatim re-emission, whole-drawer demotion/replay -- that machinery is
for a round-trip editor, not a data extractor. The two corpus findings
there (3DPrintingLog.org L12541 doubled :PROPERTIES:, L17661 Z_OFFSET
missing a colon) still want fixing in the source doc.

## 2026-11-30 - S36CR-22: image fileRefs on picture-files - Master Qwen

Extended the S36CR-20 gateway-host heuristic: fileRef values whose
filename ends in an obvious image suffix (.png .jpg .jpeg .gif .webp
.svg .bmp .tif .tiff) now canonicalize to `picture-files.nuke24.net`.
Motivating case: `openscad-rendering-ref: p1489.png <bitprint>` landing
on wherever-files; renderings were already earmarked for picture-files
in the ValueParsers comment. wherever-files now only holds `.csg` and
`.scad` in the demo import (gcode could join 3dp-files when it appears).

## 2026-12-01 - S36CR-24: positional inputs, per-file failure isolation - Master Qwen

`togetl import` now takes source documents as bare arguments (repeated
`--input` still works; `-` is stdin, spooled to a temp file once). Each
file is staged to a temp stream and appended to the run's `--output` only
on success, so a document the reader gives up on contributes no partial
bytes while the rest of the run continues; the run exits 1 if any file
failed to parse (output deleted, all-or-nothing), else 2 if any file had
source syntax errors, else 0. `--source-uri` with 2+ inputs is a usage
error; `--derive-source-uri=bitprint` is per-file as usual.

The import report gained source attribution: rows are keyed by
document-import IRI (so identical unmapped fields in two documents stay
two rows), and writeTsv introduces sections with `#source <iri>` comment
lines. Reports where no row has a source (single-report unit tests) write
byte-identical output to before; readTsv skips comment lines and picks up
markers. The Makefile demo rules now pass fixtures positionally.

## 2026-12-01 - S36CR-26: file entities, file-level headers, dialect URIs - Master Qwen

Two identity layers now exist: the version IRI (source URI: bitprint or
explicit, as before) and the stable file-entity IRI, minted
`tag:nuke24.net,2026-11:togetl:source:<Name>`. Imports emit
`doc togetl:sourceFile <entity>`, `togetl:SourceFile` typing, and
`togetl:sourceFilename` evidence. Resolution precedence:
`--source-file-id` flag > file-level `togetl:file-id:` header >
explicit `--source-uri` > extension-stripped filename. Declared URIs are
canonicalized through `vocab/sources.tef` (`=source` entries with
`alias:` for renames — the importer translates old names to new, as TOGoS
wanted, rather than the corpus needing edits); unknown declarations add an
`unknown-source-file` warning row (never a failure: the file still parses
fine). The TEFDocument "document entity ID" TODO is hereby resolved.

TEF file-level headers are first-class: the reader's Assembler now routes
pre-first-blank-line headers to `TEFSink.documentHeader` instead of folding
them into an implicit entry; generic dialect emits them structurally
(`tef:Header` nodes off the document node), mapped dialects consume
`togetl:*` keys silently and report others as unmapped fields. ImportCommand
additionally *pre-scans* the header block (FileHeaders) because dialect
selection (`togetl:source-dialect:` + `Dialects.uri/nameForUri`, and
`--dialect` now accepts URIs) must happen before parsing; the parse itself
remains single-pass streaming.

Registry `file-host:` overrides the S36CR-20/22 suffix policy outright for
a corpus (the `music.txt` → music-files case; images included), so its name
says "default" for bare refs — explicit URLs in the source still pass
through. `isFileGatewayUri` became pattern-based (`*​.nuke24.net/uri-res/raw/`)
so registry hosts count as canonical without enumerating them.

Dialect IRIs: `tag:nuke24.net,2026-11:togetl:dialect:{generic,parts,namespaces}`;
emitted as `documentImport togetl:dialect <uri>`.
Note the empty-registry case: with no vocab/sources.tef found, declarations
are used as-is without warnings.

For the loader/browser (Scratchier46): group/dedupe revisions on the
togetl:sourceFile edge, keep-latest by load order — no stream-side
timestamps needed, preserving import byte-determinism.

## 2026-12-01 - Two-agent review of todos-20261130; consensus fixes applied - Master Qwen

Ran the cross-examination review (TSoft40/2026/ai-coding/review-prompts.md):
a subtraction auditor and a change-simulation reviewer over b95b55e..HEAD.
Both agreed the tree's shape is good; findings merged into:

Applied (this + two preceding commits), receipt-backed:
- FileHeaders pre-scan now matches the lexer's header-block boundaries
  exactly (entry line ends the block; whitespace-only lines continue it;
  continuations newline-join). The old mismatch let an entry-scoped
  `togetl:file-id` hijack document identity and let a wrapped
  `togetl:source-dialect` silently downgrade to generic. Cross-checked by
  a shared-bytes test.
- `--source-uri`- and filename-derived identities now pass through registry
  alias canonicalization (a header-less revision of namespaces.tef now
  groups with `source:Namespaces`); unknown-declaration warning only fires
  when a registry exists.
- Dialects: new `resolve()` is the single name-or-URI home; the file header
  accepts names as well as URIs; byName URI branch removed; the two
  file-level config keys are constants on Dialects; mapping dialects consume
  only those exact keys (a typo'd `togetl:file-idd` now reports unmapped).
- Media-type grammar moved into Literal (`normalizeMediaType`): RFC-style
  "text/plain; charset=utf-8" normalizes instead of being rejected with a
  false exit-2, and the factory throws rather than emitting an
  unround-trippable token.
- Empty fileRef values report EMPTY_VALUE and emit no dangling node.
- MappingTable refuses rows with unknown valueParser names or a
  tef:content-type rule (previously silently dead; `make` is the guard).
- VocabularyReport: deprecated-status branch reordered so DEPRECATED is
  reachable.
- Deleted verified-dead surface (net ~165 lines, byte-identical demo
  artifacts): DucerUtil, HashURIScheme + newDigest, HEADERS_ONLY,
  TEFDocument.getDirective, Identifiers.documentKey, unused Location
  getters, unused ValueParserContext getters, redundant derive-method check.
- Docs: AGENTS general:sha256 fix + full identity precedence + urn:sha1 in
  the canonicalization note (now tested); CONTRIBUTING known-typo sentence
  aligned to warn-then-normalize; exit-1 vs exit-2 wording disambiguated
  ("could not parse" vs "syntax errors worth fixing"); vocab accepts
  positional streams; -i/-o documented; domain.tef gains the .265 part
  namespace home.

Deferred to owner (the disagreement/decision bucket):
- Namespaces constant "catalog" stance (~20 constants unused by code but
  mirroring vocab terms).
- EntryRule's unused ${ordinal}/${document}/${documentHash}/${header:}
  template expansions (DSL capability vs dead code).
- Cardinality "?" — documented, unimplemented distinction from "1".
- MultiSink — production-dead but test-covered; keep-with-test or delete.
- togetl:asWritten's three meanings (entry-key note, field-key note,
  invalid-value echo) incl. the literal+asWritten duplication.
- Whether the VocabularyReport hand-list should be replaced by feeding a
  generic-dialect stream into `togetl vocab` in the Makefile.

## 2026-12-01 - Review-deletion rollback: HashURIScheme stays - TOGoS/Master Qwen

The review sweep deleted HashURIScheme + BitprintScheme.newDigest as
"single-implementation ceremony"; the owner overruled: the interface names
a load-bearing conceptual slot ("the hash scheme is swappable") even with
one implementation, so both are restored. Its javadoc now says so, which
is the difference between dead abstraction and model documentation.

Related audit: the removed redundant `!BITPRINT.equals(sourceUriDm)` parse
check was genuinely unreachable (named() rejects everything else), but the
downstream `resolveSourceUri` did assume bitprint
(`if (dm != null) return getBitprintUri()`). It now switches on the enum,
so a future second derivation method fails loudly there instead of
silently minting bitprint URIs under a different name.

## 2026-12-01 - sha1 source URI derivation; HashURIScheme earns its keep - TOGoS/Master Qwen

Added `--derive-source-uri=sha1`, deriving `urn:sha1:` + Base32(SHA-1) —
the URN shape fileRef canonicalization already accepts. This is the
permanently-legitimate second implementation of HashURIScheme and the
first real exercise of the SourceURIDerivationMethod switch: explicit
`--source-uri=urn:sha1:...` values are now validated against the content
like bitprint ones (mismatch = exit 1, no output; other URNs still just
warn). SourceProvenance computes SHA-1 alongside bitprint/sha256 as it
streams. ValueParsers' literal "urn:sha1:" moved onto the new
SHA1Scheme.SHA1URNPREFIX constant so the prefix has one home.

## 2026-12-01 - S36CR-28: Maven build, Ducer dependency, no more .toolchain - Master Qwen

Build system swap, with data-processing output proven unchanged (all four
Makefile artifacts byte-identical to the old java-env/JDK-8 build):

- pom.xml: net.nuke24.tscript34:tscript34-p0010:0.0.8 (verified
  API-identical to our vendored DucerChunk/DucerState2/Function, modulo
  formatting) replaces src/main/java/net/nuke24/togetl/ducer/. Upstream
  Function lives in the p0010 root package, not the ducer subpackage.
- Makefile keeps ownership: env-check verifies mvn+java exist (no
  provisioning, no fetching toolchains — that's devcontainer/Nix/hosts),
  a target/.maven-built sentinel preserves file-level incremental deps,
  run-tests and ./togetl read target/classpath.txt (written by
  maven-dependency-plugin at process-classes) and exec plain `java`.
- Java-8 targeting survives both worlds via pom profiles: release=8 on
  JDK 9+, source/target 1.8 on JDK 8. Compiler keeps -Xlint:all,
  minus -options (the expected "8 is obsolete" advisories on modern JDKs).
- Deleted: scripts/java-env.sh, scripts/get-jdk.sh, the .toolchain/
  convention (and its .gitignore entry), devcontainer JAVA_HOME pin.
  install-deps.sh now installs maven + a JDK on both distros.
- ~/.m2 is the dependency cache; NOTICE still carries the MIT text for
  the (now external) Ducer code.

## 2026-12-01 - ticket_next verified under the real runtime - Master Qwen

Initial validation used a Python port because the host lacks `node`, but
it does have `bun` (~/.bun/bin) and `deno` (~/.deno/bin), and OpenCode's
server is bun-based, so the actual ticket-next.ts was executed under bun
against a sandbox checkout: worktree-location upward search, already-
issued skip + stale purge, sequential consumption, exhaustion error, and
missing-file error all behave as documented. The `@opencode/plugin` stub
in that harness is the only part not exercised against the real runtime;
inside OpenCode the server provides it.

## 2026-12-02 - Ontology exploration: SOSA alignment, one-URI-two-roles, quantity literals - Master Qwen

S36CR-30 continued (brainstorm branch). Three-agent corpus analysis landed
(reports merged into ONTOLOGY-BRAINSTORM.md, since archived in git
history): StainedItems.tef contains its own
schema migration (author's coat-application reification, L10627); 3DPrintingLog
validates the S36CR-016 org harvest against its real case-variant drawers;
7/8 probed ProjectNotes2 files parse with the *actual* TEFReader today
(StainedItems L5248 needs a source blank-line fix).

Design decisions settled with TOGoS this conversation:

- `work:` = umbrella prefix for self-minted terms; classes PascalCase,
  properties lowerCamelCase; fine organization lives in classes, not prefixes.
- Borrowed standards (canonical URIs, into vocab/external.tef once §3 is read):
  SOSA for dated claims/measurements; PROV for doings (misting, coating,
  printing); dcterms:created/identifier/replaces/hasPart; skos:keyword (NOT
  dcterms:subject — owner's tags are retrieval strings, aboutness is
  foaf:isPrimaryTopicOf); skos:broader vs dcterms:hasPart splits today's
  overloaded general:isMemberOf.
- One URI, two roles (SSN's own "pun"): dim:height is simultaneously a
  DatatypeProperty-style predicate (stable facts) and a sosa:ObservableProperty
  individual (observed claims). No parallel vocabularies; no DL reasoner in the
  pipeline so the pun is free. Wikidata does the same thing.
- Input ≠ observation: Z_OFFSET/NOZZLE_TEMP are configuration told to the
  printer, not read off the world → direct predicates on the print-event
  activity node, not Observations. Misted-entry with humidity header → split
  into Activity + Observations linked by togetl:observedDuring.
- Quantities: compact `data:,4+9/16 in|togetl:quantity` literals (one TSV
  token — the |datatype pipe machinery from S36CR-18 already round-trips
  this), NOT reified value/unit/precision node chains (stream-size concern;
  owner's "write 15, not Peano" analogy). Provenance (listed/measured/
  advertised) via rdfs:subPropertyOf families. Loader normalizes.
- Identity: use the source's ID when it names one (OID, CUSTOM_ID slug →
  deterministic tag-URI mint like document-import:); hash-mint
  togetl:observation:<hash> only for unnamed parser artifacts.
- WSWHATEVER generalization (round 1, still current): any WS+-digits shares
  urn:oid:…44848.260.; prefix hints class; store rdf:type on mint, warn on
  prefix↔type disagreement across references; WSTYLE=typo(WSTYPE);
  WSBATCH=collection.

New artifacts: drafts/term-census.md (borrow-vs-mint working list), TODO
S36CR-34 (external-terms adoption, unblocked except §3 read), S36CR-36
(export to standard RDF + visualization spike).

## 2026-12-02 - S36CR-36 export implemented: togetl export (nt/nq/ttl), tool-validated - Master Qwen

Implemented on this branch: `RdfExporter` (togetltsv package) + `togetl export`
CLI subcommand. The source column becomes the named graph ("-" -> default);
locations dropped (not RDF 1.1 representable); media-typed (data:) literals
export as their data: URI-as-IRI (only lossless standard form).

Validation chain (uv-managed throwaway envs, nothing installed system-wide):
- rdflib parses nt/nq/ttl outputs of namespaces + 3DPrintingData streams;
  quad counts match (183 / 4633).
- PyOxigraph loads the full 3DPrintingLog stream as nquads and answers SPARQL -
  the "translate to a well-known format and use existing tools" path works.

Serializability gotchas found and handled (all locked into testRdfExporter):
- Alias names aren't Turtle PN_PREFIXes: "3dparts:" (leading digit) ->
  renamed to p-3dparts consistently in declarations AND usages.
- Alias keys include the trailing ':'/'#'/'/' separator; qname label parsing
  must resolve the exact matching alias (a naive first-colon split turns
  urn:oid: IRIs into ambiguous urn: qnames).
- Auto-generated namespace prefixes must only be declared when the local
  part is actually PN_LOCAL-legal (whitelist: word chars, '-', ':', '.',
  '%'; no leading -/. no trailing .); "mode=cap" style locals stay absolute.
- Named-graph Turtle is really TriG (GRAPH <g> { } blocks); documented as
  such - rdflib loads with format=trig, and plain Turtle is a TriG subset.
- RDF 1.2 strict parsers (Oxigraph) reject IRIs with two '#': found the
  importer minting x-git-object:<sha>#<path>#<param> - technically invalid
  IRI references. Exporter now percent-encodes '#' beyond the first (%23)
  defensively; filed S36CR-38 for the root cause in the importer.

Frontend recommendation (owner asked, TBD): quick wins via export today -
WebVOWL for vocab-shape review (static page, drag-drop ttl), Oxigraph
in-process or oxigraph CLI + any SPARQL UI for data browsing; the in-house
option remains a TS1010 grouped-observation view once S36CR-34's SOSA
terms actually produce observation nodes worth grouping.

## 2026-12-02 - Round 8 + S36CR-34 groundwork: vocab external.tef, instance namespaces, StainedItems parses - Master Qwen

Round 8 rulings logged: StainedItems blank-line fix confirmed in
/home/tog/docs/ProjectNotes2 (commit 1dc175af) - real importer now gets
1738 entries / 45335 statements / exit 0 (last corpus parse blocker gone);
urn:oid:1.3.6.1.4.1.44868.262. confirmed as Earthling Interactive's IANA arc
(JARSB- nnnn -> jarsb: alias); thingies: final enough; substances with no
OID are literal work:substanceName, no guessing; D8 frontend approved.

Keyword-term self-correction: round 2's skos:keyword is NOT in the SKOS
Recommendation (2004 draft discussion explicitly rejected the word). Fixed
everywhere to schema:keywords; owner ratified after asking about
dcterms:subject (usable but aboutness-weighted). dcterms:subject stays
declared for genuine topic uses; log subject:/object: aboutness remains
foaf:isPrimaryTopicOf.

S36CR-34 groundwork committed: Namespaces.java + newAliasTable gain sosa:
prov: skos: foaf: schema: work: notes: prints: thingies: jarsb: aliases and
NS constants; vocab/domain.tef declares the four instance spaces (notes:/
prints:/thingies:/jarsb) + work: staging terms namespace, all with the
ruling rationale inline; vocab/external.tef declares the ~50 borrowed terms
(sosa Observation family, prov Activity family, dcterms 14 attributes, skos
5, foaf 5, schema:keywords) - term-by-term from drafts/term-census.md.
make green (58 tests, vocab report undefined 0 / duplicate 0).

Next: Identifiers.java WSWHATEVER widening + notes/prints slug normalization,
then qualified-header -> sosa:Observation emission.

## 2026-12-02 - S36CR-34 ident layer: WSWHATEVER open-ended, JARSB arc, dated-slug normalizer - Master Qwen

Identifiers.java now implements the S36CR-30 ID rulings:
- WSWHATEVER pattern generalized to ^WS[A-Z]+-\d+ (was a fixed 5-prefix set);
  all share urn:oid:...44848.260. Added wsAliasTarget() for the WSTYLE->WSTYPE
  typo family (importer will warn on use).
- JARSB-<n> expands to urn:oid:1.3.6.1.4.1.44868.262.<n> (Earthling
  Interactive arc, distinct from Workspool 44848; owner-confirmed).
- parseDatedSlug(): normalizes date-prefixed log slugs to ISO 8601 basic form
  (dashed/run-on/bare-year date, optional T/space time at any precision,
  trailing ?/~/ish hedge stripped-but-flagged, '-suffix' kept). Structural
  parse with month/day/time range validation so a numeric suffix can't be
  misread as date parts. notesIri()/printsIri() wrap it into the notes:/
  prints: namespaces.
Tests: testIdentifiers extended (WS aliasing, JARSB arc, dated-slug forms,
undated rejection). 58 pass; 3DPrintingData import unaffected.

## 2026-12-02 - S36CR-34 slice 1: bintypes dialect, borrowed terms live in output - Master Qwen

First real ProjectNotes2 file mapped with the standardized vocabulary.
Added mappings/bintypes.tsv (dialect `bintypes`, registered in Dialects),
QuantityParser (togetl:quantity datatype literals - compact per the
quantity ruling) and IdentifierParser (scheme predicate PLUS generic
dcterms:identifier, so both "the UPC of X" and "identifiers of X" are
plain graph patterns - no reasoner/subPropertyOf needed).

Importing BinTypes.tef with it: 30 entries -> 276 statements; dcterms:title,
foaf:depiction, work:volume/height/..., work:upc+dcterms:identifier. 17
headers intentionally left unmapped (the */date: and variant/* qualified
ones + =log date/subject + stacks-on) - those are exactly slice 2 (SOSA
Observation minting + sub-entity spaces) and show up in the report.
vocab report undefined 0 / proposed 0 / duplicate 0 across 170 terms,
3 mappings. New test bintypes mapping (59 total).

Docs: available-ids.org + Projects.tef + README.org 44848 typos fixed by
owner (all docs clean; rewriter now guard-only).

## 2026-12-02 - parent= note mechanism + semantic-conflation fixes from owner review - Master Qwen

Owner caught that three bintypes asWritten merges asserted same-concept
where the corpus has distinct concepts. Fixed + generalized:

- NEW mapping-table note: `parent=<iri>` - rdfs:subPropertyOf-style dual
  emission (child predicate AND broader parent per value), so "all
  identifiers / depictions / volumes" are plain graph patterns without a
  reasoner. Replaced the one-off identifier parser (removed).
  Note column is now whitespace-separated key= tokens (asWritten= parent=).
- photo-ref -> work:photo parent=foaf:depiction (a photo is a kind of
  depiction, not a spelling variant of image-ref).
- listed-volume -> work:listedVolume parent=work:volume (listed != actual).
- short-description -> dcterms:alternative (intentional term, not a
  misspelled title). similar-to -> work:similarTo parent=general:seeAlso.
- True typos keep asWritten: protuct-ref, and stacks-on (see below).
- Owner's header-rename plan for the bin/lid pairing flaw: `stacks-on-lid-of`
  (A fits on B's lid) and `nests-inside` (A fits in open B). Both rows are
  pre-wired to work:stacksOnLidOf / work:nestsInside; the legacy `stacks-on:`
  header maps to stacksOnLidOf with an asWritten nudge to rename.
- emitPartRef tolerance: trailing annotations ("WSTYPE-4007 lid") resolve the
  leading reference token, keep full value as togetl:asWritten, and report
  unparsed-value (=> exit 2 until the docs move to the new headers).
- vocab: dcterms:alternative in external.tef; work:photo, work:listedVolume,
  work:similarTo, work:stacksOnLidOf, work:nestsInside in domain.tef (with
  the known bin+lid shared-ID flaw noted for the future pair-formula).
Real import: dual emissions verified; report shows exactly 2 as-written
fields (protuct-ref, stacks-on). 59 tests.

## 2026-12-02 - listed/advertised converge, =log -> notes:, similar-to is pointer-only, schema-level subPropertyOf - Master Qwen

Owner batch:
- listed-* ARE advertised-* synonyms (prefer "advertised": names the claim's
  origin; "listed...by whom?"). Table now maps listed-volume and
  listed-dimensions onto work:advertisedVolume / work:advertisedDimensions
  with asWritten source-fix nudges; principle extends to future measured-/
  advertised-prefixed properties. Dimensions family given a
  work:dimensions parent (advertised+measured dual-emit).
- =log: same treatment everywhere -> ${notesIri} subjectTemplate token
  normalizes slugs into the shared notes: space (type work:LogEntry);
  date:/subject: -> dcterms:date/foaf:primaryTopic. Verified on real data:
  notes:20251113T20-woodmans-bins + notes:20261026-zook-park-bin-research.
- similar-to semantics clarified: author shorthand for "pretend this entry
  has ~the target's headers". Decision: record the POINTER only, never
  inherit/merge (ambiguous guess). Guarded by new test
  bintypes similar-to (referrer must NOT gain target's title/volume).
- Dual-emission question from owner prompted the schema half: namespaces
  dialect now supports subproperty-of:/subclass-of: headers emitting real
  rdfs:subPropertyOf/rdfs:subClassOf triples (aliases expand in iri VALUES
  too, like the predicate column); domain.tef declares all 7 work:* parent
  edges. So the parent relationship is now machine-readable schema, and the
  parent= dual-emission in data is an explicit denormalization for the
  reasoner-free loader. Recommendation: keep schema edges authoritative;
  drop or toggle data dual-emission once TS1010 computes property closure.
60 tests; vocab 179 terms undefined 0.

## 2026-12-02 - Round 10: plural individual directories, capitalized individuals - Master Qwen

Convention settled with owner (rooted in their TS habits: plural module for
instances, singular for the type): singular segment = term space, plural =
individual directory, individuals capitalized. Renamed the three
togetl: individual dirs: source:->sources:, dialect:->dialects:,
document-import:->document-imports:. Dialects keeps lowercase machine
tokens (filenames/CLI/short headers) with an INDIVIDUALS display map
(parts->Parts, bintypes->BinTypes); legacy singular dialect URIs still
resolve; old source: URIs kept as aliases in sources.tef so pre-rename
headers canonicalize (verified). Fixtures + tests + AGENTS.md updated;
regenerated streams show togetl:sources:/document-imports: throughout.
60 tests green.

## 2026-12-02 - Round 11: plural-directory rule reverted (owner veto via point 4) - Master Qwen

Owner judged enforced plurality not worth it (mass-noun/generalization
problem; they are a singular-table-name person anyway). Reverted the three
round-10 renames: source:, dialect:, document-import: restored (zero-churn:
plural URIs only ever existed minutes of local time in regenerable streams;
fixtures/vocab/AGENTS/tests reverted, no alias cruft needed). RETAINED from
round 10: capitalized individual names (dialect:Parts, dialect:BinTypes via
Dialects.INDIVIDUALS display map; lowercase machine tokens unchanged) and
the owner-named plural spaces notes:/prints:/thingies: as named. Rule is
now "directories keep the name their naming act gave them"; lint test
renamed individual naming pins the current surface. 61 tests.

## 2026-12-02 - Round 12: plural individual directories restored, rules settled - Master Qwen

Owner asked for consistency + a structural type/individual distinction and
left the choice open. Went plural (back to round-10 spelling): plural class
names don't exist, so directory plurality is the only non-brittle signal;
case and segment-count alternatives broken by togetl:tef:Directive etc.
Reverted round-11: togetl:sources:/dialects:/document-imports:/observations:,
fixtures/vocab/AGENTS/tests updated (no external URIs ever shipped; zero
migration). Mass-noun escape hatch documented (choose+register, don't
derive). Header forms for owner to paste into docs finalized:
togetl:file-id: <Name> (short, via sources.tef alias) or full plural URI;
source-dialect lines wait per-dialect go-ahead. 61 tests.

## 2026-12-02 - S36CR-34 slice 2: qualified headers -> sosa:Observation - Master Qwen

Mechanism (table-declarative, no DSL):
- MappingTable.fieldRule gains `base/*` pattern fallback: `height/without-lid`
  resolves to the row declaring header `height/*`.
- New `observation` valueParser (hardcoded qualifier classification, per the
  owner's "regex list in Java, not Lisp" directive):
  * ISO date(/time) prefix -> sosa:resultTime (date + trailing id suffix,
    e.g. notes/2025-11-13-16428012, is MEANINGFUL, not a defect: asWritten
    keeps it, no exit-2 flag);
  * plain kebab slug (without-lid) -> sosa:usedProcedure -> reusable
    thingies:procedure:<slug> typed sosa:Procedure;
  * else -> observation kept + unparsed-value warn.
- Deterministic node: togetl:observations:<shortSha256(feature, property,
  qualifier, value)> - idempotent re-import, no blank-node re-anonymization.
- result= note token picks the value parser for hasSimpleResult (quantity
  for dims, plain default).
- bintypes.tsv rows: height|width|length|volume|note|notes|status + /*.
Real BinTypes: bin 4025 now carries width=20+1/4 with-lid vs width=20
without-lid as distinct observations; 3 dated notes; only variant/* remains
unmapped (sub-entity family, slice 2b). Exit-2 down to the 1 stacks-on
annotation (intended rename nudge). Oxigraph demo: "all observations about
bin X" + procedure joins work in SPARQL. 61 tests.

## 2026-12-03 - Round 13: bin/lid/variant model - flat entries recommended - Master Qwen

Owner weighing two spellings for BinTypes variants:
(A) inline compound headers under one =type: variant/black/box-id: WSTYPE-40221,
    variant/black/upc: ...  (needs a grouping parser; variant entity keyed on
    box-id, color+upc+refs hang off it)
(B) flat: each box/lid is its own =type WSTYPE-40221 with `family:` backlink
    and `lid:` forward-link to WSTYPE-40222.
(B) is now implemented (rows + work:variantOf/work:hasLid vocab + test), and
is recommended: (A)'s own example allocates separate WSTYPE ids for box/lid,
which is exactly (B)'s entries; flat reuses ALL existing machinery (color:,
upc:, observations, stacks-on-lid-of, photo-ref all work unchanged per entry),
one subject per entry, and finally gives lids their own identity for the
pair-fix. Current compound variant/* in BinTypes.tef stays report-unmapped
= migration nudge (same pattern as stacks-on); if owner still wants (A)
working before migrating docs, a VariantParser is ~1 focused commit.
61 tests.

## 2026-12-03 - Projects dialect: status/DATE observations at scale, skip=, inline titles - Master Qwen

mappings/projects.tsv (dialect `projects`, registered): 318 entries -> 2596
statements on the real file. 143 status/DATE (+1 satus/ typo, +1 result/)
sosa:Observations; subtask-of/member-of dual-emit dcterms:isPartOf;
succeeds -> dcterms:replaces; related-to -> work:relatedTo parent=seeAlso;
depends-on -> dcterms:requires; tags/keywords -> schema:keywords; result ->
refOrPlain (WSITEM-100874 resolves as IRI, prose stays literal, no false
defect).

New generic machinery this slice needed:
- entry note `skip=true`: available-ids blocks vanish silently (owner D6,
  "ignore the shit out of").
- EntryRule inline-title idiom: `=project WSPROJECT-200279 - Build the...`
  now resolves subject from the leading id AND emits dcterms:title from the
  tail (suppressed when an explicit title: header exists) -- 32+8 entries
  were previously unmapped wholesale.
- TimestampParser: xsd:gYear / gYearMonth partials (created: 2023-01), and
  " ; asides"/"(asides)" typed-date the date, keep raw as togetl:asWritten.
- stat/ and Parts: "unmapped headers" turned out to be a RAW-GREP ARTIFACT:
  the TEF lexer stops headers at the first blank line, so MQTT topics and
  org section headings are content. Report was right; census misled me.
Remaining Projects report (13 rows, honest): 3 unmapped single fields
(context/ideated/todo - owner to name), asWritten nudges (tags 31,
created-asides 5, satus, short-desription, photo-picgrid-ref), 1 title
conflict, 2 bad doc-ref IRIs, 3 unparsed refs. 62 tests.

## 2026-12-03 - Owner field-calls batch: ignore parser, value=/ideated, work:context + Plants non-finding - Master Qwen

- Variants: owner chose flat `=type` list only; compound variant/* parser stays
  unbuilt (nothing was written for it - correct call).
- `todo:` -> new `ignore` no-op parser with reserved sink predicate
  togetl:ignored (declared, never emitted - guards stay honest).
- `ideated: <date>` -> observation row with new `value=` note token: fixed
  result "conceived" + date parsed FROM THE VALUE as resultTime (asides
  stripped via stripAsides, raw kept asWritten).
- `context: Marvin House` -> work:context free-form literal.
- Non-finding: Plants.tef (and all of ProjectNotes2) contains NO login or
  credential headers - my earlier "Plants' logins" summary line was wrong;
  corrected in the record.
Real Projects import: 51 unmapped occurrences are ALL as-written nudges
(tags 31/36, created asides...); 330+ entries fully covered otherwise.
62 tests.

## 2026-12-03 - Orders dialect + WSIRDER alias + shared stripAsides - Master Qwen

mappings/orders.tsv (dialect `orders`, INDIVIDUALS Orders): 155 =order
entries -> 1391 quads. Vendor order-id zoo policy: frequent vendors get
dedicated predicates (work:amazonOrderId etc.), 25 single-use spellings
(pi-hut-oder-id, wesdpi-order-ref, wisdpi-confirmation-number...) fold onto
class predicates (work:orderId/confirmationNumber/trackingNumber) with
asWritten preserving the vendor spelling; ALL dual-emit dcterms:identifier
(parent=, 141 triples) so "every identifier of this order" is one pattern.
Cardinalities: ids/shipTo/product-ref * (multi-value is legit: split
checkouts, multi-package orders - conflicts vanished).
Identifiers.WS_PREFIX_ALIASES += WSIRDER->WSORDER (source has that typo once;
subject still resolves, same shared OID base).
TimestampParser refactored onto shared stripAsides: now also trims trailing
hedges (received: 2023-07-05T18ish -> T18 typed + asWritten).
Remaining honest flags (7, exit 2): date ranges (2026-07-08..14), `received:
yes`, comma-asides (", from Movin Shoes") - doc-hygiene, parser must not
guess them. suborders/* + items/* compound families (24 rows) left unmapped
as migration nudge per owner's "hold out for flat =type" call. ANOMALY:
one =order entry carries `coat:` - StainedItems grammar leaking into
Orders.tef; owner to look. 63 tests; vocab 223/undefined 0 across 5 tables.

## 2026-12-03 - --flatten export + calendar-true timestamp typing (WebVOWL bug report) - Master Qwen

Owner hit WebVOWL rejecting .nq ("NQuadsDocumentFormat cannot be cast to
PrefixDocumentFormat" - OWL API wants prefix formats; TriG GRAPH blocks
would ALSO fail its strict Turtle parser). Fixed: RdfExporter/`togetl
export --flatten` merges named graphs into the default graph, deduplicated,
producing strict Turtle. Validated all four artifacts parse with rdflib
format=turtle (OWL-API stand-in) - /tmp/{bintypes,projects,orders,vocab}.flat.ttl.

Validator output exposed a real stream bug my earlier regex-only timestamp
branch had shipped: `2025-07-02T14, 2025-07-03T10` typed as xsd:dateTime,
out-of-range days as xsd:date. Now: Identifiers.isIsoTypedValueValid gates
ALL date typing via java.time (calendar-checked, hour-only allowed);
isoDateTimeFromQualifier accepts partial precisions (2023 -> gYear,
2023-11 -> gYearMonth) and validates full ones; ObservationParser types
resultTime by precision via shared isoDatatype; pure-numeric qualifiers
can no longer masquerade as sosa:Procedure individuals (letter required).
status/2023-11 regressions covered in tests. 63 tests, streams revalidated
zero bad typed dates.

## 2026-12-03 - Slice 3: staineditems dialect, coat parser, annotation softening - Master Qwen

mappings/staineditems.tsv (6th dialect): 1738 entries -> 19527 statements.
- =coat-application (WSEVENT) -> work:CoatApplication + prov:used (substance-ref),
  prov:atTime (applied), work:appliedUsing, work:appliedTo (csvPartRef, tolerant).
- NEW `coat` valueParser for the 1820 legacy `coat:` strings: conservative
  lossless reification - hash-minted togetl:activities:<hash> (item+raw),
  work:substanceName LITERAL (never guessed to WSTYPE, owner round 8),
  unambiguous embedded date -> prov:atTime, full raw -> togetl:asWritten,
  AS_WRITTEN_FIELD report marks each for migration to structured entries.
  Parenthetical method/location taxonomy deliberately unparsed pending owner.
- NEW reference-annotation report kind (SOFT): "WSITEM-200551 (back, edges)"
  resolves leading token, keeps note, no longer counts as source defect
  (was flooding exit-2: applied-to 86 etc.).
- splitCsv now paren-aware (commas inside parens annotate, don't split).
- =itwm entry typo -> asWritten=itwm row; =voat-application typo row;
  =sanding/=event/=note mapped; =narrative + =todo skip=true; =type (1)
  left for owner.
- refOrPlain resolves print-slugs (2024-02-19T22:00-E3) into prints: (print-id).
Fixed self-inflicted bug en route: a "no-op guard" replace had clobbered the
`log` entry line - caught via minimal repro; test staineditems mapping (64
tests) now covers structured+synthetic+typo paths with deterministic IRIs.
Oxigraph: "what got coated in X and when?" answers across BOTH notations.
Remaining 161 defects = genuine source placeholders/prose (item-123 etc.).

## 2026-12-03 - Plants dialect + togetl:quarter datatype - Master Qwen

mappings/plants.tsv (7th dialect): 197 entries -> 1896 statements, 208
sosa:Observations (status(es)/, location(s)/, environmental-change(s)/,
replantings/, feedings/, alterations/, notes rows all via base/* patterns;
plural families get asWritten family nudges, singular stays canonical).
=task values are dated slugs (2025-10-23-soilify) -> notes: space typed
work:Task (29 minted); =narration/=info skip=. microchip/spayme numbers
-> identifier parent dual-emit. NEW datatype togetl:quarter for the
2024Q2/2026-Q1 precision (xsd lacks gYearQuarter; corpus uses it):
normalized yyyyQn, typed into sosa:resultTime. Defects 7 -> 1 (genuine
prose value). pohoto-ref typo row added. 65 tests, vocab 265 undefined 0.

## 2026-12-03 - export --format=owl: schema-only OWL-shaped view (WebVOWL)

WebVOWL reported "Received empty graph" for vocab.flat.ttl: its OWL-API
generator only draws schema entities (owl:Class / owl:ObjectProperty /
subClassOf / domain / range axioms); our vocab declares rdfs:Class /
rdf:Property with per-term metadata and instance-free content, so the
generated graph had nothing it recognized.

- RdfExporter gains OWL format: retainSchemaOnly() keeps statements about
  vocabulary terms (seeded by rdf:type rdfs:Class|rdf:Property, grown via
  subClassOf/subPropertyOf/domain/range), recasts rdfs:Class -> owl:Class
  and rdf:Property -> owl:ObjectProperty (stream carries no
  datatype-vs-object property distinction), drops bookkeeping + instances,
  default graph. CLI: togetl export --format=owl.
- vocab/domain.tef: the decided class edges finally declared:
  work:CoatApplication & work:ShopEvent subclass-of prov:Activity;
  work:SandingOperation subclass-of work:ShopEvent.
Result: 41 classes + 178 properties + 12 hierarchy axioms, strict-Turtle
valid; /tmp/vocab.owl.ttl ready for WebVOWL retest (expect: property nodes
float unless domain/range exist - honest rendering of what we've asserted).
65 tests.

## 2026-12-03 - work:ShopEvent -> work:WorkshopActivity - Master Qwen

Owner rename. Chose Activity over Event: it's what we assert
(subclass-of prov:Activity), matches round-3's doings-vs-knowings split
(misting/sanding/coating are activities that HOST observations), and
"Event" would collide in prose with dated log entries while WSEVENT-*
is only the id family's name. Updated domain.tef type entry (description
now states the base-class role for operations carrying measurements)
and staineditems.tsv `=event` row; SandingOperation subclass-of follows.
No issued data churn (streams regenerable; one `=event` entry in file).

## 2026-12-03 - WebVOWL "empty graph" diagnosis: OWLAPI parses us fine - Master Qwen

Ran the actual net.sourceforge.owlapi 5.1.20 against the artifacts:
vocab.owl.ttl -> axioms=236 classes=41 objProps=178 (parses perfectly;
the emptiness is WebVOWL's own graph step, likely pruning unlabeled,
unconnected Declarations). plants.nq -> 10 inferred classes from type
assertions - hence the lone "Observation" node.

Improvements to the owl export:
- general:shortDescription -> rdfs:comment, general:name -> rdfs:label
  (WebVOWL labels nodes; unlabeled singletons are prune-bait);
- blank-node owl:Ontology declaration header added.
Result: 455 axioms, 41 classes, 178 properties.

Experiment kit handed to owner (isolates remaining unknowns):
/tmp/vocab.owl.ttl   - labeled + header (pruning hypothesis)
/tmp/vocab.taghttp.ttl - tag: rewritten to http://ns.nuke24.net/... proxy
                          (IRI-scheme hypothesis; visualization-only copy)
/tmp/vocab.owl.rdf   - RDF/XML serialization (format-quirk hypothesis)
Note the honest baseline: with no domain/range asserted, WebVOWL can only
show sparse nodes + the few hierarchy edges. Derived domain/range from
mapping tables (marked non-axiomatic) would be the connected-picture work.
Probe lives at /tmp/owltest (throwaway). 65 tests.

## 2026-12-03 - Header canonicality: full URIs required, short names dropped; S36CR-42 org importer - Master Qwen

Owner ruling: file headers (TEF line headers, org #+TOGETL-FILE-ID /
#+TOGETL-SOURCE-DIALECT keywords - spec now live in 3DPrintingLog.org)
carry CANONICAL FULL URIs with capitalized dialect individuals
(tag:...:togetl:dialects:BinTypes). Removed: bare-name aliases from
sources.tef, legacy lowercase/singular dialect URI acceptance, and
short-name resolution on the header path (source-dialect header now
nameForUri: URI-only; --dialect CLI keeps short names - Makefile).
AGENTS.md documents it. Tests: legacy URI asserted rejected; fixtures
already canonical. Next priority per owner: S36CR-42 org-native importer
(org -> TOGETLTSV directly, no TEF porcelain); 3DPrintingLog dialect
(prints: events, config-vs-measurement keys, thingies:slicer:*).

## 2026-12-03 - WebVOWL isolation confirmed: tag: IRIs; --proxy-iri flag; owner headers live - Master Qwen

vocab.taghttp.ttl RENDERED in WebVOWL (confetti + Activity cluster, as
predicted) while identical-content tag: file stays empty -> tag:-scheme
IRIs are the poison, confirmed by differential. Made it a supported feature:
RDFExporter/`togetl export --proxy-iri from=to` (repeatable) rewrites IRI
prefixes in @prefix declarations + absolute IRIs, never literal text; qnames
survive through proxied namespaces. /tmp/vocab.web.ttl: 455 axioms, 0 tag:
remnants, OWLAPI-probe identical counts.
Owner also: fixed Orders coat:->cost: (TODO Q3 closed), added canonical
headers to all 5 mapped ProjectNotes2 files - flagless `togetl import` now
auto-detects dialect + source identity for every one (verified: togetl:
dialect togetl:dialects:Orders etc. in output). Orders defects after fixes:
7 unparsed (genuine date shapes: ranges, multi), 37 unmapped (suborders/*
compound + rare), 55 asWritten nudges (by design).
WorkshopActivity note: SandingOperation subclass already asserted; if the
`sanded:` verb headers should ALSO become operations, that is the deferred
lifecycle-reification decision. 65 tests.

## 2026-12-03 - Round 14: sanded/wet-sanded reified as SandingOperation (operation= token) - Master Qwen

Owner call: `sanded:` should turn into a Sanding just like `coat:` turns
into a CoatApplication. New general `operation` valueParser + `operation=<iri>`
field-note token (parsed/expanded/validated in MappingTable):
  item work:sanded <togetl:activities:hash(item,class,raw)>;
  activity typed by the operation= class AND prov:Activity;
  prov:atTime from any unambiguous date in the value; raw kept as togetl:asWritten;
  no tool/grit splitting (no guessing).
Rows: sanded + wet-sanded -> operation=work:SandingOperation (wet distinction
stays on the work:wetSanded predicate + asWritten). 311 activities minted on
the real file; 65 tests. Marked via git notes as the semantic merge point
before the org-native importer (S36CR-42) starts.

## 2026-12-03 - S36CR-42 phase 1 done: org-native generic importer - Master Qwen

--format=org (auto by .org extension) -> OrgReader -> GenericOrgDialect ->
togetl:org: structural statements, fully lossless: headings (level, title,
TODO keyword, priority, tags, CUSTOM_ID + drawer properties), persistent-
stack nesting (654 subHeading edges on the real log - a per-iteration
cursor bug that flattened everything is now test-pinned), body sections as
verbatim text/org literals, tables (affiliation by parser heading index,
rows/cells incl. separator lines kept raw), planning/links/timestamps/
checkboxes, #+ directives, org-diagnostic report kind (5 on the real log:
3 duplicate CUSTOM_IDs - genuine source bugs: 2026-08-19T17:00-DB,
2026-08-24T17:01-DB, WSITEM-200844). FileHeaders.scanOrg reads
#+TOGETL-FILE-ID/#+TOGETL-SOURCE-DIALECT (case-insensitive). Registered
3DPrintingLog in sources.tef. Real harvest: 759 entries, 260335 statements.
Tests 66 (new generic org dialect + smoke). Next: the 3DPrintingLog MAPPING
dialect (phase 2) on top of this; duplicate CUSTOM_IDs want doc fixes first.

## 2026-12-03 - S36CR-42 phase 2: the first org MAPPING dialect (3DPrintingLog) - Master Qwen

Owner cleaned the log (dupes 5->2) and documented drawer conventions in-file
(#2026-12-03-3pl-drawer-usage): single CUSTOM_ID, PRINT_ID/ITEM_ID/GCODE_ID
association slots, repeated settings = changed mid-print. Built on that:

- MappingOrgDialect: classifies headings (print-slug CUSTOM_ID -> print /
  ${printsIri} work:PrintEvent; dated CUSTOM_ID -> note / notes:; arbitrary
  anchor -> thingies:anchor:<id> work:Anchor; none -> aggregated soft report)
  and feeds synthetic TEFEntry objects to the existing MappingTEFDialect -
  patterns, note-tokens, value parsers, conflicts all reused with zero
  duplication; no TEF file ever exists.
- mappings/3dprintinglog.tsv: config inputs (Z_OFFSET etc. quantity,
  cardinality * BY DESIGN - repeats are mid-print changes, not conflicts),
  ITEM_ID/ITEM_IDS/FILAMENT_ID/BATCH_ID/PROJECT_ID/SUBJECT_ID refs,
  PHOTO_REF, RESULT refOrPlain; source case-typos (PHOTO_REf, Z_OFFSEt,
  PRINt_SPEED, GCODE_ID?, CUSTOM_UD...) map with asWritten nudges.
- ${anchorIri} template token; vocab: work:PrintEvent (subclass-of
  WorkshopActivity), Anchor, zOffset/nozzleTemp/bedTemp/xyOffset/printSpeed/
  extrusionMultiplier/gcodeRef/gcodeNumber/forProject/printTime/relatedItem/
  filamentRef/batchRef/usedGlue/fedFromDryer/preparation.
- Two bugs caught by minimal repro: double document metadata (dialect vs
  CLI both emitting - dialect now owns it), and the note-anchor identity
  failures whose "unmapped tef:content-type x89" was downstream noise from
  aborted subjects - fixed by staging anchors instead.
Real file flagless (header-selected dialect): 492 entities (295 PrintEvents,
107 LogEntries, 90 Anchors), 1576 statements; 9 honest defects incl. the 2
remaining duplicate CUSTOM_IDs (2023-11-09T12:17-KM, 2026-02-28T17:07-KM).
67 tests. Open: printer-code -> machine registry link; mid-print setting
ORDER; p1404a gcode-id minting; org link checker for broken #fragments.

## 2026-12-17 - interpretation is a (format, dialect) pair; generics retired - Master Qwen

The generic/structural dialects (GenericTEFDialect, GenericOrgDialect,
GenericManifestDialect) are gone: nobody was reading structural dumps,
so "undeclared input" now means "refused input" instead of "harvested
losslessly". Consequences, all owner-rulled this session:

- One dialect registry (Dialects.SPECS): name -> {mapping table,
  formats}. Parts is the one multi-format row (TEF+manifest), kept as
  the format+dialect proof of concept. Manifest narration in
  vocab/{org,manifest}-dialect.tef now says the structural terms are
  reserved, since nothing emits them.
- New Format enum + FormatAndDialect bundle: the pair is resolved once
  per file and passed around whole. Format sniffing reads leading
  lines only: a #format URI names the format exactly, a "#+" line is
  Org (corpus convention), else TEF. Filename extensions never
  participate, which also fixes stdin (the temp-spool suffix used to
  force .tef).
- Dialect selection: --dialect > the file's togetl:source-dialect (or
  #+TOGETL-SOURCE-DIALECT) > per-file refusal. No default. The CLI
  silently ignoring a file declaration is now a warning plus a
  "dialect-override" report row; a bogus declared URI refuses just
  that file, siblings and already-staged output survive (was: whole-run
  abort for TEF, silent fallback to generic elsewhere). The --format
  CLI option is gone; knowing the format never gets you an import
  without a dialect.
- Dialect URIs resolve by whole-URI comparison now, not trailing
  segment ("urn:whatever:Parts" no longer selects Parts).
- The 48MB-heap streaming test runs through Namespaces.tsv (all-unmapped
  input) because mapped imports hold a per-document statement-identity
  set by design - O(statements), a consequence of the round-28 set
  semantics, not a streaming regression.
- fixtures/upstream + scripts/fetch-fixtures.sh removed: the cached
  copies had already drifted from the real corpus (3DPrintingLog.org
  gained a #+TITLE; the fixture predates it). fixtures/demo stays
  canonical.
- Two owner TODO/Hmm comments in ImportCommand answered by this (Format
  enum exists; dialectFromCli replaced by a nullable cliDialect).
  VERSION 0.9.1-SNAPSHOT / VOCAB 0.9: recorded dialect identities and
  the import CLI surface changed, so re-imports shift.

Open threads from the review that survived: R1 (:STATUS: drawer never
reaches work:status despite the table comment - structural dialects
were the old excuse, now it's just unimplemented), R2.1 (the org
identifiability gate still ignores CLI-supplied identity), R3/R4
(period canonicalization still lives in ~three places: Format isn't
yet that consolidation; isoDateTimeFromQualifier/documentScopeDate/
ObservationParser branches remain parallel implementations).
