# ProjectNotes2 ontology exploration (S36CR-030 — brainstorm / decision log)

Branch: `subtrees/s0036/s36cr-30`. This file is the append-only *why*:
rulings land as dated rounds and never get rewritten, so amendment
chains stay visible (10→11→12, 21→22→25, 24→25). Where rounds amend
each other, the LATER round wins. Reference form of the settled rules
lives in [ONTOLOGY.md](./ONTOLOGY.md); term definitions are canonical in
`vocab/*.tef` (AGENTS.md).

Gaps in this log: rounds 13, 14 and 19 landed as code+commits without
their own sections (see EntryRule/ValueParsers comments, the manifest
branch commits, and `git log --format=%s | grep -i round`).

## Goal

Extend the TOGETL RDF model beyond the two files we already map
(`3DPrintingData.tef`, `namespaces.tef`) to the rest of the ProjectNotes2
corpus, reusing existing `general:`/`3dparts:`/`togetl:`/`wsitem:` terms where
the concepts overlap and proposing new families where they don't. For each
file: inventory the entry types and headers (script-counted), decide what
entity each `=` entry denotes, and sketch header→predicate mappings with the
"parse best-effort, warn on the unrecognized" policy.

## Files under consideration

| File | Lines | Primary entity | Notes |
| --- | --- | --- | --- |
| `2023/3DPrinting/3DPrintingData.tef` | — | part / category / standard | **already mapped** (reference) |
| `2023/3DPrinting/3DPrintingLog.org` | 21260 | print *events* (org log) | Org, not TEF; day-by-day |
| `2019/Parts.tef` | 4317 | parts/objects | pre-3DPrintingData parts file |
| `2022/Projects.tef` | 9075 | projects (WSPROJECT-*) | has `status/DATE:` headers |
| `2018/StainTest/StainedItems.tef` | 18187 | stained items + coat events | fuzzy `coat:` free text |
| `2021/Plants.tef` | 2389 | living things | `species:`, dated observations |
| `2018/BinTypes.tef` | 608 | storage-bin *types* (WSTYPE-*) | dimensions, `stacks-on:` |

Also spotted (candidates for later): `2023/Things.tef`, `2021/Tools.tef`,
`2022/GeoConsoleParts.tef`, `2022/Orders.tef`, `2023/GridbeamLampTypes.tef`,
`2019/WallMountStandards.tef`, `2016/Mishrooms/MushroomJournal.tef`.

---

## The observation / reification problem  (owner raised this)

The recurring shape is a **dated, attributed claim about a thing** that is a
property of the (thing, time) pair, not of the thing alone, and not of the
observation as an isolated node. Canonical example from the notes:

```
=type WSTYPE-4007
status/2026-01-03: it looks alright
height/without-lid: 4+9/16 in
```

The owner's framing — "the height varies over time; attach the measurement to
the specific observation event; the height also isn't a property of the
observation" — is **exactly** the motivating use case for the W3C standard
**SOSA / SSN (Semantic Sensor Network) ontology**, and it's worth anchoring the
whole exploration on because it is a solved, published problem, not something
to reinvent.

### Idiomatic solutions (survey)

1. **Classic RDF reification** (`rdf:Statement` + `rdf:subject/predicate/object`
   + `rdf:value`) — the 1999 answer. Works, but the reified node isn't a first
   class thing, metadata attaches awkwardly, and it's verbose. Generally
   discouraged now in favor of (2)–(4).

2. **N-ary relations** (W3C best-practice, 2006) — introduce a class for the
   relation instance with role properties:
   ```
   :obs_2026_01_03 a sosa:Observation ;
       sosa:hasFeatureOfInterest :WSITEM-4007 ;
       sosa:observedProperty     :height ;        # the property observed
       sosa:hasSimpleResult      "4+9/16 in" ;
       sosa:resultTime           "2026-01-03" .
   ```
   This is precisely the reified subject–predicate–object tuple the owner
   intuited. SOSA gives us the *names* so we don't invent them.

3. **SOSA/SSN** (W3C Recommendation, 2017; namespace
   `http://www.w3.org/ns/sosa/`). The Observation class links
   `hasFeatureOfInterest` (the thing), `observedProperty` (the quality),
   `hasResult`/`hasSimpleResult` (the value), `resultTime` and
   `phenomenonTime` (when the result was recorded vs. when it was true),
   `madeBySensor` (who/how — incl. a human with a tape measure), and
   `usedProcedure`. SSN adds `ssn:Measurement`, units, and property
   definitions. The spec's own "B.4 Tree height measurement" worked example is
   structurally identical to a dated dimension/status note. **Recommendation:
   model all dated observations and measurements as `sosa:Observation` (or a
   thin `togetl:Observation`/`togetl:Measurement` subclass) rather than
   inventing bespoke predicates.** Reuse beats invention, and it means our
   data interoperates.

   Key mapping to TOGETL: the "observation event" is a *node we mint* (like
   `3dparts:standard:<encoded>` subjects today) so it can carry `about`,
   `observedProperty`, `result`, `resultTime`, and free-text comment.

4. **RDF-star (`<<s p o>>`)** (RDF 1.2, 2024) — lets you say
   `<< :bin :height "4in" >> :observedOn "2026-01-03"` directly, asserting a
   property of a triple without a separate node. Elegant, but: (a) tooling for
   RDF-star in triple stores is still uneven; (b) our TOGETLTSV line format has
   no quoted-triple syntax; (c) SOSA already covers the same ground with a
   concrete node we *can* attach many properties to. **Note RDF-star as the
   "future, cleaner if/when the wire format supports it" option; don't build on
   it now.**

5. **Time-indexed properties / property versions** — a lighter pattern: keep
   `:height` on the subject but make each value carry its own
   validity/provenance node. This is basically (2) wearing a disguise; the
   cleanest version *is* SOSA.

### Proposed core pattern (draft vocabulary, to be placed in a new `observation:`/reuse `sosa:`)

Rather than minting one predicate per observable thing, mint an Observation
node per dated claim and point at a reusable **ObservableProperty**. This maps
the fuzziness directly:

- `=type WSTYPE-4007` → the *feature of interest* (a BinType entity).
- `status/2026-01-03: it looks alright` → an Observation whose
  observedProperty = `general:status` (or a new `togetl:condition`), result =
  the free text, resultTime = 2026-01-03, madeBy = the note author.
- `height/without-lid: 4+9/16 in` → an Observation of `dimensions:height`
  with condition/context "without-lid" and a measurement value that needs its
  own parse (see "measurement grammar" below).

The slash-qualified header form (`foo/DATE:` and `foo/qualifier:`) is a
recurring syntactic device across the corpus — I found `status/`,
`location/`, `environmental-changes/`, `replantings/`, `feedings/` using it.
That's the single most important parse pattern to get right.

### Measurement grammar (separate sub-problem)

Dimension values are their own mini-language, full of ambiguity we should warn
about rather than silently misparse. Observed shapes in BinTypes.tef:

- `14+9/16 in`, `20+5/16"`, `16+1/16" near corner` — mixed-number + unit +
  trailing free text.
- `23" x 16 1/4" x 12 3/8"` — three dimensions on one line, order
  (L×W×H) not declared.
- `36.3mm x 11.1mm`, `290mm between centers along edge` — metric, labeled.
- `volume: 27 gallon`, `listed-volume: 18 gallon` — a `listed-`/`measured-`/
  `advertised-` prefix that says provenance-of-the-value.
- `stacked-unit-height: 4+17/32 inch` — derived measure.

Proposal: a `measurement` valueParser emitting a reified value node
(quantity, unit, precision-as-written, provenance ∈ {measured, listed,
advertised}) rather than a flat string, and a warning whenever the unit is
missing or the shape is unrecognized.

_(file-by-file sections filled in below as each analyst report lands)_

---

## Field receipts: the slash-qualified header convention (script-counted)

Across Parts/Projects/Plants/StainedItems (excluding subagent deep-dives):

```
200  status/<date>          e.g. status/2026-09-14: done ; basically; scraps...
111  location/<date>         # the Workspool "where is it now" pattern
 41  notes/<date>
 35  alterations/<date>
 20  statuses/<date>         ← plural doublet of status/
 19  environmental-changes/<date>
 14  locations/<date>        ← plural doublet
  5  note/<date>             ← singular doublet
  3  changes/<date>, modifications/<date>, replantings/<date>, feedings/<date>...
```

Plus two parameterized-header families unrelated to dates, which are *config
namespaces in disguise*:

```
8  scad-vars/wall_thickness:            # OpenSCAD module params
2  slicer-vars/xy-compensation:
2  slic3r-vars/xy_compensation:         ← slic3r-vars vs slicer-vars doublet!
2  stat/tasmota_17F207/RESULT           ← raw Tasmota/MQTT topic keys in logs
3  cmnd/tasmota_17F207/POWER            ← and a command topic, too
```

Synonym-collision shortlist for the mapping layer (one predicate each, warn on
the legacy spelling): {status/, statuses/}, {location/, locations/},
{note/, notes/}, {slicer-vars/, slic3r-vars/}, {title/, short-description/}
(BinTypes switches from title: to short-description: at WSTYPE-4022 — the
convention change dated ~2025 in-corpus).

`=log <slug>` appears as an entry type in BOTH BinTypes.tef and Projects.tef —
a shared `togetl?/workshop:LogEntry` (or reuse of existing
`togetl:Narration` — note `=narration` is in 3DPrintingData and Plants; likely
log/narration are the same concept spelled differently — a candidate
`log/, narration/` doublet to resolve).

## ID-namespace finding (from `available-ids.org`, root of ProjectNotes2)

One OID base — `urn:oid:1.3.6.1.4.1.44848.260.` (confirmed: this is what
`Namespaces.WSITEM_NS` already is) — is shared by **all** `WS*` prefixes, with
numeric *ranges* allocated per category:

```
2083-2089   "types of wood"            ← allocated to WSTYPE-####
3539        6qt electronics bins       ← WSTYPE range
4001+       bin types                  ← WSTYPE-####   (matches BinTypes.tef)
4114        French-cleat standard      ← WSTYPE (but 4115-4116 flagged "?")
100046-9    4' gridbeams               ← WSITEM range
100448-9    WSTYPE-4114 French cleats  ← mixed: a WSTYPE referenced in an item range
202444-5    CostCo bin (physical)      ← WSITEM range
300519      an order                   ← WSORDER-####
```

Ontological consequence — the prefix is a **class hint embedded in the ID**, not
a separate namespace, and it's *not* perfectly consistent (a WSTYPE value shows
up in an item-allocated range). This means:

