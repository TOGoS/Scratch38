# Ontology rules

Reference form of the settled modeling rules. Decisions live where they're
enforced - code, mapping tables, `vocab/*.tef`, tests - and the *why*
belongs in the code itself, stated as a principle a reader needs (not a
citation of how it was decided); commit messages carry the history.
The old round-by-round brainstorm log was retired 2026-12-17 as a
decision store - it was brainstorming, not settled choices - and lives
on only in git history (`git log --oneline -- ONTOLOGY-BRAINSTORM.md`).
If this page drifts from the code or tests, this page is the bug. Term
definitions themselves are canonical in `vocab/*.tef` per AGENTS.md.

## Sourcing predicates

- Borrow standard vocabularies instead of minting: dcterms, foaf, skos,
  sosa, prov, plus `schema:keywords` and `sioc:content`. Every borrowed
  term is registered in `vocab/external.tef` as it gets used.
  (rounds 2-3)
- Ontology-level assertions (subclasses, subproperties) travel in the
  OWL export only; the statement stream stays instance-level. (rounds 2, 12)

## Naming

- Individual directories are plural segments — `notes:`, `prints:`,
  `thingies:`, `sources:`, `dialects:`, `document-imports:` (and
  `togetl:manifest:`) — because a class name is never plural: structural
  type/individual disambiguation without relying on case. We-minted
  individuals are capitalized (`dialects:BinTypes`); author-slug keys
  stay verbatim. Machine tokens now equal the individual name verbatim
  (S36CR-51, round 37): mapping files and --dialect accept the URI
  last-bit exactly, casing included - no lowercase/kebab third form.
  A lint test pins the individual-directory rule. (round 12, after 11's
  veto of 10 - read all three before changing it again)

## Identity

- All OID arcs live under enterprise 44868; 44848 was a typo, rewritten
  on emit with an `oid-enterprise-typo` report. (round 9)
- Entity-shaped CUSTOM_IDs are that entity, never an anchor:
  `WS{ITEM,BATCH,TASK}-N`, part bases, gcode variants, `S####` profiles
  (the latter two staged in `thingies:` until a minting scheme is ruled).
  Compound ids are their own thing; dated-slug id tails mean nothing —
  aboutness is explicit (`:SUBJECT_ID:`/`:ABOUT_PROJECT_ID:` →
  foaf:primaryTopic) only, and stays distinct from participation
  (`:PROJECT_ID:` → work:forProject) and task-tree membership
  (`:SUBTASK_OF:` → work:subtaskOf) (rounds 17-18, 36).
  (rounds 17, 18)
- Unidentified slugs (no date, no id shape) are FILE-LOCAL by
  assumption: mint as `<SourceName>:<slug>` inside the kind's staging
  space (e.g. thingies:anchor:3DPrintingLog:qtip-holder). This mirrors
  URI fragment semantics - `tasks.tef#Make_Nice_Sawtooth_Synth` is the
  pointer-to-source of `MusicTasks:Make_Nice_Sawtooth_Synth` - so the
  IRI stays readable and its source-file segment points straight at
  the document where a real id should be added. Dated slugs are
  globally unique by design and keep the dated-slug mapping.
  (rounds 32-33)

## Claim taxonomy

- "Told the machine" (config): direct predicates, print-only domain
  knowledge. A stray `:Z_OFFSET:` on a non-print heading reports as
  unmapped-field instead of emitting onto the wrong entity.
  (rounds 3, 18)
- "Read off the world" (measurements): deterministic-hash
  `togetl:observations:` nodes with feature/property/result (+resultTime
  when recorded; partial dates keep xsd-or-custom precision). (rounds 2, 16)
- "Did by hand" (activities): PROV, via the `operation=` token
  (coat → CoatApplication, sanded → SandingOperation ⊆ WorkshopActivity).
  (rounds 3, 14)

## Event-shaped records

Observation, actuation, and activity share one skeleton - a reified
(subject, property, value) claim with its own time/method/agent -
differing by DIRECTION OF FIT between record and world:

| flavor | direction | can be | predicates |
|---|---|---|---|
| sosa:Observation | world -> record | wrong | hasFeatureOfInterest, observedProperty, hasSimpleResult, resultTime, madeBySensor, usedProcedure |
| sosa:Actuation | record -> world | ineffective | hasFeatureOfInterest, actuatedProperty, hasResult, resultTime, madeByActuator |
| prov:Activity | agent -> world | unhappened | used, wasGeneratedBy, atTime, wasAssociatedWith |

