# Existing-terms census (S36CR-34 draft) — what we borrow vs. what stays `work:`

Goal: minimum self-minted vocabulary. Canonical URIs; entries go to
`vocab/external.tef` when adopted (NOT yet — pending owner §3 read).

## Borrow (do not mint our own)

| corpus concept | standard term | note |
|---|---|---|
| log `subject:` / `object:` (5 files) | `foaf:isPrimaryTopicOf` ⇄ `foaf:primaryTopic` | aboutness; NOT dcterms:subject |
| `created:`, `date:`, dated headers | `dcterms:created` / `dcterms:modified` / `dcterms:date` | values xsd:date/dateTime, hedge → Observation |
| upc, model-number, \*-order-id, microchip-number, zigbee-id, sterilite-product-id | `dcterms:identifier` + scheme children (`work:upc rdfs:subPropertyOf dcterms:identifier`) | one parent predicate, scheme taxonomy via subPropertyOf |
| `obsoleted-by`, `replaces` | `dcterms:replaces` / `dcterms:isReplacedBy` | retire/alias `general:obsoletedBy` |
| `member-of` (classification: →category, →type) | `skos:broader` / `skos:narrower` | split from current conflated isMemberOf |
| containment/composition (kit→tool, order→suborder, set→members) | `dcterms:hasPart` / `dcterms:isPartOf` | same split |
| `tags:` / `keywords:` / `tag:` | `schema:keywords` | retrieval strings, per owner ruling round 2; skos:keyword proposal VOID (term not in SKOS Recommendation - caught 2026-12-02 while writing vocab) |
| `image-ref`/`photo-ref`/depictions | `foaf:depiction` (+ `dcterms:format` if needed) | vs general:image/photo — decide during mapping |
| dated claims, measurements, observations | `sosa:Observation`, `sosa:observedProperty`, `sosa:hasFeatureOfInterest`, `sosa:hasSimpleResult`, `sosa:resultTime`, `sosa:phenomenonTime`, `sosa:usedProcedure`, `sosa:Procedure`, `sosa:Sensor`, `sosa:ObservableProperty` | THE core; §3 pending read |
| deliberate doings (coat-application, print, misting, plant ops) | `prov:Activity`, `prov:used`, `prov:wasGeneratedBy`, `prov:atTime`, `prov:wasAssociatedWith` | inputs/outputs of doings |
| content type (statement form, when needed) | `dcterms:format` | data-URI media slot stays primary (S36CR-18) |
| `alias:` values | `skos:closeMatch`/`skos:exactMatch`? | evaluate for SourceRegistry vs current header-only aliases |

## Keep self-minted (`work:`/`general:`/`3dparts:`/`togetl:`)

- `work:` (PascalCase classes): CoatApplication (⊂ prov:Activity),
  MistingActivity, PrintEvent?, Kit, ItemInstance-vs-TypeSpec classes,
  SubOrder, Variant, IdAllocation…
- `work:` properties: appliedTo, appliedUsing, appliedAt, wipedOffAt,
  substance(ref), sanded/drilled/labeled… (or Observation-of-property form;
  see verbs-vs-events open question), acquiresFrom, listedVia;
  configuration-input props: print:zOffset-style (direct predicates on
  activities, owner ruling round 3 item 2)
- `dim:` observables: height/width/length/volume (+ listed/measured/
  advertised subProperty variants) — usable as predicate AND
  sosa:observedProperty object (same URI, two roles)
- `togetl:quantity` datatype (compact string: value+unit+as-written; loader
  normalizes; NOT reified nodes — stream-size ruling)
- `togetl:observation:<hash>` / entity-slug minting (only when source has no ID)
- `general:` bridge phase: `general:title rdfs:subPropertyOf dcterms:title`
  (etc.) declared, flip mappings later (domain.tef's stated plan)

## Explicitly NOT (yet)

- QUDT/OM unit graphs (unit codes in loader only)
- Full SSN axioms/system capabilities modules (SOSA core terms only)
- SHACL shapes (maybe later as validation, would live in code)