- `WSTYPE-nnnn` and `WSITEM-nnnn` are the same *kind* of name (both mint into
  `…44848.260.`) but denote different *classes*: a **type/spec** vs a
  **physical instance**. We should give these real classes, e.g.
  `workshop:ItemType`/`workshop:ItemInstance` (or reuse `general:Category`?
  no — a WSTYPE is more specific: a product-model/spec entity). The bin files
  are a *taxonomy of container types*, not inventory.
- A physical bin (`WSITEM-202444`) is an *instance of* a `WSTYPE` →
  candidate predicate `workshop:typeOf` / inverse `workshop:hasInstance`.
  Note BinTypes.tef itself says "WSTYPE-4007… See #2025-11-13T20-woodmans-bins"
  and mixes "WSITEM-4007"/"WSTYPE-4007" in prose (line 250, 287) — the author
  isn't disciplined about the distinction, so parsing it will be fuzzy.
- `WSORDER-####` (orders) and `WSBATCH-####` (purchases/batches) are event-ish
  entities that likely deserve their own class + `Orders.tef` cross-ref.
- The allocation *protocol* ("commit and push before IDs are official") means
  these are co-design inputs, not derivable — TOGETL must treat a WSTYPE/WSITEM
  URI as authoritative once minted.

`available-ids.org` also uses bracketed org dates `[2025-06-01]` — same date
convention as the `status/DATE:` headers, confirming a shared
`xsd:date`-as-annotation idiom across the whole corpus.

---

# Corpus-wide synthesis (from the 17-file sweep)

Method note: sweep used the same structural rules as `TEFParser.java`; counts
are script-produced. 238 distinct header base names excluding StainedItems;
`WS{ITEM,TYPE,BATCH,PROJECT,TASK,ORDER}-` shorthand appears ~7,000 times.

## Prefix census (the WSWHATEVER problem, concretized)

`Identifiers.WSWHATEVER_PATTERN` currently accepts WSBATCH|WSITEM|WSPROJECT|
WSTASK|WSTYPE and maps them **all** to the single OID base. The corpus uses at
least: WSITEM, WSTYPE, WSPROJECT, WSTASK, WSBATCH, **WSORDER** (Orders.tef,
whole file), **WSTYLE** (2 entries in BinTypes — maybe a typo of WSTYPE, maybe
a 7th class), and non-Workspool `JARSB-` (MushroomJournal jars). Plus in-corpus
typos: `SBATCH-200026`, `WITEM-200470`, `WEITEM-40016`.
→ Need an owner answer: is `WSTYPE-nnnn` a *class* (spec/model) whose instances
are `WSITEM-nnnn`s (→ propose `workshop:typeOf`), and do WSORDER/WSTYLE get
registered prefixes with warn-on-unknown handling in the resolver?

## The highest-leverage single feature: qualified-header mechanism

`key/qualifier: value` serves FOUR distinct jobs; a parser must classify the
qualifier, not assume dates:

| use | example | target model |
| --- | --- | --- |
| timestamp | `status/2026-09-14: done` | Observation node with `resultTime` (SOSA pattern) |
| state/axis | `length/without-lid: 30 inch` | Measurement + qualifier (context of measurement) |
| sub-entity | `variant/black/upc: 8 40254 20121 7`, `suborders/discs/received` | reified child entity (`workshop:Variant`, `ord:SubOrder`) |
| parameter | `scad-vars/wall_thickness: 0.95`, `slic3r-vars/xy_compensation` | `togetl:designParameter(name, value, system)` — per-design-system namespaces, NOT per-system vocab terms |

Date qualifier grammar observed: `yyyy`, `yyyy-mm`, `yyyy-Qn`, `yyyy-mm-dd`,
`yyyy-mm-ddThh`, `yyyy-mm-ddThhmm` — one regex family, normalize to
`xsd:date`/`xsd:dateTime`, **warn** when unparseable.

## Proposed families (working names)

- `workshop:*` — item identity/finishing: `coat`, `partialCoat`, `sanded`,
  `glued`, `labeled`, `label`, `owner`, `brand`, `color`, `material`,
  `distinguishingCharacteristic`, `typeOf` (instance→WSTYPE), `Kit`.
- Acquisition: unify `purchased/acquired/ordered/received/opened/placed/
  delivered(+by)` → one event pattern: `workshop:acquired {at, from, how,
  cost}` (prov-flavored; revisit vs SOSA/PROV alignment).
- `proj:*` — `status` (timeline via Observation), `subtaskOf`, `dependsOn`,
  `succeeds`, `result` (→ links into WSITEM/p-parts!), `ideated`.
- `hort:*` — `species`, `cutting/cutFrom`, `planted`, `replanting`, `feeding`,
  `environmentalChange`, `endOfLife` (absorbs discarded/depleted/died/
  discontinued as lifecycle verbs with dates). Note Plants.tef also covers
  people/animals → maybe name the family `living:*` or put under workshop?
- `dim:*` — `volume`, `height/width/length/depth` + measured/listed/
  advertised provenance; single-value reification (quantity, unit, provenance,
  context).
- `id:*` — scheme-tagged identifiers (`upc`, `modelNumber`,
  `vendorOrderIdentifier(vendor)`, `microchipNumber`, `zigbeeId`, …): prefer
  one `id:identifier` relation + scheme sub-properties over 30 predicates.
- `ord:*` — orders/suborders/payment evidence (Orders.tef; biggest new family
  in the sweep).
- `mfg:*` — recipe `process/consumes/produces/requiresTool/yieldCount`
  (9x9x13½ box; also serves "how was this item made" from Parts).
- `elec:*` — pinout/pinCount/pinSpacing (tiny, could defer).
- `obs:*` — observable properties (temperature/humidity/vpd/appearance/
  firmness…) mostly from JoeLog — these are `sosa:ObservableProperty`
  instances, arguably data not vocabulary (property URIs minted per
  observable, like standards).
- `general:isAbout` — needed for log `subject:`/`object:` (5 files use it).

## Synonym clusters (map → canonical, warn on variant) — top ones

- `description` (Notebooks) → `general:shortDescription`; typos `short-desciption`
  / `short-descripion` / `short-desription` join existing `short-descripiton`
  asWritten family.
- `stl-file|stl-ref|sytl-file` → `3dparts:stlFile`; `gcode-ref|gcode-file|
  gcode-id` → new; `design-ref|design-file|openscad-design-ref` →
  `3dparts:openscadDesign`; `photo-ref|image-ref|pohoto-ref|photo-picgrid-ref`
  → photo/image split by intent (photos of my item vs product images?) — needs
  owner ruling.
- `see-also|related-to|similar-to|sibling` → `general:seeAlso` (+ maybe
  `similarTo` as sub-property); `obsoleted-by|replaces` → `general:obsoletedBy`;
  `subject|object` (of logs) → `general:isAbout`.
- `member-of|member|members|memberOf(deprecated)` → existing core; containment-
  flavored `contains|component|has-component|contents/<date>` → sub-property
  family under isMemberOf.
- `satus/`, `statux`, `pucheased-by`, `produict-ref`, `protuct-ref`,
  `confiration-number`, `humdiity`, `=itwm`, `=voat-application` → asWritten-
  style typo registry (this corpus is FULL of them; the warn-then-normalize
  machinery we already built is the right tool).

## Weird-but-real parsing hazards (for the valueParser backlog)

- `source: Home Depot/2025-11-13 (1.98 USD each)` — vendor/date/price triple in
  one value; `cut: 2021-11-01, from WSITEM-400010` — event + provenance.
- Empty-value headers that still carry meaning: `log/2022-05-13T13:` (date IS
  the datum); `short-description:` empty (MushroomJournal).
- The lone `stl-ref: http://picture-files.nuke24.net/urn:bitprint:…` missing
  `/uri-res/raw/` (1 of 1489) — canonicalizer should *warn* and repair?
- `==item` escaped entry lines (StainedItems ×3) — TEF content-escaping; test
  our reader handles/ignores correctly in the eventual dialects.
- Filenames carry structure: `9x9x13½-inch-box.recipe.tef` — non-ASCII in
  filenames, `.recipe.tef` double extension convention.

---

# Owner rulings (2026-12-02 conversation)

1. **Generalized WS namespace rule:** anything matching `WS`+letters+`-`+number
   found in ProjectNotes2 resolves into the shared OID base
   `urn:oid:1.3.6.1.4.1.44848.260.`. The prefix (`WSITEM`, `WSTYPE`,
   `WSEVENT`, `WSORDER`, …) *hints* at the entity kind; the `=type` line is
   more specific (e.g. `=coat-application` is an event).
   → `Identifiers.WSWHATEVER_PATTERN` should widen from the current fixed
   alternation to `^WS[A-Z]*-\d+` (keep the optional ` p<page>` suffix), with
   unknown-letter prefixes accepted-but-noted rather than "Don't know how to
   URN-ify".
2. **Reverse mapping (OID → shorthand):** a strict type→prefix table is OK
   *provided* the type info is stored — i.e., the import must emit an
   `rdf:type` for every entity it minted a shorthand for, so re-shortening
   consults stored type, not memory. Prefix vocabulary so far:
   ITEM=item, TYPE=type/spec, BATCH=batch, PROJECT=project, TASK=task,
   ORDER=order, EVENT=event.
3. **WSBATCH semantics:** a *collection*, not an event; hints common origin.
4. **WSTYLE** (BinTypes ×2): treated as typo of WSTYPE → asWritten-style
   warning + normalize.
5. **Cross-prefix disagreement is author error:** one number called WSITEM in
   one place and WSTYPE in another → tool may *guess* from context but MUST
   warn. This makes prefix-vs-registered-type mismatch a first-class lint:
   when entity N has been typed `:ItemInstance` and later appears as
   `WSTYPE-N`, emit a warning row (and the reverse). Evidence this fires in
   reality: BinTypes prose mixes "WSITEM-4007"/"WSTYPE-4007" (L250, L287);
   `=item WSBATCH-201195` (StainedItems L14125); WSTYPE-4114 IDs inside an
   item-allocated range (available-ids.org).
6. **Corollary of the shared space (mine, to confirm):** numeric ranges are NOT
   class-disjoint (300xxx holds WSITEM spools, WSEVENT coat jobs, WSORDER
   orders, WSTYPE substances), so the class of a bare number is unrecoverable
   without the prefix or stored type — reinforcing ruling 2.

# Parser reality check (real TEFReader, generic dialect, 2026-12-02)

| file | result |
| --- | --- |
| BinTypes, Plants, Parts, Projects, Orders, Notebooks, MushroomJournal | import clean (bitprint source URI) |
| StainedItems.tef | **hard abort at L5248** (`=log 2021-08-13T11:15` has body lines with no separating blank → "Header line has no 'key: value' colon") |