- Type-level unity lives in the OWL layer only: sosa types carry
  `subclass-of: prov:Activity` headers (SSN's event alignment); instance
  streams stay ontology-free.
- Instance data keeps the families separate. Consumer equivalences:
  resultTime ~ atTime; madeBySensor ~ madeByActuator ~
  wasAssociatedWith; observedProperty ~ actuatedProperty. Mint an
  umbrella time predicate only if cross-flavor queries hurt.
- Reify when the claim is ABOUT AN OCCURRENCE: the source names it (a
  WSEVENT id), its facets need a shared subject, sibling claims of the
  kind are records (status/*), or metadata needs a subject of its own.
  Unadorned one-shot facts stay bare triples (print work:zOffset 0.1mm) -
  a default, not a prohibition.
- Node identity comes from the claim, never from position: an explicit
  source id wins; otherwise hash subject + kind + time + value - both
  togetl:observations: and togetl:activities: mint this way. Positional
  ids break across edited re-imports and cannot join across documents.
  If two distinct events collide in one hash, the source failed to
  discriminate them: that is a doc fix, not a reason to go positional.

## Value decorations (status asides)

Claim values may carry decorations - `done (2022-12)`,
`tabled (2023-11-15; parent done) ; reconsider later`. The observation
parser (round 30) splits every parenthesized group and trailing
semicolon segment into fragments, classified: date-like -> the
claim's time (and, for bare headers, the observation identity seed, so
`status: done (D)` and `status/D: done` mint the SAME node); hedges
(`ish`, `?`, `~`) -> asWritten echo; everything else -> rdfs:comment
on the observation. A date given BOTH in the header qualifier and an
aside is accepted twice with an `aside-date-conflict` report. Bare,
undecorated `status:` lines on result=plain rows stay direct claims
(round 2); rows like measured durations reify regardless.

## Body-text predicates

Declared per entry type in the mapping tables' `content=` note (rounds 21, 22):

- Object/event-shaped entries: `content=description` → dcterms:description.
- Record-like entries (=log, =note, narration, anchors): `content=sioc:content`
  — the entry is a connector of its text and its fields, and is never
  identified by its text (identically-worded bodies cannot conflate records).
- `rdfs:comment` only for genuinely annotative text: row-Note columns,
  conflict remarks, vocab term documentation.

## Metadata placement (layered identity)

A claim belongs on the **most specific layer whose identity determines it**
(rounds 20, 24):

- **Content-hash blob** (`urn:bitprint:`, `urn:sha1:`): only facts
  derivable from the bytes — length, hashes. Never mtime, inode, or
  MIME type.
- **Canonical gateway URL** (`http://<host>.nuke24.net/uri-res/raw/<urn>/<name>`):
  a wrapper whose own path determines filename and served type — which is
  why `fileRef` deliberately does not re-assert `general:filename`/
  `rdf:type togetl:File` on canonical URLs, and uses blank nodes only
  when no canonical wrapper exists.
- **Filesystem entry** (`file:` URI, manifest line): mtime, inode.
- **Record**: the entry's own reading of its text.

Annotated resources are distinct resources: `data:text/html,abc` ≠
`data:text/plain,abc` ≠ the blob — each is a wrapper layer; *casting*
(unsheathing layers) lands any of them on the shared blob, and the cast
is computable from URI structure. (round 24)

The rule is **strict for closed identities** (a blob whose identity is
its bytes must not carry claims that two sources could contradict) and
**loose for open identities** — real-world objects and concepts are
*constituted* by authorial description, so `dcterms:description` of a
project needs no wrapper and no reification. When in doubt, a
`sosa:Observation` is always correct — but it is a tiebreak, not a tax
on ordinary speech. (round 25)

## Literal type slots

TOGETLTSV literals carry two type slots that must not be conflated (round 23):

- `data:<mediaType>,<value>` — **annotative**: how to render these chars;
  the referent stays the resource.
- `<lexical>|<datatype-iri>` — **convertive**: RDF's `^^` generalized to
  by-reference lexical forms. `data:,12345|xs:decimal` denotes the
  *number* 12345, not a byte blob, and many notations collapse onto the
  same value.

(Plain RDF/Turtle has only the convertive slot; media types in RDF
literals degrade to datatype URIs or plain strings. Our two-slot design
keeps both readings — preserve that in any export format.)

## Tables and manifests as entries

- Author logs keep deliberate structure in `#+NAME` tables and column
  headers ("vaguely machine-readable" by design; `.` cells are Org
  width-padding). Known shapes become synthetic entries in the org/
  manifest dialects and reuse the same mapping tables — no column DSL;
  scan heuristics live hardcoded in Java, documented. (round 15; S36CR-42/44)
- Multi-route joins (print→part via gcode *and* via items) are the
  correctness signal: registry data derived independently from two
  documents converging byte-for-byte (488 gateway URLs) means the IRI
  spaces line up rather than fork. (rounds 15-16; S36CR-44)

## Parser humility

Never silently drop, never invent identities, never repair source
documents. The report is the doc-fix queue — a future fixer tool reads
it; warning-and-no-op beats guessing (rounds 18, 20; owner report-UX notes).