StainedItems needs a one-line source fix (insert blank line after L5248) to be
ingestible at all — filed under "fix the source docs too" precedent (cf. the
3DPrintingLog.org drawer notes). Everything else parses today; the *mapping*
layer is what's missing.

---

# Per-file ontologies (condensed from deep-dive analyses; receipts in agent reports)

## StainedItems.tef — the finishing ontology (`finish:*`)

**This file contains its own schema migration.** `=log 2023-06-08` (L10627)
proposes, in escaped TEF (`==item / coat-ref / ==substance /
==coat-application`), a target model the author then implements from L10714:

```
=coat-application WSEVENT-300429      ; 188 entries, ids in WSEVENT 3000xx-30044x
  applied-to: WSITEM-200551, WSITEM-200552   ; targets (871 headers, some bare numbers!)
  substance-ref: WSTYPE-7001 (BLO)           ; → =substance entries (17, WSTYPE ids)
  applied: 2018-08-28T12:09                  ; start
  wiped-off: 2018-08-28T12:17                ; END of a durative event
  applied-using: WSITEM-100964               ; instrument (SOSA's madeBySensor analog)
```

…while 1,558 legacy `coat:` string headers predate the migration and **266
still appear after it** — both forms live to EOF. The ontology should adopt
the author's own target as canonical (`finish:CoatApplication` ⊂ event;
`substance`, `appliedTo`, `appliedUsing`, `appliedAt`, `wipedOffAt`) and make
legacy `coat:` a *fuzzy valueParser producing the same shape* with warnings.

**Legacy coat: grammar (script-classified, 1,891 values):** substance = text
before first `(`/` @ `/date token (74 begin with a WSID + gloss paren); paren
groups ≈ {timestamp 1,562 · method 647 ("applied with a pipe cleaner",
"Q-tipped on") · location-on-item 330 ("side A", "ends only") · count/wipe
style · ranges `(2018-11-16..18)` · freeform ~113}. Grammar covers ~96%;
remainder → keep raw + warn. Date position: never leading. 88.3% of values
contain a date. `applied-to: 100838` bare-number form (39×) = implicit WSITEM.

**Substances:** 17-entry `=substance` vocabulary (WSTYPE ids) vs 259 free
strings on items. Normalization families (fuzzy table, warn, never silently
mint): BLO/boiled linseed oil (~372), Danish/Dannish oil (~480 incl. typos),
Minwax/Minway, Varathane/Verathane, Rustoleum/Rustoleam; "Poly"/"Polyurethane"
vs "Polycrylic" are *different products* — do not merge.

**Other entity classes here:** `=batch` (WSBATCH, carries its own coat:×28),
`=wood-type`/`=paint-color` (both WSTYPE ids → `substance`-adjacent classes),
`=part` ×3 with **WSITEM ids — NOT 3dparts:Part; mapping that type to the
parts vocabulary would be a category error** (flag in mapping notes).
Lifecycle verbs-as-dated-headers: sanded/drilled/demolded/burned/burnished/
rasped/planed/tapped/crated/cleaned/reincarnated… → see "operation events"
below. Outcomes (nice/peel/crack/blotchy) are prose-only — vocabulary gap.
`tef:content-type: text/org`×26 — content is Org; dogfoods S36CR-18.

## 3DPrintingLog.org — the print-event ontology (`print:*`, log dialect)

Machine-readable spine: **event id = timestamp slug** `YYYY-MM-DDThh:mm-XX`
(XX ∈ {KM,E3,DB,3E-typo}), appearing in heading ∪ `:CUSTOM_ID:` ∪ table
Print-ID columns (372 headings). 493 `:PROPERTIES:` drawers with keys:
`CUSTOM_ID`×577 (**84 drawers carry two CUSTOM_IDs** — event-id + item-id
under one key, disambiguated by value shape), `GCODE_ID`×157 (`p####` +
suffix grammar for gcode variants), `Z_OFFSET`×66, `NOZZLE_TEMP`/`BED_TEMP`
(`230C` no space), `PHOTO_REF`×46 (**already in our gateway-canonical
URL form**), `USING_GLUE` (bool+prose), `RESULT`×11 (success/fail prose),
plus ~20 rare keys. Key-case variants (`:PROPERTIEs:`, `:ENd:`, `:GCODE_Id:`,
`:Z_OFFSET?`) — **our S36CR-016 org harvest already handles exactly these**.
Line numbers in S36CR-016's corpus-warning note belong to an earlier revision.

Entities: **PrintEvent** (slug id; printer ONLY from slug suffix or table col;
spool/settings/outcome mostly prose — extraction targets), **gcode-variant id**
`p2186a8e` = design p2186 + variant letters (joins 3DPrintingData `p####`),
**registry tables** (`printer_1` → KM/E3/DB codes→WSITEM-60xx;
`filament_1/2` spools WSITEM-300xxx; `slicer_config_1` **S####** profiles with
prose-encoded inheritance "S0608 + S0607"; `part_*` maps), maintenance
tagged headings (2025-11+), 90 tables incl. two-tier header rows and 0–5
quality scales (PQ/PHQ/RSQ) whose column semantics live in prose legends.
**`x-git-object:<sha>#<path>` ×1,116+ links** — SCAD design provenance; scheme
already whitelisted in `isAcceptableIri` ✓.

Open: **S#### slicer-profile ids have no WS prefix** — a log-local namespace.
Candidate: mint `tag:nuke24.net,2026-11:...:slicer-profile:S0622`-style ids,
or claim a WS prefix going forward (`WSPROF-`?), or register as profiles
under the project entity. Owner question.

## Parts/Projects/Plants/BinTypes (+secondary files)

See the corpus-synthesis section above (families `workshop:/proj:/hort:/dim:/
id:/ord:/mfg:/obs:`, synonym table, qualifier classification rule). Additional
per-file notes worth keeping:

- Projects.tef has an in-file **ID-registry dialect** (`=available-ids`
  entries with `oid-prefix:`/`reserved-for:`) — that IS the available-ids.org
  mechanism inside a TEF; deserves mapping as `togetl:IdAllocation` or
  deliberately ignored with a note.
- JoeLog.tef (mint terrarium): **entry type IS the event class**
  (`=misting/=watering/=draining/=status` + timestamp value + measured
  headers `temperature: 61.47F`, `humidity: 99.95%`, `vpd`, leaf counts) —
  the cleanest SOSA-shaped data in the corpus; `object:` = about-thing.
- WallMountStandards.tef: bare `content-type:` (no `tef:`) + `notes-type:` —
  alias family for our content-type handling.
- recipe.tef: slug ids (no OIDs) for products/processes/tools → new-id
  question again (`mfg:*` + minting policy).

---

# Consolidated vocabulary proposal (draft — nothing in vocab/ yet)

**Adopt SOSA/SSN wholesale for the observation/qualifier/measurement core.**
Rationale: it is the W3C answer to exactly the owner's reification question;
we already link dcterms/rdf/rdfs/xsd via `vocab/external.tef`; the
`yyyy`-family date qualifiers, the JoeLog measurements, the Z_OFFSET-style
tuning, and StainedItems' events ALL fit `sosa:Observation` +
`sosa:ObservableProperty` + `sosa:hasSimpleResult`/`sosa:resultTime`
(+`phenomenonTime`) shapes. Additions in our namespaces only where SOSA has
no concept:

| family | kind | sample terms | source files |
| --- | --- | --- | --- |
| `sosa:`/`ssn:` (external) | classes+props | Observation, ObservableProperty, FeatureOfInterest, Sensor, Procedure, Result, hasResult, resultTime | Projects, Plants, BinTypes, JoeLog, 3DPrintingLog |
| `finish:` (new, or workshop subfamily) | classes+props | CoatApplication(event), appliedTo, appliedUsing, appliedAt, wipedOffAt, substance(ref→WSTYPE), PartialCoat, Sanding | StainedItems, Parts |
| `substance:`→ probably *skip*: substances ARE `WSTYPE` typed `workshop:MaterialType` | classes | MaterialType, WoodType, PaintColor | StainedItems, BinTypes |
| `workshop:` | classes+props | ItemInstance?, TypeSpec, Batch(collection), Kit, similarTo, owner, brand, color, material, distinguishingCharacteristic, labeled/label, acquired{At,From,Cost} | Parts, Tools, Notebooks |
| `dim:` (or fold into SOSA measurements) | props | height/width/length/depth/volume + listed/advertised/measured/stacked qualifier + context (with-lid) | BinTypes, Parts, Connectors |
| `proj:` | classes+props | Project, Task, subtaskOf, dependsOn, succeeds, result→item, ideated, statusTimeline(→via Observation) | Projects, 3DPData |
| `hort:`/`living:` | classes+props | Species, cutting/cutFrom, planted, replanting, feeding, environmentalChange, endOfLife, microchipNumber | Plants, MushroomJournal, JoeLog |
| `ord:` | classes+props | Order, placedAt, shippedTo, vendorOrderIdentifier(scheme), subOrderOf, productListing, paymentHash | Orders |
| `mfg:` | classes+props | Process, consumes(+qty), produces(+qty), requiresTool | recipe, 3DPrintingLog batch tables |
| `print:` (3dparts subfamily?) | classes+props | PrintEvent(id=ts-slug), ofGcodeVariant, onPrinter, usingSpool, withProfile(S####), zOffset/nozzleTemp/bedTemp(→SOSA meas.), result/verdict | 3DPrintingLog |
| `general:isAbout` (new general term) | prop | log `subject:`/`object:` → subject of a log | BinTypes, Plants, JoeLog, WallMountStandards |

**Qualified-header rule (the keystone parser feature):** parse `key/qual`
once, classify qual ∈ {date-ish, state-ish, entity-ish, param-ish} by
pattern+context, then route: date → Observation{resultTime}; state →
measurement/context property; entity → reified child (Variant/SubOrder);
param → `togetl:designParameter{name,system,value}`. Unclassifiable →
warning + `togetl:asWritten`-style raw retention.

**Warn-first typo registry** (per existing asWritten machinery): WSTYLE,
itwm, voat-application, SBATCH/WITEM/WEITEM id typos, COAT/cloat/uncoat,
satus/statux/statux, satter…, short-descrip* variants, pucheased, protuct,
produict, humdiity, gtidbeam — this corpus needs the asWritten DSL to scale
beyond current 6 rows; consider a per-file "known typo" section or
fuzzy-suggester in MappingTable.

---

# Questions for the owner (batch 1)

1. **SOSA adoption:** import `http://www.w3.org/ns/sosa/` terms into
   `vocab/external.tef` and shape all dated observations/measurements as
   `sosa:Observation` — or mint parallel `togetl:`/`obs:` lookalikes? (Strong
   recommendation: adopt SOSA; it answers the "idiomatic RDF way" question.)
2. **Family naming/width:** `finish:`/`proj:`/`hort:`/`ord:`/`mfg:` as separate
   prefixes, or one `work:` umbrella + classes? (I lean: few prefixes, classes
   carry the distinction; prefixes follow *ontology ownership* not files.)
3. **Non-WSID entities:** slicer profiles `S####`, recipe slugs, `JARSB-`
   jars — mint `tag:nuke24.net,2026-11:` ids, reserve WS prefixes, or
   project-scoped urns? Need one policy.
4. **Legacy `coat:` parse target:** fully convert to coat-application event
   nodes (synthesizing WSEVENT-less ids — mint deterministic slugs?) or emit
   "as-stated" observations with asWritten provenance?
5. **Lifecycle verbs** (sanded/drilled/labeled/cut/burned, bare or dated):
   distinct predicates per verb, or `workshop:operation` + typed operation
   node? (Verb-as-predicate is simpler to query; reification is uniform with
   the event classes.)
6. **Outcome/verdict gap** (print RESULT, stain verdicts, fit quality,
   0–5 scales): define `general:verdict`-style observation shape now, or leave
   prose-only until a structured need appears?
7. **=log and =narration and =event**: unify under one `togetl:Narration` /
   event class? (=log entries have timestamp ids in 3 files; narration exists
   in 3DPData+Plants.)
8. `=available-ids` blocks: model as vocabulary-relevant data or ignore?

---

# Owner rulings 2026-12-02 (round 2)

1. **`work:` umbrella approved** for terms still under discussion; fine-grained
   organization lives in classes, not prefixes. Class local-names are
   PascalCase (`work:CoatApplication`); property local-names keep the existing
   lowerCamelCase convention (`work:appliedTo`).
2. **Canonical standard URIs, no proxies**: `dcterms:`, `foaf:`, `skos:`,
   `sosa:`, `ssn:`, `prov:` (as needed) enter `vocab/external.tef` under their
   published IRIs; the alias table carries ergonomics.
3. **Observation nodes are hash-minted**, not allocated: deterministic
   `tag:nuke24.net,2026-11:togetl:observation:<shortSha256(feature, property,
   time, rawSpan)>` so re-imports are idempotent with zero bookkeeping.
   Author-named events (`=coat-application WSEVENT-300429`) keep their OIDs.
4. **Keywords → `schema:keywords` (final, 2026-12-02).** Round 2's
   `skos:keyword` proposal is void - that term was never in the SKOS
   Recommendation (the 2004 WG rejected the word as ambiguous). Candidate
   `dcterms:subject` is usable (its scope note lists keywords) but its
   center of gravity is aboutness; `schema:keywords` ("used to describe the
   content, such that it can be used in full-text search") matches the
   owner's intent verbatim. Owner ratified the pick. `dcterms:subject`
   stays available for genuine weak-aboutness topics. Log `subject:`/
   `object:` headers (primary aboutness) remain `foaf:isPrimaryTopicOf`.
   (`tags:`/`keywords:`/`tag:` synonym trio canonicalizes + warns on route.)
   (log `subject:`/`object:`) stays `foaf:isPrimaryTopicOf` (or weak
   `dcterms:subject` where "a topic among others" fits better than "primary").

## TODO filed

Findings implemented/tracked as **S36CR-34** (see TODO.org): external-terms
census + `work:` delta + qualified-header→SOSA emission design, awaiting owner
read-through of the SOSA section (§3 of this doc).

---

# Owner rulings 2026-12-02 (round 3)

1. **One URI, two roles (punning) approved.** A measurable property like
   `dim:height` is a single IRI used both as a direct predicate (stable facts)
   and as the object of `sosa:observedProperty` (dated/contextual claims). No
   parallel predicate+individual vocabularies. Precedents: SSN itself calls
   `ssn:Property` "a pun"; Wikidata properties are both predicates in
   statements and entities with their own datatype/constraints. No DL reasoner
   in the pipeline, so RDF's position-free URIs are simply legal.

2. **Input ≠ observation: zOffset case.** Drawer settings like `Z_OFFSET`,
   `NOZZLE_TEMP`, extrusion multiplier are things the author *told the
   printer*, not measured outputs — feature-of-interest gymnastics would be
   forced. Classify as **configuration inputs asserted directly on the print
   event**: `printEvent print:zOffset "-2.42mm"^^togetl:quantity`. This is
   the two-roles rule paying rent immediately: `print:zOffset` as a plain
   predicate on the activity node, no Observation node at all. Rule of thumb
   for the importer: *did I read it off the world?* → Observation;
   *did I tell the machine?* → direct input predicate;
   *did I do it by hand with steps?* → Activity (PROV-flavored).

3. **Mixed entries split into two nodes.** `=misting 2021-07-07T14:55` +
   `humidity: 99.95%` is one entry expressing an **Activity** (misting the
   terrarium) and **Observations** taken around it. Pattern: emit
   `work:MistingActivity` node (time, subject via `foaf:primaryTopicOf`/
   wasAssociatedWith) *plus* `sosa:Observation` nodes for the measurement
   headers, linked by a `togetl:observedDuring` edge. The exporter warns when
   an entry's headers can't be cleanly partitioned activity-input vs
   observation vs prose.

4. **Quantities are compact datatype literals, not reified nodes** (stream
   size is load-bearing). `dim:volume "27 gallon"^^togetl:quantity` is ONE
   line; a value/unit/precision/provenance node chain is 4-6 lines × thousands
   of measurements. The analogy the owner drew: Peano numbers vs writing "15".
   The datatype's literal keeps the as-written string (mixed fractions
   `4+9/16`, hedges `29m?`, `~`); normalization (decimal + UCUM-ish unit code +
   hedge flag) happens in the *loader*, not the stream.
   - Provenance-of-value (listed/measured/advertised) via **sub-properties**:
     `dim:listedHeight rdfs:subPropertyOf dim:height` — keeps "any height"
     queries working and costs no extra triples.
   - Where an Observation node exists anyway (dated qualifiers), unit/procedure
     detail rides on it, not in the literal.
   - External alignment (QUDT/UCUM codes) deferred to loader time.

5. **Identity: explicit IDs win.** Hash-mint `togetl:observation:<hash>` only
   for entities the source doesn't name. Anything with an OID (WS*-), a
   `CUSTOM_ID` slug (`2024-09-28T19:52-KM` → print event identity), or an
   author-given slug uses that: slug ids normalize through the existing
   `tag:nuke24.net,2026-11:togetl:<type>:<encoded-key>` mint (same scheme as
   `document-import:`), so a print event parsed from a headline gets
   `...:togetl:print-event:2024-09-28T19%3A52-KM`-style deterministic IRIs.

6. **Qualified-header parser scope confirmed**: parse best-effort, split by
   qualifier class, defer/route-to-warning what doesn't map cleanly (the
   `suborders/x/y` nested-entity and `result/h-barb` semantic-qualifier cases
   initially warn-and-retain-raw rather than force a model).

## Still pending owner read: SOSA §3 full explanation (activity/observation
## partition above is the practical core of it; PROV-O alignment for doings)

---

# Owner rulings 2026-12-02 (round 4): log-slug entity namespace

1. **`tag:nuke24.net,2026-11:notes:`** (plural - collection, not type) is
   the shared entity space for dated log slugs, common across ProjectNotes
   and beyond (3DPrintingLog.org, JoeLog, journal-style files).
   Form: `notes:<ISO-8601-basic-datetime>-<unique suffix>`, e.g.
   `notes:20261202T2017-hi-there-note`.
   - Date/time part normalized by STRIPPING dashes/colons: exact ISO 8601
     basic format (`CCYYMMDD[Thh[mm[ss]]]`), fixed-width and chronologically
     sortable; first `-` is then an unambiguous separator
     (`^(\d{8}(T\d{2,4,6})?)-(.*)$`). Hour-only `T13` stays (encodes
     precision).
   - Hedges (`2019?`, `ish`) never enter the IRI: normalize to best guess,
     retain as-written string + uncertainty as assertion, warn.
   - Suffix case preserved (IRIs are case-sensitive); importer trims
     trailing junk (`~`, table pipes).
2. **Supersedes round-3 `togetl:print-event:<slug>` sketch.** `notes:`
   promises only "a dated log entry"; the kind (PrintEvent, Observation,
   status update) is `rdf:type`-asserted data - classes not prefixes,
   consistent with round-2 ruling. No percent-encoding needed anywhere in
   these IRIs.
3. **Layering**: notebook file entity = `togetl:source:<Name>`
   (S36CR-026); entry = `notes:<slug>`; link `dcterms:isPartOf`.
4. **Collision policy**: suffix uniqueness remains author discipline; no
   hierarchical namespacing. Loader warns on same-`notes:`-IRI conflicting
   statements (reuses cardinality-conflict machinery).

Reference consulted: http://www.nuke24.net/docs/2014/GitObjectURIScheme.html
(original x-git-object proposal; fed S36CR-40 v2 grammar notes).

## Amendment (round 4b): prints are NOT notes - two spaces, not one

Owner correction 2026-12-02: print-event slugs and log-note slugs share the
date-prefix shape but live in SEPARATE namespaces:

- `tag:nuke24.net,2026-11:notes:<basic-date>-<suffix>`  (log entries; item
  1 above unchanged)
- `tag:nuke24.net,2026-11:prints:<basic-date>-<XX>`     (print events; raw
  form `2024-09-28T19:52-KM`: colon-bearing time, two-capital printer code)

Consequences:

- The `-XX` code is load-bearing twice: uniqueness suffix AND the printer
  reference (3DPrintingLog.org has no PRINTER key, suffix only - corpus finding). The
  importer therefore asserts, beside identity: `work:printer -> <resolved
  machine>`.
- Printer codes want a registry entry per machine (KM/E3/DB/...), same
  pattern as file-host in vocab/sources.tef: unknown code -> warn; printer
  rename/retirement changes the registry, never already-issued print IRIs.
- Namespace selection: CONTEXT first (which document/table the slug came
  from); the raw-slug pattern `^\d{4}-\d\d-\d\dT\d\d:\d\d-[A-Z]{2}$`
  (checked pre-normalization - the colon signal is gone after) validates and
  warns on disagreement, never decides alone.
- Same instant in both spaces stays two entities by design; a note ABOUT a
  print cross-links them explicitly.
- Round-3/4a superseded at the boundary: `togetl:print-event:` never lands;
  prints: owns it.
- Open from Batch-1, untouched by this: S#### slicer profiles and other
  longer-lived ids still need their own space (or OID/hash minting) -
  decided alongside the work: term list in S36CR-34.

---

# Owner rulings 2026-12-02 (round 5)

1. **`prints:` is a printer-log event space, not a "was-a-print happened"
   guarantee.** Some `-XX` slugs record recalibration/maintenance, not
   prints. Namespace selection stays context-first (mostly 3DPrintingLog.org,
   but codes MAY be referenced from other docs - that's fine, context just
   needs the pattern check as validator). Whether an event was an actual
   print is `rdf:type` data (`work:PrintEvent` vs
   `work:MachineMaintenance`/...), exactly per the classes-not-prefixes
   ruling. Space name kept as `prints:`; project-local namespace means a
   rename stays alias-healable if the name ever grates.

2. **Slicer setting ids get four separate spaces** - the same S#### code is
   reused across Slic3r's print, filament, and printer settings, plus
   combined configurations; distinct meanings => distinct IRIs:
   - `tag:nuke24.net,2026-11:3dparts:slic3r:print:S0675`
   - `tag:nuke24.net,2026-11:3dparts:slic3r:filament:S0675`
   - `tag:nuke24.net,2026-11:3dparts:slic3r:printer:S0675`
   - combined: agent's pick => `:combined:` (owner veto'd
     `allthreeatonce`; `bundle:`/`full:` are fallbacks)
   Importer disambiguates by table column/context; genuinely ambiguous
   mention => warn rather than guess a space. The combined setting should
   link its three constituents via `dcterms:hasPart`.
   Explicitly LOW PRIORITY ("we can fix it later") - the date in the tag
   URI makes everything minted now stable under future renames.
   (Naming note: `slic3r:` rather than `slic3rsettings:` assumes the
   product; if non-Slic3r profiles ever land, a generic `slicer:` space with
   product asserted as data would avoid a parallel set. Same "fix later"
   class of decision.)

3. **Owner status on ONTOLOGY-BRAINSTORM.md: "sold on SOSA."** Mid-read of
   the rest; S36CR-34 unblocked for the SOSA portion, remainder of the term
   list pending read-through.

---

# Owner rulings 2026-12-02 (round 6) + distilled decision list

**Round 6:** WS*-id references in prose are hints only; the entry's
DECLARATION (its `=type` + id) is authoritative for class. `WSITEM-4007`
appearing where the declaration says `WSTYPE-4007` is a typo: loader resolves
to the declared class and WARNS on the prefix mismatch.

## Short decision list (the only things still needing owner calls)

D1. ID policy for undated local-slug entities (recipes, JARSB- jars, tools) -
    one pattern `tag:nuke24.net,2026-11:<space>:<kind>:<slug>` with spaces per
    domain (slic3r's 4 spaces already follow it). Recommend: yes; pick the
    space name(s) (`shop:`? `kitchen:`? per-area?).
D2. Legacy coat: strings -> full conversion to CoatApplication event nodes
    (hash-minted ids + raw asWritten retained). Recommend: yes (consistent
    with round-3 activity rule of thumb).
D3. Lifecycle verbs: pun - bare verbs as direct predicates, verbs with
    date/detail as typed operation nodes (same IRI family). Recommend: yes.
D4. Verdicts/outcomes: model as Observations now (observable=work:printVerdict
    etc., result = string enum), defer the controlled vocabularies.
    Recommend: yes.
D5. =log/=narration/=event: one base class (work:JournalEntry) + rdf:type
    refinement per context; dated-slug entries additionally minted into
    notes:/prints:. Recommend: yes.
D6. =available-ids blocks: leave to generic dialect (ignore in mapping),
    note in docs. Recommend: ignore.
D7. Approve the census term list (drafts/term-census.md) so S36CR-34 can
    actually write vocab/external.tef - or amend terms first.
D8. Frontend first move: (a) WebVOWL eyeball of exports, (b) Oxigraph +
    SPARQL page, (c) skip ahead to TS1010 grouped view. Recommend: (b),
    cheap and answers real queries; (a) is zero-work alongside.

---

# Owner rulings 2026-12-02 (round 9): 44848 was a typo - single enterprise 44868

1. **ALL OID arcs share enterprise number 44868** (Earthling Interactive,
   IANA-registered). The 44848 in Namespaces.java (wsitem .260, parts .265)
   was MY transcription of a typo; owner confirmed 2026-12-02. Arcs:
   .260 items, .261 projbase, .262 jars, .265 3dparts.
   Fixed: Namespaces.java constants, Identifiers comments, vocab/domain.tef
   namespace declarations (with historical note).
   Literal `urn:oid:1.3.6.1.4.1.44848.*` in SOURCE DOCS is another
   fix-the-docs item (Projects.tef oid-prefix lines, available-ids.org);
   importer side: Identifiers.fixOidEnterpriseTypo() canonicalizes on
   emit + reports new ImportReport kind oid-enterprise-typo (value defect),
   so output is consistent pre- and post-doc-fix. Tests updated;
   regenerated streams contain zero 44848.
2. **"plog" is the owner's project log on the website, not 3DPrintingLog.**
   My shorthand renamed in all branch docs (3DPrintingLog.org spelled out).

---

# Owner rulings 2026-12-02 (round 10): naming invariant for individual spaces

Carried over from TypeScript habits (`from './thingies.ts'` for instance
modules vs `import Thingy from './thingy.ts'` for the type):

- **Singular namespace segment = vocabulary term space** (`general:`,
  `work:`, `3dparts:`, `togetl:` terms).
- **Plural segment = individual directory** (`notes:`, `prints:`,
  `thingies:`, and renamed: `togetl:sources:`, `togetl:dialects:`,
  `togetl:document-imports:`).
- **Individuals are capitalized**: `togetl:sources:BinTypes`,
  `togetl:dialects:BinTypes` — even though the machine tokens (mapping
  filename, CLI, short header form) stay lowercase `bintypes`.
- Slug-keyed individuals (notes:/prints:/thingies:) keep author case:
  they are source text, not our naming choice.
- Compatibility: old singular `source:` URIs registered as aliases in
  sources.tef; `Dialects.nameForUri` accepts pre-rename dialect URIs.
  Verified: legacy `togetl:file-id: tag:...:togetl:source:BinTypes`
  header canonicalizes to `togetl:sources:BinTypes` on import.

---

# Amendment (round 11): no enforced plural directories

Owner weighed round 10 and rejected the invariant (English pluralization
does not generalize; personal habit is singular table names — "it's the
person table"). Effect:
- togetl: infrastructure dirs reverted to original singular: source:,
  dialect:, document-import:. Zero churn (plural forms existed minutes).
- KEPT: capitalized individual names (dialect:Parts). Lowercase machine
  tokens unchanged. notes:/prints:/thingies: stand as owner-named.
- The invariant is now just: "a directory name is a name, chosen when the
  first member is minted; do not pluralize reflexively."

---

# Amendment (round 12): plural individual directories RESTORED as settled rule

Owner: "could go either way; I just want the namespaces to be consistent" +
the requirement that type-space vs individual-space be distinguishable.
Decision: plural wins because a class name is never plural - the rule is
STRUCTURAL disambiguation, the only mechanism that doesn't rely on case or
segment-count fictions (togetl:tef:Directive is a two-segment TERM, proving
segment count out). Round-11's singular lean reverted; timing was free (no
owner docs carry file-id headers yet, streams regenerable).

Final naming rules:
1. Top-level individual directories: plural lowercase - notes:, prints:,
   thingies:, togetl:sources:, togetl:dialects:, togetl:document-imports:,
   togetl:observations:.
2. Irregular plurals / mass nouns: pick the name deliberately, register in
   vocab; the rule is "plural by default", not "plural must be derivable".
3. Individual NAMES capitalized where WE name them (dialects:Parts,
   sources:BinTypes); author-slug keys verbatim (notes:20261202T2017-...).
4. Sub-key segments (thingies:procedure:without-lid) are internal key
   grammar, exempt from the directory rule.
5. Machine tokens (mappings filename, CLI, short header forms like
   `togetl:file-id: BinTypes`) unaffected - short forms resolve via the
   sources.tef alias registry.
Lint test individual naming pins (1)-(2).

## Slice 2 landed (2026-12-02): qualified-header -> SOSA producer

Per round-3 scope: `key/<date>` mints togetl:observations:<hash> nodes
(feature/property/result/time/procedure as planned); `key/<state-slug>`
routes to thingies:procedure:<slug> usedProcedure individuals; `variant/*`
(sub-entity) deferred to a 2b pass (still reported); notes/DATE-<id> suffixes
recognized as meaningful (kept as asWritten, NOT a defect flag). Owner's
plural-directories rationale confirmed independently (types vs individuals;
RDB tables are not namespaces).

# Registry-table joins (round 15, 2026-12-03): 3DPrintingLog tables -> entries

Owner input (verbatim intent): "Are we processing the slicing/part tables and
the item tables from 3DPrintingLog? Theoretically we should be able to use
those to link a print to the slicing and the part that the slicing was made
from, and also to the items created by the print (if logged) and the part
(so: two different routes to the parts)." Plus the design facts: table names
are there partly so a future parser can take them as structure hints; column
names were chosen vaguely machine-readable for the same reason; stray `.`
cells only force Org column widths and can be stripped for meaning analysis.

Landed design (S36CR-42 phase 2b):
- MappingOrgDialect turns known-shape `#+NAME` tables into synthetic entries
  fed to the same MappingTEFDialect machinery: stacked header rows merge and
  slugify ("GCode"+"number" -> gcode_number), "(unit)"/"." cells are padding,
  the kind's id column becomes the entry value. No column-mapping DSL - the
  semantics live in 3dprintinglog.tsv rows like everything else.
- Kinds: print_N -> `print` (joins heading prints); slicing_N(_part) ->
  `slicing` (subject ${thingiesIri:gcode}); prunt_item_N/item_NNNNNN ->
  `print_item` (subject = wsitem:, bare numbers get the WSITEM- key prefix);
  printer_N -> `printer`; slicer_config_N -> `slicer_config`
  (${thingiesIri:slicer:print}, same space slicerRef emits).
- Two routes to parts, now actually joined:
  A: print ->work:gcodeRef thingies:gcode:x ->work:slicedFromPart part;
  B: item ->prov:wasGeneratedBy print, item ->work:printedFromPart part.
  On the real log: 1215 A-pairs (1105 prints), 927 B-pairs (858 prints),
  624 pairs corroborated by both routes.
- p####x variant gcode ids stage as thingies:gcode: entities (round 15
  supersedes the literal-hold open question); the id shape is open
  ([A-Za-z]+\d+ tail) because the author's scheme includes p2654e4a and
  TGC211b families, not just one-letter suffixes.
- Slug suffixes are machine codes: the printer_N registries bind
  code->WSITEM, closing the "printer-code -> machine registry" open question
  (item gets work:printerCode; linking print events to that item still needs
  an owner-rued predicate).
- Id-column links may disagree with their own anchors
  ([[#WSITEM-201318][2025-03-03T08:15-E3]]): target first, display text
  rescues when it validates and the target does not, always flagged as
  reference-annotation for doc fixing (51 in the real log).

Bug found on the way: the print-slug regex required a two-letter machine
code, so every -E3 heading/table row was silently misclassified (487 E3
prints previously invisible). Print-code shape is [A-Z][A-Z0-9].

Deferred (in TODO): part-placement reification (part+bed-position pairing
lost when both hang flat on the gcode - open question); actualPrintDuration
as read-off values (time-of-reading unknown, not SOSA yet); filament/
print_filament/wsbatch_*_item and material/color registries; slicer_config
composition columns (Print conf etc.) partially mapped.

# Round 16 (2026-12-03): duration is measured; older tables in; orphan fix

Owner rulings: "Actual print duration can be considered a measurement.
Measured by the printer itself and then me subtracting however much time I
estimate that it took to warm up." The usable older tables: item_0 "just
barely" (part -> item derivable, quirks = never normalized), prunt_item_1
("item_1") fine for print/part/item mapping, imprecisely measured dimension
columns ignorable for now (owner may want them someday - kept as
unmapped-field report rows, not silently dropped).

Landed:
- work:actualPrintDuration rows use the observation parser (result=quantity):
  print/item ->work:actualPrintDuration-> togetl:observations:<hash>,
  sosa:hasFeatureOfInterest backlink, quantity result; NO resultTime (the
  reading moment is unrecorded; the value is also owner-corrected for warmup
  - the procedure nuance stays in this file until the owner rules otherwise).
  1549 such observations on the real log.
- Legacy/older table families: item_0 + wsbatch_*_item -> print_item kind
  (Item# id column; Desc->comment, stl/gcode/material/print_started/PD rows);
  print_filament_N -> print-subject rows (bare spool numbers -> wsitem: via
  new bareItemRef parser); prunt_batch_N -> print_batch kind
  (wsbatch: < -prov:wasGeneratedBy- print, work:itemCount);
  *_filament_usage -> slicing rows (config/filamentLength/filamentVolume/
  costUsd on the gcode entity). Real log: 26257 -> 37438 statements.
- togetl:hourDateTime (like togetl:quarter): xsd cannot express
  "2023-05-08T14" honestly - zero-padding to dateTime fabricates minute
  precision. Also fixes a latent lie: Orders `received: <date>T18ish` was
  being typed xsd:dateTime; now hourDateTime with the hedge asWritten.
- CRITICAL BUG FOUND (was about to ship in 2b): ObservationParser never
  emitted the main subject->predicate->observation arc; all 736 Projects
  status observations (and every plants/orders one) floated as orphan
  islands. Fixed; anchored by a test ("subject links to its dated
  observation"); the table-join work is what surfaced it.

Still deferred: material/color/filament registries (substance OIDs?),
20241111_threads2_performance_testing, placement reification.
# Round 17 (2026-12-03): entity-shaped CUSTOM_IDs are not anchors

Owner ruling: "If the custom ID matches the format for a print, an item, a
part, a slicing... we can assume the note is about that thing. Z offset on a
print entry? That's the Z offset of the print." Asked for parts and slicings
too (print/item already suspected done - item actually WASN'T yet: WSITEM
headings were still staging in thingies:anchor:).

Landed:
- Identifiers.idKind(key) recognizes registry ID shapes: WS{ITEM,BATCH,TASK}-N,
  part bases (p|gfm|bt)####, variant gcode ids (shape generalized: bt008a,
  p2186a8c, TGC211b, TGPA550e), and S#### profiles. shortNameToUri gained
  S#### -> thingies:slicer:print:S#### (matching the four-slot grammar and
  what table rows emit) so ALL routes to one profile share one node.
- MappingOrgDialect heading chain is now print-slug -> idKind -> dated-slug
  -> anchor. Recognized ids become entries with the ENTITY as subject
  (item/batch/task/part via ${fullUri}; gcode reuses the `slicing` kind,
  S#### reuses `slicer_config`, so headings and registry tables co-define
  the same IRIs). Types stay blank on purpose: the id shape proves nothing
  beyond identity; other dialects/tables already type what they know.
- On the real log anchors collapse ~50 -> 7, and the 7 survivors are the
  genuinely odd ones: prose slugs, `p1934a-et-al`, `WSITEM-200745+200746`
  (compound), `2025-01-26T00:578-E3` (minute typo), `2025-10-10=nozzle-...`
  (equals sign). All now doc-fix candidates rather than staged entities.
- 7 of 7 part-heading IRIs already exist in 3DPrintingData parts output ->
  cross-document joins with zero danglers (the whole point).
- Drawer keys found under entity headings, mapped: SLICED -> work:slicedAt
  (timestamp), slicer_xy_compensation -> work:xyCompensation, STL_ID ->
  work:printedFromPart (asWritten nudge), PRODUCT_REF -> foaf:page (no new
  -Ref predicate minted; AGENTS rule: reference-ness lives in the value).
  extra_width_at_corners stays UNMAPPED (dimension family, owner deferred).

Open questions for owner (ambiguities this model papers over):
1. Config keys on PART headings would now land on the part directly
   ("typical settings"?). None exist in the file today; if they appear,
   attach, reword as an observation, or route via a notes: entity?
2. Compound ids (`WSITEM-200745+200746`, `p1934a-et-al`): expand to
   per-entity primaryTopic links from a notes: entity, or stay anchors until
   the docs split them?
3. `2023-05-06-p1008a`-style dated slugs: mint foaf:isPrimaryTopicOf from
   the note to the trailing id's entity automatically?
# Round 18 (2026-12-03): printer-instruction settings are print-only

Owner answers to the round-17 questions:
1. "Z_OFFSET on a part makes no sense... 'only emit RDF statements about
   Z_OFFSET when it's on a print' is reasonable" - the dialect bakes in the
   domain knowledge. The temperatures/offsets/speeds/glue/result/preparation/
   planned-time rows moved from entryType * to entryType print ONLY.
   Relational keys (GCODE_ID, ITEM_ID, FILAMENT_ID, SUBJECT_ID, PROJECT_ID,
   PHOTO_REF, STL_ID, PRODUCT_REF) stay wildcards - meaningful on any
   heading (verified: real log puts GCODE_ID on an item heading).
   Suppressed keys fall through to unmapped-field report rows, which keeps
   "never silently drop" intact: the two settings that lived on the
   2025-01-26T00:578-E3 typo-anchor now report as doc-fix items instead of
   emitting onto a staged anchor. Fix the typo -> reclassifies as print ->
   statements come back.
2. Compound CUSTOM_IDs (WSITEM-200745+200746, p1934a-et-al - minted by the
   owner 2026-12-03 during CUSTOM_ID cleanup): the entry is its OWN thing,
   separate from the components. thingies:anchor: staging stands; no
   auto-primaryTopic fan-out.
3. Dated slugs with embedded ids (2023-05-06-p1008a): do NOT read that much
   into the id shape - aboutness links stay EXPLICIT via the TEF-borrowed
   subject notion, org form :SUBJECT_ID: p1008a (already mapped, csvPartRef,
   so p1008a resolves to the gcode entity).
# Round 20 (2026-12-05): blobs vs file entries - identity discipline for manifests

Owner ruling, triggered by generic-manifest emitting `dc:modified` onto
`urn:bitprint:` URNs: "That blob is an abstract thing... The modification
time is about the filesystem file entry, not the blob. In general, we
shouldn't be making statements about blobs that aren't derivable from the
blob itself." (MIME type likewise - only ever a guess about a blob+algorithm
pair, never a blob property.)

Applied to the manifest dialect:
- Metadata pairs now route by TARGET: bz:fileLength is intrinsic to the
  byte sequence -> blob node; dc:modified / ccouch:fileNodeId / unknown
  properties -> entry node only.
- Entry identity requires an ABSOLUTE location URI (file://<root>/<path>
  in the path column names the entry; the reader gained a locationUri
  slot, hash URNs keep blob identity independently).
- Relative paths grant nothing: no unique name exists, so we neither
  mint one silently nor emit half-attributed claims - the line's
  entry-scoped content is dropped with an aggregated
  manifest-entry-unattributed warning ("we shouldn't make un-asked-for
  decisions; ambiguity is a warning/no-op for an ETL tool eating sloppy
  input"). Real OpenSCADRenderings.manifest: 600 warnings (count column),
  0 blob lies, 600 legit fileLength claims.
- The parts-family adapter never touches entry identity (basename +
  content URN only), so it keeps working on relative-path manifests
  exactly as before (552 edges, 488 byte-identical to TEF-derived).

Noted, NOT built:
- Alternative dialect reading every manifest line as a sosa:Observation
  made by the manifest-generation tool - then the observations legitimately
  have their own nodes and the mtime lives on the observation.
- Opt-in flag to hash the parsed document into a synthetic root
  (file://<docHash-derived>/<relpath>) so relative rows become usable -
  explicitly opt-in only.
# Round 21 (2026-12-09): rdfs:comment vs dcterms:description

Owner principle, from asking when to use which: statements that ACCOUNT
FOR THE THING the URI names are `dcterms:description` (pairs with
dcterms:title); `rdfs:comment` stays for text that annotates the NODE or
the statements themselves - and for entries whose content IS the artifact
(=log/=note bodies: the text is the note, not a description of it).

Landed:
- New mapping-table entry note: `content=description` (default comment).
  MappingTEFDialect routes entry body text to dcterms:description (media
  type preserved on the literal) for object/event-shaped entryTypes across
  all tables: parts (part/category/set/standard...), bintypes (type),
  orders (order), staineditems (item/substance/color/...), plants
  (organism/terrarium/...), projects (project/task), 3dprintinglog
  (print, part/item/batch, slicing, printer, slicer_config...). Narration
  and log/note/anchor entries deliberately keep rdfs:comment.
- general:shortDescription ⊂ dcterms:description (subproperty-of: header
  in domain.tef), with parent=dcterms:description dual-emission on the
  parts/namespaces short-description rows - "descriptions that are
  intentionally shortish so they can serve as descriptive names, while not
  quite being titles" (owner).
- printer-table `description` column -> dcterms:description (it describes
  the machine; that was a round-15 "obvious case" miss).
- Kept as rdfs:comment (valid metadata-about-the-graph uses): pipeline
  conflict annotations in MappingTEFDialect, generic-harvest prose is
  unaffected (it uses togetl:tef:/org: structural terms, not comment).

Note: dcterms:alternative rows (other dialects' short-description) untouched
by this round - they read as "alternate name", a different (if arguable)
claim; revisit if the owner wants uniformity.
# Round 22 (2026-12-09): log entries link their text (sioc:content)

Owner refinement of round 21: don't treat a log entry's body as a comment
ON the entry - the entry is its own entity (a connector of fields + text),
so the body gets a dedicated predicate; content-hashing text identities
would conflate two entries that happen to share "Hello, world!", and even
literal-valued comments wrongly say "this prose annotates this node" where
the author meant "this is the body of this record". Borrowed: SIOC's
sioc:content ("the content of the encoded message or body" of a post-like
resource, W3C Member Submission 2011) - a log entry is a post. Its range
is untyped, so upgrading a body to a real text ENTITY node
(cnt:ContentAsText-style, if per-occurrence text metadata is ever wanted)
is a value change, not a rename.

content= note now takes any predicate (alias CURIEs, like parent=):
- object-shaped entries: content=description (dcterms:description)
- log-ish entries (=log/=note/task-at-notes/narration/org note+anchor):
  content=sioc:content
- default rdfs:comment reserved for actual node annotations: the print
  tables' `Note` column (a remark riding the row), conflict remarks, and
  the namespaces vocab dump (term documentation - rdfs:comment's classic
  home, 31 rows).

The entry-as-connector model keeps identically-worded entries distinct:
subjects are minted from slugs/IDs, never from body text.
# Round 23 (2026-12-09): literals are by-reference too - the wrapper stack

Owner mental model behind round 22 (worth keeping as design rationale):

`text = "Hello, world!"` and
`text = urn:bitprint:SQ5HALIG6NCZTLXB7DNI56PXFFQDDVUZ.276TET7NAXG7FVCDQWOENOX4VABJSZ4GBV7QATQ`
are nearly the SAME statement - inline bytes vs the same bytes by
reference. Format annotations ride along either way: literals get the
sanctioned datatype slot; a hash reference gets one via a transform
(`urn:bitprint:...` + a datatype URI = "these bytes, read as this format" -
the owner's sketch syntax appends `|` + URI). The resolution of the
resulting layering ambiguity, in the owner's words: "technically, the text
isn't the blob itself, but an implicit wrapper object that annotates it,
but that wrapper pretends to be the content if asked for bytes so consumers
don't have to know the difference." Or: `{value: {value: {value: ...}}}`
all the way down, spelled out only until annotations run out (avoiding
infinite recursion). This is RDF's own literal anatomy (lexical form +
datatype/lang = value + wrapper) generalized to by-reference values.

(Editor's note: the `|` + datatype URI syntax usually means
'resource as interpreted by the indicated lexical-to-value mapping(s)',
which can completely change the meaning of the resource.
e.g. `data:,12345|xs:decimal` references a number -- it is no longer a byte blob at all!
In contrast, the suggested-but-not-named format-annotating datatype
doesn't convert the resource to its left into something completely different,
but just tags it with format metadata.)

Consequences we already satisfy:
- Log entries vs body text: a book is not its content (FRBR-ish;
  dcterms-family intuition). Entries are slug-minted connectors pointing
  at their text via sioc:content - literal-valued today, upgradeable to a
  wrapper/entity node later because sioc:content's range is untyped.
- Places the wrapper idea ALREADY lives in TOGETL:
  * `data:` URIs - inline bytes spelled as URIs (manifest reader's
    inlineUri slot is exactly a value-by-reference-as-reference);
  * gateway URLs `http://<host>.nuke24.net/uri-res/raw/<urn>/<name>` -
    ContentCouch's canonical "wrapper that pretends to be content if asked
    for bytes";
  * `Literal.of(value, togetl:quantity)` / `data:text/org,...` -
    annotation-tower literals already two layers deep;
  * blank-node file refs (filename + type annotations) for the
    not-yet-canonicalized wrapper objects.

Two open ideas, NOT built, kept apart by the editor's distinction above:

- CONVERTIVE (`|` = apply a lexical-to-value mapping; the referent
  CHANGES): a TOGETLTSV object form `<urn>|<datatype-iri>` generalizes RDF
  literals to by-reference lexical forms - `data:,12345|xs:decimal` and
  `urn:bitprint:...|xs:decimal` both denote NUMBERS, and many notations
  for one value collapse to the same referent (exactly RDF's `^^`
  semantics, with the lexical part moved to whatever the URI names).
  This is what the `|` convention means; anything else must not reuse it.
- ANNOTATIVE (the referent STAYS the resource; the tag says how to
  render/read it): still unnamed in our syntax. Candidates when a
  consumer shows up: a different operator (`<urn>~text/html`), or wrapper
  nodes (`[ a manifest:Entry ; mediaType text/html ; about <urn> ]`) -
  the gateway-URL scheme is this idea implemented with infrastructure
  instead of syntax (the filename's suffix IS the annotation).
  "Same bytes, read differently" belongs HERE, not under `|`.

  (Clarification vs RDF: TOGETLTSV literals have TWO type slots - the
  media type embedded in data:<contentType>,value and the datatype
  appended as |<datatype> - and they mean exactly the editor's two
  readings: annotative (how to render these chars) and convertive (which
  abstract value the chars lexically denote). Plain RDF has only the
  datatype slot, so media-typed text literals are NOT representable as
  ordinary RDF literals without degrading them to plain strings; the
  current use of text/org values in rdfs:comment/dcterms:description
  objects only round-trips fully through TOGETLTSV, not through, say,
  Turtle export. If the convertive form is ever formalized further, the
  annotative slot should stay distinct rather than absorb into datatypes.)
# Round 24 (2026-12-09): layered identity and casting - where claims may live

Owner completes the wrapper model (generalizing rounds 20 and 23):

- `data:text/html,abc123` and `data:text/plain,abc123` are TWO DISTINCT
  RESOURCES - a wrapper's annotations are part of its identity. They are,
  however, CASTABLY EQUAL: strip ("unsheathe") every metadata layer and
  both cast to the same raw byte blob - a third resource, content-
  identified (urn:bitprint), which is where the round-20 rule comes from:
  a bare blob has, by definition, only the properties derivable from the
  bytes it is. Casting is a convenience operation, not usually spelled
  out; where it ever needs spelling out, the link is computable from URI
  structure (gateway URL -> embedded urn) or could get an explicit
  `togetl`-namespace "bytes" edge later.
- Generalized derivability, per layer: a claim belongs on the most
  specific layer that DETERMINES it.
  * blob layer: hash, length (bz:fileLength) - functions of the bytes;
  * gateway-URL layer: filename, serving media type - functions of the
    URL itself (that's why uri-res/raw/<urn>/<name> is the right home for
    "what the web server would tell you" annotations);
  * filesystem-entry layer (round 20): mtime, inode - functions of the
    entry (path+root), never of the blob;
  * record layer: "this entry's body reads as text/html" - ours.
- RETROACTIVE JUSTIFICATION found: the fileRef parser's long-standing
  "canonical file URL does not duplicate general:filename / rdf:type
  togetl:File" rule (pinned by tests since round 20's stream) is exactly
  this principle - those facts are derivable from the gateway URL's own
  structure, so re-asserting them on it was always redundant, not merely
  tidy. Blank-node file refs get the claims precisely when the wrapper is
  NOT expressible as a canonical URL.
- Consequence for future metadata placement questions: when wondering
  "where does predicate P go?", ask which layer's identity P is a
  function of; if none determines it, P needs a new wrapper layer (or is
  an observation - see round 22's noted alternative dialect).
# Round 25 (2026-12-09): derivability is a guideline, not a suicide pact

Owner checks round 24's "if no layer determines it, P needs a new wrapper
layer (or is an observation)" against taking it seriously for everything:
a `dc:description` of `data:text/plain,Hello%20world!` ("It's a string
that says hello to the world") is a perfectly reasonable statement, yet
nothing about that resource DETERMINES it. Follow the rule to its logical
end and project descriptions become illegal too - all authorial claims
about all things would be forced into Observation reification.

Restated scope of the derivability guideline:
- STRICT for fully-determinate resources: content-addressed blobs (their
  identity IS their bytes - a non-derivable claim on the bare URN isn't
  just under-sourced, it's about the wrong subject, since any two claims
  conflict through the shared blob), typed values, and canonical wrapper
  URIs (their embedded structure determines filename/host).
- LOOSE for open-identity resources: real-world objects and abstract
  concepts - parts, projects, printers, people. These resources'
  identities are narrative, not computational; descriptive predicates
  CONSTITUTE them rather than violate them. A project without a
  dcterms:description isn't protected, it's empty.
- WHEN IN DOUBT, Observations: sosa reification is always available and
  always correct (the observation node is determined by its own event
  identity - round 22's noted dialect being the systematic version). Use
  it when the sourcing/contingency of a claim matters (dated status,
  measurements, disagreements); don't use it as a tax on ordinary
  description.

Litmus kept from rounds 20-24: the rule's original violation - mtime on
urn:bitprint: - fails even the LOOSE test, because the URN's identity is
closed: two manifest lines would assert conflicting mtimes on ONE subject
with no way to distinguish them. Where contradiction is impossible to
localize, plain description is fine; where a single closed identity would
have to contradict itself, move up a layer or reify.
# Round 27 (2026-12-10): parent= dual-emission retired

Owner: "are we outputting both dcterms:description and
general:shortDescription for short-descriptions? ... stop duplicating
statements to less-specific predicates, I never liked that feature much."
Correct on both counts - the round-26 parent= wiring (and its older
cousins across bintypes/orders/projects/plants/staineditems: identifiers,
depictions, isPartOf, seeAlso, volumes, dimensions - 58 rows) made every
dual value appear twice per stream.

Removed entirely:
- parent= parsing/validation (MappingTable), FieldRule.parent, the
  dual-emit block in MappingTEFDialect.
- All parent= notes from the tables; their header comments now point at
  the schema-level replacement.

Semantics preserved where they belong: domain.tef gained 16 new
subproperty-of: headers (orderId/confirmationNumber/trackingNumber/... ->
dcterms:identifier, memberOf/suborderOf/subtaskOf -> dcterms:isPartOf,
relatedTo -> general:seeAlso) alongside the 8 it already had, so the
sub-property relation travels in OWL export and reasoner-equipped
consumers only - "all identifiers" is no longer a one-pattern query
without them, which is the honest cost, accepted.

Versions: VOCAB_VERSION 0.3 -> 0.4 (this changes interpretation
cross-parser, exactly what the slot exists for), VERSION/pom
0.3.3-SNAPSHOT -> 0.4.0-SNAPSHOT. Out streams regenerated: import IDs
rotated, dual statements gone (namespaces stream: zero
dcterms:description beside general:shortDescription).

# Round 30 (2026-12-10): status decorations parse into claim structure

Owner ruling (with the event-framework round 29 fresh): `status: done
(comment)` and `status: done ; comment` paren/semicolon forms are
"pretty much equivalent"; `status: done (2026-01-01)` means the status
changed then and MUST equal `status/2026-01-01: done`; dates given both
ways -> accept both + warn; comments hang off the observation ("the
status change itself"), not the project. Corpus census: 74 of 105 bare
status lines in Projects.tef carry decorations - the values were
literally containing their own prose ("work:status data:,cancelled
(2023-09-22) (got a smaller printer...)"), worse than reported.

- Shared splitAsides util in ValueParsers: extracts ALL parenthesized
  groups (any position, split internally on ';') plus trailing
  semicolon segments; parts classified date/hedge/comment.
- ObservationParser rebuilt: bare undecorated result=plain rows keep
  the direct-claim path (round 2 preserved); anything decorated becomes
  an observation whose identity seeds on the CORE value and the
  effective qualifier (key slash, else first date aside) - so the two
  date spellings collapse to one node by construction; comments emit as
  rdfs:comment (round-22's annotation predicate) on the record node;
  hedges keep asWritten; aside-date-conflict report kind added.
- Deliberate deviation from the pre-existing referenceValue()
  convention there: for claim values, the ` ; tail` is INFORMATION
  (comment), not the legacy silent drop the ref-parsers do.
- projects.tsv bare status row moved plain->observation/result=plain;
  ideated fixed-result path now keeps its aside as a comment too.
- Real Projects.tef: 68 structured comments, 0 decorated-value leaks;
  version bumps VOCAB 0.4->0.5 (identity seeds changed for values with
  asides -> import IDs rotate), 0.5.0-SNAPSHOT tool version.

# Round 33 (2026-12-10): file-local slugs, readable - the hash idea withdrawn

Round 32's hash(sourceFileIri + slug) proposal (same day; also note its
TODO.org edits never actually landed - python wrote ONTOLOGY.md twice)
is superseded by the owner's revision: "Generate a UUID :-P" was the
JAB; the substance is that opaque mints surprise consumers. Undated
slugs are FILE-LOCAL, exactly like URI fragments:
`tasks.tef#Make_Nice_Sawtooth_Synth` points at the source of
`MusicTasks:Make_Nice_Sawtooth_Synth`, so staging names become
`<kind>:<SourceName>:<slug>` (thingies:anchor:3DPrintingLog:
qtip-holder). Requirements hash satisfied - cross-file same-name
things no longer merge - while staying human-derivable and
self-locating: the file segment IS the fix-it-here sign. Dated slugs
were already globally unique by construction; unchanged.

Consequence recorded in S36CR-42: current thingies:anchor:<slug>
predates this and does merge across documents; migration rotates
IRIs (VOCAB_VERSION candidate), to be timed with S36CR-52/54.

# Round 34 (2026-12-10): anchors mint source-scoped

Round 33's consequence implemented: `${anchorIri}` now produces
`thingies:anchor:<SourceName>:<slug>` (source-file entity's final URI
segment; document-hash fallback when there's no source-file identity,
e.g. stdin). VOCAB_VERSION 0.5 -> 0.6 for the IRI rotation; VERSION
0.6.1-SNAPSHOT. No committed-stream fallout: only 3DPrintingLog.org
anchors exist today, and out/ carries just parts/manifests/namespaces
streams - the plog harvest regenerates with the new shape (14 lines
observed on the real file).

# Round 35 (2026-12-13): TOGProjectOrg - the unified Org dialect

Owner rulings for ingesting the task/planning org files (2026W50-plan.org
and family):

- ONE dialect for all Org files: `dialects:TOGProjectOrg`. "Write
  anything anywhere" and get uniform interpretation; per-file dialects
  stay a TEF-era artifact (older corpora accumulated divergent
  conventions). `dialects:3DPrintingLog` remains as an ALIAS - that file
  does carry extraction candidates (the registry-table rules especially)
  that may become their own dialect someday.
- Flat mapping: no synthetic-header vocabulary. Table fields name domain
  concepts; the engine sources each from whichever Org construct carries
  it - heading keyword, drawer property, planning cookie, tags, body.
  E.g. `status` comes from COULDDO/DONE keywords AND any :STATUS:
  property, same row, one predicate.
- Status is ALWAYS an observation in org dialects, even undated:
  week/month/day-scoped files (plans) give their entries a resultTime
  parsed from the title (2026-W50-style; ISO-week datatype pending,
  sibling of togetl:quarter); files without time context
  (3DPrintingLog.org) yield time-less observations read as "current" -
  possibly contradicted by other entries, an acknowledged separate
  problem. Consistent shape > fewer nodes. (Open tension: TEF bare
  `status:` is still a direct claim from round 2; cross-format
  unification may follow later.)
- Identity rules for entries: CUSTOM_ID M4909T-N -> the .257 entity
  (ruling stands, implementation pending S36CR-53); no id -> file-local
  staging slugs (rounds 33/34); the entry is an entity, only its
  claims get observation nodes.
- `:ABOUT_PROJECT_ID:` aliases foaf:primaryTopic directly (not a
  sub-property) - joins SUBJECT_ID's existing mapping; source header
  names stay lexically distinct (ABOUT_PROJECT_ID vs PROJECT_ID ->
  work:forProject vs SUBJECT_ID) so grepping org files can still tell
  the flavors apart. Owner may migrate older :PROJECT_ID:-style keys to
  ABOUT_PROJECT_ID in the sources.
- `:COMMENT:` -> rdfs:comment, consciously chosen default; when the
  owner means something else, he'll name the property differently
  rather than the parser guessing context.
- Files must be identifiable: a #+TOGETL-FILE-ID:/SOURCE-DIALECT: header
  or a parseable title pattern; neither -> error (per-file refusal,
  nonzero exit; don't silently misdate/misname a corpus).

DAILY-state semantics deferred to the "ingest lists, make them
actionable" sub-project, tracked upstream as M4909T-281.

# Round 36 (2026-12-13): aboutness vs participation - do not conflate the keys

Owner clarification atop round 35: 3DPrintingLog's baked-in
`:PROJECT_ID: -> work:forProject` carries a connotation the plan files
never intended - "this print was PART OF / served that project" is
participation of an activity. `:ABOUT_PROJECT_ID:` (W50/Agendabot
convention) means "this record is ABOUT that project" - pure aboutness,
hence foaf:primaryTopic like :SUBJECT_ID:. Same-looking relationship,
different graphs:

- primaryTopic/ABOUT_PROJECT_ID/SUBJECT_ID -> foaf:primaryTopic
  (documentation aboutness)
- PROJECT_ID -> work:forProject (activity serves/participates-in)
- SUBTASK_OF -> work:subtaskOf (task-tree membership)

Keeping the three source keys lexically distinct preserves all three
meanings without inventing predicates now; collapsing them would have
quietly turned "idea about a project" into "work done for a project"
whenever a bot annotates an idea dump.

# Round 37 (2026-12-13): two names per dialect, not three

S36CR-51 executed: machine names ARE the URI last-bit. mappings/*.tsv
git-mv'd to PascalCase (Parts.tsv, StainedItems.tsv, 3DPrintingLog.tsv,
...), Dialects constants hold PascalCase, the INDIVIDUALS mapping table
is deleted (uri() is now just mint("dialects", name)), nameForUri is a
last-bit lookup, and CLI --dialect accepts the same casing as headers.
GenericTEFDialect.NAME "generic" -> "Generic" - note one value shift:
imports under the default dialect now record togetl:dialect as
dialects:Generic (was lowercase); no committed stream used it.
README/Makefile updated; report entryType literals moved to NAME
constants so renames can't fork them again.

# Round 38 (2026-12-13): TOGProjectOrg lands

Round 35/36 design implemented:
- `mappings/TOGProjectOrg.tsv` (git mv from 3DPrintingLog.tsv); Dialects
  keeps `3DPrintingLog` as an alias resolving to the same table - file
  headers in the wild are untouched.
- Engine (MappingOrgDialect) sources heading state words and tags flatly:
  `status` (qualified by the document's scope date) and `tags` arrive as
  fields with no intermediate framing; `bare=observe` row note forces
  even undecorated statuses to observations (time-less = "current").
- Document scope: ISO week > full date > month, searched in #+TITLE then
  the filename; new `togetl:week` datatype (2026W50) beside quarter.
- Identifiability error: no #+TOGETL-* keyword AND no readable date ->
  the file is refused ("unidentifiable org document"), per round 35.
- M4909T-<n> -> urn:oid:1.3.6.1.4.1.44868.257.<n> (literal prefix only)
  in shortNameToUri/idKind; alias m4909t: registered. S36CR-53's
  identity half done; corpus probe still open.
- Headings without CUSTOM_ID but carrying a keyword or drawer get
  file-local anchor entities from their titles; pure section headings
  stay skipped and reported.
- Dialects.resolve now accepts every family's short name (was TEF-only).
- VOCAB_VERSION 0.6 -> 0.7 (plog output changes: 29127 -> 29275 lines
  from keyword statuses, idea anchors, tags; aliases unchanged in output
  URIs). Real 2026W50-plan.org: 110 lines, 8 week-scoped status
  observations, 7 file-local anchors, m4909t:280 joins .257, 2 section
  headings reported. 86 tests green incl. file/memory.

# Round 39 (2026-12-13): import -> source-file entity direct (S36CR-56 phase 1)

Owner: add a predicate linking DocumentImport straight to the document
entity; considered reusing togetl:sourceDocument (entity-vs-blob being
"self-evident from the URI" - and yes, multi-object properties are
semantically legal, so no RDF violation). Pushed back gently on the
predicate choice: sourceDocument would then mean "the bytes" in one
statement and "the work" in another, distinguishable only by inspecting
the object's URI. Reused togetl:sourceFile instead - it already means
"stable source-file entity", the subject class just grows Document ->
Document|DocumentImport, and phase 2 (retire the blob node; recorded
in TODO) removes edges without changing any predicate's meaning.
Both chains present meanwhile = backward compatible by design.
Incidental discovery while testing this: TOGETLTSV *statement* streams
are space-separated columns (the writer literally writes ' '); only
report files are tab-separated. Tests must not assume \t in streams.
