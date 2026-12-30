# Agent devlog

Notes to self about implementation progress.
Kept out of README.md, which describes the tool and its spec.

## Environment

- 2026-11-21: Deno was not installed. Installed Deno 2.9.8 into the home directory
  (`~/.deno/bin/deno`) with the official `https://deno.land/install.sh`, after reading the script.
  The installer only prompts for shell setup in an interactive terminal,
  so PATH was not modified. Use `~/.deno/bin/deno` or add that directory to PATH.
- Deno agent skills (`dx skills add denoland/skills --skill deno`): skipped.
  `dx` is not shipped with this Deno build, and `deno x` would run unvetted npm code, so I did not use it.
- `./stlmod` uses the shebang `#!/usr/bin/env -S deno run --allow-read --allow-write --allow-net`, so `deno` must be
  on PATH. Without that, it fails with "env: 'deno': No such file or directory".
- Tasks: `deno task test`, `deno task check`, `deno task fmt`.
  Use `deno task fmt`, not plain `deno fmt`: plain `deno fmt` removes blank-line indentation,
  and `deno task fmt` restores it with `tools/fix-blank-lines.ts`.
  Plain `deno fmt` also once rewrapped AGENTS.md (which must stay verbatim) and README.md.
  `deno.json` excludes `*.md` from formatting, so that should not happen again.
- Unit tests exist: `src/*_test.ts` and `tools/*_test.ts`, 94 tests as of the OBJ entry.
  The tests describe the architecture before 2026-11-21; see Known divergences.

## Decisions (2026-11-21)

### General

- AGENTS.md: verbatim copies of the Worktrees, IDs for TODO items, and Commit attribution sections from S0036.
  The other sections are project-specific. CONTRIBUTING.md holds the copied design and documentation
  principles, plus the code style rules.
- Code style: tabs, LF, blank lines indented to the depth of the line before them.
  `tools/fix-blank-lines.ts` does that after `deno fmt`. It does not handle blank lines
  inside multi-line template strings, and there are none in this codebase.
- Operation syntax is parsed by splitting on the first `::` (default value, literal),
  then on `;` (named params, percent-decoded), then on `/` (name and modifiers).
  A default value may contain `;`, because the delimiter split happens first; a named-parameter
  value may contain single colons but must percent-encode `::`.
  (The delimiter changed from `:` to `::` on 2026-12-06; see below.)
- Operations declare their accepted named parameters and default parameter, so unknown names are errors.
- All operation arguments are parsed and checked before any runs, so a bad argument late on the
  command line cannot leave partial side effects.
- Terminology: an *operator* is the function that static parameters are passed to in order to create an
  *operation*; an operation is what runs against the stack. One operator may produce operations with different
  stack shapes, depending on its parameters. Parameters cannot refer to stack values, so stack effects are
  statically analyzable. There is no `foo:${stack-value}`-style syntax for operator parameters.
- *Type* is what TypeScript can infer from a value in isolation (`classRef`); *role* is what a context expects
  of that value. Meaning comes from type plus role. `role:Foo` and `type:Foo` are related but separate concepts.
  Role applies to the place, type to the actual data structure. (In a language with ADTs, a role would be an ADT
  whose variants are the types that can fill it.) Prefer one type per type/role combination unless a type is
  genuinely valid in several roles.
- Naming: "3D" goes right after the word it qualifies, e.g. `Object3D`, `Polyhedron3DData`, and `UnionObject3D`. Type names put "how it is represented" before "what it represents".
- `crash` throws. The top level catches the error, writes it to stderr, and exits with status 1.
  It prints only the message, not a stack trace, to match the other errors.
- Winding: a polygon's interior is on the left of each directed edge, so outer boundaries run counter-clockwise
  and hole boundaries clockwise viewed from outside. This matches STL and OBJ, so neither needs reversal.
  OpenSCAD's `polyhedron` defines faces clockwise viewed from outside, the opposite convention, so importing or
  exporting OpenSCAD polyhedrons requires reversing each face's vertex order.
  README's Winding Order section records this. Code that depends on the convention is marked
  `// IMPLIED WINDING ORDER APPLIES HERE`; find them with `grep -rn "IMPLIED WINDING ORDER" .`.
- `load/stl` without a binary/text modifier detects the format from the content: a file is binary if its size
  matches the triangle count in its header, otherwise ASCII.
- `store/stl` without a modifier writes ASCII.
- Facet normals are ignored on load and recomputed on store from the winding order.
- Resources: `openResource(name)` returns a `Resource` with `read()` and `write()`. Stdin/stdout, plain paths,
  `file:`, `http:`, and `https:` are supported; storing to an HTTP(S) URL is an error. Other URI schemes error.
- `validate` peeks: it checks the object on top of the stack and leaves it there.
  "Manifold" is the simplified definition from the user: each polygon's edges form closed boundaries (no branching
  or dangling ends), and every line is used by exactly two polygon edges in opposite directions.
- Leftover stack values at the end of a run are silently discarded.
- `tools/fix-blank-lines.ts` is run by `deno task fmt`. Its tests are in `tools/fix-blank-lines_test.ts`.
- `src/cli_test.ts` runs `stlmod` as a subprocess. It needs `--allow-run`, which is in the test task.
- Wavefront `.mod` binary support is out of scope until needed; `obj/bin` remains unsupported.

### Architecture

- `Object3D` is the role of anything on the stack that represents one 3D object.
  In TypeScript the role is written `type Object3D = Polyhedron3D | UnionObject3D;` (user's decision).
  The alias lists the types that currently play the role, and it is what makes `UnionObject3D`'s member list describable (`Object3D[]`).
  Adding a new implementation means editing the alias, as with any closed union.
  - `Polyhedron3D`: a reference to one polyhedron within a `Polyhedron3DData`.
  - `UnionObject3D`: a union of a list of `Object3D`s, whatever their representation.
    Several polyhedrons together are a `UnionObject3D` of `Polyhedron3D`s.
    It is abstract: whether the interpreter can handle a given member is a separate question.
- `Polyhedron3DData` holds the geometry that these refer to: vertexes, lines, polygons, and polyhedrons.
  It has no polyhedron groups and no names. A polyhedron group is a `UnionObject3D` of `Polyhedron3D`s.
- `Polyhedron3DData` and the objects that refer to it are effectively immutable. An operation that changes geometry
  makes a new `Polyhedron3DData` by copying the old lists and appending to the copies. The old data is the base, so
  unchanged parts are referenced rather than rewritten. Structural sharing (e.g. a persistent tree list) is deferred.
  - Idea: A list type that is simply a reference to a shared, append-only array, and a length,
    may be a suitable 'effectively immutable even while the backing list is shared' data structure!
- `simplify` and `validate` accept any polyhedron-based `Object3D`: one whose leaves are all `Polyhedron3D`s,
  however they are nested in `UnionObject3D`s (user's decision). The leaves are treated as one set, so nested unions
  do not separate them. Polyhedrons from anywhere in the object may be merged.
  Passes: merge polyhedrons sharing an oppositely oriented polygon; merge coplanar loops sharing an edge; split loops
  that use a line twice into outer and hole loops; remove vertexes with exactly two collinear neighbours; rebuild.
  The output's new data includes the whole old data as its base. `simplify` does not prune; `prune` is a separate
  operation.
- `prune` writes a new `Polyhedron3DData` containing only what the object refers to, unless the data is already pruned.
  `prune` works on the whole object, however its unions are nested.
- `validate` checks the leaves together, as one set, however they are nested.
- OBJ: `load/obj` produces one `UnionObject3D` of `Polyhedron3D`s, one per `o` section, plus one for
  faces before the first `o`. Object names are not kept, since names only matter once there are dictionaries.
- OBJ: `store/obj` writes each polyhedron as an unnamed object (a bare `o` line).
  STL: `store/stl` writes one polyhedron. It rejects a union even with `autofix`, since the
  members may overlap and flattening them may not produce one valid solid.
- Storing a collection is not part of this work (see Punted).
- `obj/bin` remains unsupported; free-form curves/surfaces, `l`, and `p` in OBJ are errors.
- Coplanar merging: `mergeAcross` takes the longest run of consecutive shared lines (reverse-traversed) and drops only that run.
  Other shared runs stay. `splitSharedLines` then removes each line used twice in opposite directions and splits the
  outline into the outer and hole loops of one polygon. Spurs (a vertex whose two neighbours are the same) are removed
  by `removeSpurs`. The old rejection of repeated vertexes is gone.
- Face matching across polyhedrons uses `faceKey`, a sorted multiset of directed edges. Sorting makes it independent
  of where a loop starts and handles repeated vertexes; the earlier `canonicalLoop` missed equal faces whose loop
  repeated a vertex.
- Deterministic order: polyhedron faces are matched in input order (first unmatched partner), and coplanar merges
  scan loops by index. A polyhedron sharing several faces with another loses all of those shared faces.
- Deduplicate only obvious results: keep the original when a simplification changes nothing, and reuse one index
  for identical results.

### Punted to future

- Collections: `Dictionary<string, Object3D>` (represented by `Map<string, Object3D>`), named OBJ objects, `extract`,
  `prune/collection`, `rename-entries`, `default-name-prefix`, and mapping grammar. Thought experiment only, not to be
  implemented yet. Notes so far:
  - Loading OBJ into a collection (`load/obj/collection`) would need names; a collection entry would be a
    `UnionObject3D` of that name's polyhedrons, sharing one `Polyhedron3DData`.
  - Unnamed groups cannot go into a collection without a prefix; with a prefix (`anonymous-1`, ...) they can.
    Any mapping or generated name that collides with an existing name is an error.
  - Writing a collection to a format with one object is an error. Writing a single object to OBJ is a list of
    unnamed objects, so a collection could be written to OBJ with names only if each entry is one polyhedron.
  - Duplicate `o name` in a file would be an error for a collection.
- Role-aware parsing, which would let `/collection` become optional where the role is obvious.
- Whether `simplify` on a collection simplifies the whole collection or one extracted object.
- A better naming system for identifiers that start with a digit (see To-do).

### Implementation (2026-11-21)

Implemented in `src/object3d.ts`, which replaces `vector3d-object.ts`:
- `Polyhedron3DData`, `Polyhedron3D`, `UnionObject3D`, and `type Object3D = Polyhedron3D | UnionObject3D`,
  with `readonly` fields so the compiler enforces immutability.
- `makeObject3dFromPolygonLoops(polyhedra, base?)`: one builder. Each polygon is given as loops of vertexes;
  these are flattened into one unordered list of directed edges in the stored data. Without a base it creates fresh
  data. With a base it copies the base's lists, reuses base vertexes and lines whose coordinates or endpoints match,
  and appends. A single polyhedron gives a `Polyhedron3D`; more than one gives a `UnionObject3D` of them.
  `makeObject3d` is the convenience form where each polygon has one loop.
- `pruneObject3d`: writes a new data per source data, containing only what the leaves use, renumbered in order.
  The union structure is kept.
- `checkManifold`: works on coordinates, so leaves from different data are checked together. Each directed edge must
  be used as many times as its reverse. That gives "two uses in opposite directions, or some multiple of these pairs".
- `simplify` (`src/simplify.ts`): `simplifyObject3d` runs the merge and split passes on the leaves' loops, then builds
  polygons from the resulting loop groups. If the leaves share one data, the new parts are appended to it (the base).
  Otherwise they go into fresh data. If nothing changes (same counts of polyhedrons, loops, and vertexes), it returns
  the input object. It does not prune.
- `prune` is a separate operation. `simplify` is not followed by `prune` automatically.
- `dup` (`(a -- a a)`) is new.
- OBJ: each `o` starts a new polyhedron, and object names are dropped. The writer emits a bare `o` before each
  polyhedron. The model has no names, so this is a lossy but consistent round trip.
- STL: `store/stl` writes one polyhedron and fails on non-triangular polygons.  It rejects a union even with `autofix`, since the members may overlap and flattening them may not produce one valid solid.  OBJ still writes each union member as its own object.

The old `default`, `namedGroups`, `polyhedronGroups`, `prune;main-object-name`, and `simplify/keep-unused` are gone.

## Open questions (waiting on the user)

- Resolved: `Polyhedron3DUnion` is dropped. A polyhedron group is a `UnionObject3D` of `Polyhedron3D`s (user's decision).
- Resolved: nested unions are flattened for `simplify` and `validate`; the leaves form one set (user's decision).
  Partly settled in code: leaves from different data are simplified together, and the output goes into fresh data
  (no base). Confirm this.
- `obj/bin`: the README listed it. Keep it as unsupported, or implement the Wavefront binary `.mod` format?

## 2026-11-22 - Polygons with holes - Master Pickle

A polygon's boundary is now a flat, unordered list of directed edges, not a list of loops.
Grouping edges into loops is a separate concern (`loopsOfEdges`), used by OBJ/STL output and
by coplanar merging. A polygon may have several boundaries (an outer boundary and holes);
its interior is always on the left of each directed edge, so holes run clockwise when viewed
from outside.

`simplify` removes every line a polygon shares with itself. After a coplanar merge,
a line used twice in opposite directions is a cut between an outer boundary and a hole.
`splitSharedLines` drops both uses and groups the remaining edges into loops with `loopsOfEdges`.

Splitting a polygon back into single-loop polygons for export is still not implemented.
`store/obj` and `store/stl` both fail on a polygon with holes; STL also rejects other non-triangular polygons.

## 2026-11-22 - Lower-camel-case names ending in 3D - Master Pickle

Renamed lower-camel-case identifiers ending in `3D` to end in `3d`:
`makeObject3d`, `simplifyObject3d`, `pruneObject3d`, `trianglesOfObject3d`,
and `loopsOfObject3d`. Upper-camel-case type names such as `Object3D` are unchanged.

- `store/<format>/autofix`: a trailing `autofix` modifier applies `fix-polygons/single-loop` (OBJ) or
  `fix-polygons/triangles` (STL) to the object before writing. The stack is unchanged apart from the pop.
  `src/testGeometry.ts` holds shared test polyhedra (prisms and the pocket box), since holed objects cannot come
  from an OBJ file.
- `fix-polygons` (`src/fixPolygons.ts`, `src/triangulate.ts`): faces are projected onto the axis their vector area
  points along, holes are bridged to the outer loop (nearest visible vertex), and the result is ear-clipped.
  Triangles keep the face's outward orientation. `convex` merges triangles with `mergeAcross` (exported from
  `simplify.ts`) while the result stays convex.
  `single-loop`: faces with holes are triangulated, then merged back by `mergePieces` using the single-loop
  merge rule. Faces with a single loop are left alone, even when concave.
- Single-loop merge rule (`mergeAcross(f, g, true)`, also used by `simplify/single-loop-polygons`): merge only when
  f and g share exactly one run of edges, and the result has no repeated vertex or self-touching line. Gluing two
  disks along one arc gives a disk. Sharing two runs, or touching at an extra point, does not (it encloses a hole
  or pinches). Plain `simplify` keeps the old behaviour and may leave holes, which is allowed.
  `convex` merging also uses this rule.
  Known limits: faces made of several separate regions, and holes whose bridge crosses an existing edge, are errors.
  Tests in `src/fixPolygons.test.ts` check vector area, total area, manifoldness, and the target constraint.
- Operators and operations, split into modules:
  - `src/operators.ts`: the registry and token parsing (`instantiateOperation`, `runOperations`, `argumentsOf`).
  - `src/operator/<name>.ts`: each operator's parameters and validation. Default-exports an object literal
    (`satisfies Operator`), not a per-operator type; operators are just functions from arguments to operations.
    It passes the validated values to its operation's constructor.
  - `src/operator/Operator.ts`: the `Operator` type and `OperatorArguments` (modifiers and named parameter values,
    with the default value already filled in).
  - `src/operation/<Name>.ts`: each operation as a class with an async `apply(stack)` that returns a new stack.
  - `src/operation/Operation.ts`: the `Operation` type.
  Parameters describe what an operator accepts; arguments are the actual values.
  The file layout follows the naming convention in CONTRIBUTING.md.

## 2026-11-22 - Index coplanar merges - Master Pickle

`mergeCoplanar` used to rescan every pair of loops after each merge. With an STL holding thousands of
triangles in one polyhedron that is O(n^3) coplanarity checks: the p2652.stl model (6878 facets) did not
finish in hours. It now builds a map from each undirected line to the loops using it, seeds a worklist
with the pairs that share a line, and caches each loop's normal. A merge removes both old loops from the
index, updates only the survivor's entries, and enqueues its new partners. Pairs are stamped with the
versions of both loops so a pair is retried after either changes, and normals are recomputed only for
changed loops. The same command now finishes in about a second.

`splitSharedLines` shares the `edgeKey` helper with the index. A regression test merges a strip of
400 triangles, where each merge exposes the next pair as partners.

## 2026-12-06 - SDF shapes, and the TScript44 brainstorm - S38S39 Pickle

This entry opens the `subtrees/s0039/sdf-shapes` branch.  It starts with the
TScript44 brainstorm that motivated the work, copied from
`Scratch38-S0041/DEVLOG.org` (the section headed "A new language? (TScript44)"),
then records the plan for this branch.  The brainstorm is kept here because the
two projects are separate histories: S0041 holds the language discussion, but
the first vertical slice lands in this project.

### The TScript44 brainstorm (from S0041)

The starting idea was basically this project's language, but with Tcl-style
nestable curly braces so that operation names may contain spaces:

```
ns:some-op
{ns:some-op-constructor arg1 arg2 and so on}
```

That is a lot of flexibility.  TScript34 programs could be encoded with the
same syntax: replace lines with curly-brace-delimited tokens.
Everything-is-at-some-point-a-string is a very easy escape hatch.  Want to
stick a JSON value in there?  Call your operator `json-value:{"name":"Fred"}`
and there you go.

TScript34 namespaces the shit out of operations and encourages aliases to make
programs less unreadable.  That is cumbersome for one-liners (as used by this
project), but it is a good principle; if needed, define some implied preamble.

Changes proposed for the new language:

- Curly braces instead of lines.
- Possibly more flexible operator-constructor call syntax.  TScript34 wants all
  operands to be resource names, which makes pushing a literal string
  cumbersome: the operator name is a URI and so is the data.  This project's
  operation names can include `:` followed by free-form text.  `::` is now the
  delimiter, so `;`-separated options do not need to percent-encode single
  colons, making URIs in options prettier.
- If nestable curly-brace strings are the bet, that may open a more uniform
  syntax for free-form values.  `{{literal string here}}` was floated as a
  shorthand, since `{` is not a valid first character of a URI-like identifier.
  The closing `}` could carry a datatype, separated by `^` (as in Turtle) or
  `|` (as in TOGETLTSV) or whitespace (as in TScript34-encoded values).
  Beginning with special characters is valuable real estate, so do not claim it
  right away.

#### Bouncer Pickle dialogue, round 1

Bouncer's thesis: TOGoS has been smoking one pipe for 15 years -- "the unified
value" = expression + content key.  TS34Encoded is its linear form, the active
URI its tree form, TDAR its evaluator, TOGETL schma the node labels, TScript44
the notation, stlmod one operator vocabulary, MapTranslator the proof that
script == value.  The OpenSCAD prereq-list-vs-`use()`-tree fracture is the same
bug in a different costume.

Load-bearing decision proposed: tree is canonical, stack is surface.  Rebuttal
noted from FORTH.txt: it rejected a *machine-shaped* Forth, not stack-as-
notation -- "every system that worked here is stack-flavored" is empirically
true.

#### Round 2

Conceded by Bouncer: text stays authoring form; one-way elaboration text ->
graph; graph canonical FOR IDENTITY, not for bytes.  Lossy re-serialization
fine; lossy elaboration not.  The forever-protocol did not die, it moved into
the elaborator -- so the elaborator must be versioned and small ("ring's still
a ring; just make it small").

Identity formula agreed: key = content-key-of(elaborate(term, env)); the bare
expression is the empty-env case.  Hard corollary for the "implicit preamble"
idea: the preamble must itself be an explicit term (or a registered default
whose identity ships with the implementation), because an ambient environment
is invisible to the key and forgeable-by-alias-change otherwise.

Agreed first vertical slice: retrofit stlmod -- add the ByteBlob + parse/format
ops already specced in its AGENT-DEVLOG, delete `write`; visible win = pipelines
pass unwritten artifacts, only the CLI touches disk.

Also confirmed by a TScript34 skim: the symbolic/reference duality already
exists there as `Op/` (constructors, parse-time) vs `Ops/` (run-time); `alias`
mutates the global definitions dict at EXECUTION time (known wart; Directive
namespace proposed 2024); P0023's test corpus already content-addresses
concatenation (bitprint-URN operands round-trip through concat).

#### Round 3

Three implementable rules fell out, worth adopting as-is:

1. NO BARE TERMS BELOW THE PARSER.  `elaborate(term, envKey, elabVersion)` has
   no shorter overload; an elided preamble is sugar the parser expands into an
   explicit `env:<key>` binding BEFORE anything is hashed.  envKey = content
   key of a published preamble document.  A vocabulary move re-keys everything
   -- caches break loudly instead of lying.
2. VERSION OUTSIDE THE GRAPH: the elaborator version is a key derivation prefix
   (`elab-1:bitprint:...`), not a term -- as a term, rewriters could
   drop/reorder it and a bump would mutate meaning instead of re-keying.
3. `;` IS THE ONLY LOAD-BEARING DELIMITER (it never collides with the URIs
   script-rewriters like `cache-resources.php` swap, which are full of `:` and
   `/`).  `:` migrates into `{{literal}}` braces; `/` becomes explicit modifier
   edges in tree form.

#### Rounds 4-5 and synthesis

- SOURCE/IR boundary at the parser.  `stlmod load/stl::x simplify` stays legal
  source; the parser desugars to (term, envKey, elabVersion) before anything
  hashes.  Consequence nobody has priced yet: every existing `.ts34` /
  `.togetltsv` artifact scattered in repos is, under this rule, a DRAFT --
  cacheable only after it carries an env pin.  The migration story is open.
- TDAR is the runtime; TScript44 runs on it.  `Interpreter.cs`'s
  Op/Ops/procedures/marks become vocabulary and graph nodes, not a second
  machine.  "Extract TDAR first; elaborator is a package on top, not a rival
  runtime."
- Sequence: (1) S0039 ByteBlob/parse/format (free: specced in its
  AGENT-DEVLOG, test suite exists), (2) tdar@0.1 JSR extraction (critical
  path; tdxml precedent), (3) `use()`-scanner ONLY as content-keyed
  elaboration -- as an mtime depfile patch it is throwaway ("don't let today's
  build fix become tomorrow's architecture"), (4) TScript44 elaborator +
  stlmod vocabulary.  Skip forever: unifying the four interpreter
  implementations -- "that's TOGVM with extra steps."

Synthesis: the one value everything shares is
(expression, environment, version) with content key
`{elabVersion}:{key(elaborate(...))}`.  TS34Encoded = linear lexical form;
active URI = tree form; TDAR = evaluator; TOGETL schma = node labels;
concatenative text = the one notation that has ever worked here (TScript34,
CoolCereal, stlmod, MapTranslator all shipped; the functional-RDF ones did
not).  FORTH.txt rejected a machine-shaped Forth, not stack-shaped text.

#### Redirects, not environments

`env-pinned` was Bouncer/Qwen coinage, not spec vocabulary.  TOGoS's actual
model: the language spec contains NO preamble; alias tables are tooling.
Identity comes from TOGVM's existing "temporary redirects" mechanism: an
authored name (`OpenSCAD`) resolves through a redirect to its concrete referent
(`OpenSCAD2021.01, x86-linux`), and it is the RESOLVED form that goes into
cache keys -- so a term, once defined, behaves in a functionally identical way
forever.  Stack ops follow the same principle as everything else.

Consequence for the redirect table itself: it must be a published, hashable
thing, and an artifact should record the table (or its key) that resolved it --
or two machines with different redirects will compute different keys for one
source, which is the forgeability Bouncer was worried about, relocated from the
language into the tooling.

#### "Like in Unison"

TOGoS notes the redirect/identity model is Unison's.  It is, and Unison is the
closest shipped precedent for both dialogue rulings: term identity = content
hash, names/aliases = mutable metadata (tooling-side redirects, but WITH a
recorded resolution story), and its untyped `Term` IR is functionally a small
concatenative instruction set -- friendly surface text over stack-shaped
canonical values.

Two lessons to steal: (1) hash the type/shape with the term, so operator-shape
changes re-key instead of silently invalidating; (2) refactoring-in-hash-space
(split/compose/inline = new hash, old term persists) is what makes content
identity livable.

One lesson as warning: the forever-protocol is real -- Unison's 2022 "code
values" redesign paid a whole-release hash discontinuity because their
pattern-match lowering was baked into hashes.  Small, auditable, versioned
elaborators, forever.

#### Why not Unison

Strongest counterarguments evaluated and rejected: Unison's code values give
exactly "pass programs around" (dependency-closed, verifiable), but (1) its
content identity lives inside the parser/typechecker lowering, opaque to
RDF-level tooling, whereas TOGoS's operation identity IS a URI, a first-class
datum addressable by TOGETL/bitprint/uri-res plumbing; (2) embedding a Haskell
toolchain conflicts with the single-file polyglot runtime tradition (TScript34.2
in C#, Java interpreters, PHP emitters, Deno); (3) the global type lattice would
double-specify what TOGETL's RDF schma already owns.

Worth stealing wholesale: the UCM trust model.  TDAR-style (term, resolved
table, elabVersion, key) tuples are already dependency manifests; adding
"receiver re-elaborates and compares" buys verified untrusted exchange without
adopting the platform.

#### The "resolution receipt"

Named artifact for the dialogue's recurring (term, env, version, key) bundle:
a receipt = `{term, redirect-table-key, elabVersion, computedKey}`.  The key is
redundant to its creator; the receipt exists so a RECEIVER (or future self) can
re-derive and compare -- verify-by-re-elaboration, the UCM trick, the one thing
a bare bitprint URN cannot attest (it proves bytes-of-serialization, not
resolution history).

Fits existing practice: `.tef` already pins OUTPUT bits by URN
(`stl-file: ... urn:bitprint:K`); receipts pin the INPUT story (sources,
`use()`-resolved libs, tool redirects).  Turns "terms behave identically
forever" from a promise into a checkable claim, and settles the
draft-vs-cacheable migration question: term + valid receipt = cacheable.

#### Concrete-key refinement

TOGoS's simplification: cache ONLY fully-resolved (concrete) terms; redirects
live outside the system entirely.  Consequences:

- elabVersion mostly evaporates: concrete terms need no resolution algorithm,
  so there is no algorithm to version inside the key.  Receipts shrink to
  `{concrete-term, key}`.
- TDAR already implements the core: results keyed by serialized active URI;
  `validateCached` checks presence, with a TODO ("recurse") where re-derivation
  would live if shared/untrusted caches ever demand it.
- One durable loss, cheaply patched: after retargeting a redirect, "which cache
  entries used the old mapping?" is unanswerable.  Fix is annotation-only:
  store the table key alongside cache entries.  History queryable, identity
  untouched.
- Unison's "sourcification" problem is smaller here: concrete terms are
  self-describing strings, so human-readable rendering is a table inverse
  lookup (display layer), not AST-to-syntax machinery.

#### Next steps from the brainstorm

- Preserve the resolutions TDAR already did for SynthGen2100 things back in
  2021 (done; little data survived).  Back up `~AppData/Local/deno` on Dellie.
- Revive TDAR: extract it and its dependencies from SynthGen2100/P0019/packages.
- Seek a unification of TDAR, TScript34-P0023, and TOGVM.  P0023 has simple test
  cases for concatenation but stopped at having to encode everything in data
  URIs.
- Decide how to map the stack language.  Ops are conceptually
  `Stack ->{effects} Stack`; multi-argument functions map to
  `ArgumentsStructure ->{effects} returnType` (the active-URI / TDAR model).
  Unison's `Input ->{Effect} Output` should be the fundamental function type.
  The stack language is the simplest representation: inputs are the initial
  stack, outputs what is left at the end.  It carries the same information as a
  TOGVM expression, and conversion between the two should be possible.

### SDF shapes on this branch

The concrete work here is smaller than the language discussion: add an internal
signed-distance-function representation to the stack vocabulary, plus the
operations that need it -- `expand` and `shrink` are the motivating case, since
exact polyhedral offsetting is hard once faces would intersect.

Design, following the existing one-type-per-role convention:

- `SDFObject3D` joins `Polyhedron3D` and `UnionObject3D` in the `Object3D` role.
  It holds the object it came from, so bounds and exact distances are still
  available without sampling, and an optional distance function, set when an
  operation has moved the surface.
- `to-sdf` is the root cast: it wraps any `Object3D` in an `SDFObject3D` that
  has no distance function yet.  Resolution is deferred to the conversion
  engine, which derives distances from the polyhedra when a consumer first
  needs them.  This is where explicit resolution versus deferral lives.
- `expand` and `shrink` take a distance as an operator parameter (the stack
  has no numbers yet, so it cannot come from the stack).  They accept any
  `Object3D`, lazily casting it to an SDF if needed, and produce an
  `SDFObject3D` whose distance is the old distance minus the offset.
- `to-polyhedron` turns any `Object3D` into one `Polyhedron3D`, and its
  modifier says how: `exact` returns existing geometry and fails when the
  object is a union or a moved SDF; `marching-cubes` always samples;
  `exact-or-marching-cubes` samples only when no exact single polyhedron is
  available.  `resolution` is a parameter of the sampling variants.  The
  variants are explicit so a program's success does not depend on whether an
  optimization happens to apply.

Operations that need polyhedrons (`simplify`, `prune`, `validate`,
`fix-polygons`, `store`, OBJ output) report an SDF and tell the user to convert
it first, rather than silently sampling.

#### Implementation notes

- `SDFObject3D` lives in `object3d.ts` next to the other representations.  It
  has `from` (the geometry), optional `distance`, and `offset` (for bounds).
  `isSdfObject3d` and `isUnionObject3d` replace the `"members" in object`
  discrimination that no longer narrowed the union.
- `src/sdf.ts`: `sdfOf` resolves the deferred distances from `from`, caches
  them, and returns `distance` when present.  `distanceToObject3d` takes the
  minimum over a union (so overlapping members act as one solid), and computes
  exact point-to-triangle distances for a polyhedron, with the sign taken from
  the nearest triangle's outward normal.  `offsetSdfObject3d` wraps that
  distance with a subtraction and accumulates `offset`.
- The offset is the true (Minkowski) one: faces move out, convex edges and
  corners gain round fillets, concave ones round inward.  A mitered (plane
  offset) variant would be a separate operation.
- `src/marchingCubes.ts` samples on a cubic grid padded by one cell, using Paul
  Bourke's triangle table.  Vertexes are welded per grid edge with canonical
  endpoint order, and triangle winding is fixed by comparing each normal with
  the SDF gradient, so output follows this project's counter-clockwise
  convention regardless of the table's original convention.  Bounds become
  undefined when a shrink erodes an axis to nothing, and `marchingCubes`
  rejects inverted bounds instead of trying to allocate a negative grid.
- `polyhedronLeaves` now throws for an SDF, which makes every existing
  polyhedron-based operation reject one with a message naming
  `to-polyhedron/exact-or-marching-cubes`.  `to-polyhedron/exact` and
  `to-polyhedron/exact-or-marching-cubes` return the original polyhedron for an
  untouched SDF, since its recorded geometry is still exact.  A union has no
  single exact polyhedron, so `exact-or-marching-cubes` samples it instead of
  returning the union unchanged.
- Tests: `src/sdf.test.ts` covers deferral, signs, offsets, bounds, and rounded
  corners; `src/marchingCubes.test.ts` covers a sphere's radius, manifoldness,
  signed volume, and empty bounds; `src/operators.test.ts` covers the new
  operators' parameters and the expand-convert chain.

#### Distance query acceleration

Brute-force distance queries test every triangle.  A 64³ marching-cubes grid
against a mesh with thousands of triangles then takes minutes.  `src/triangleIndex.ts`
now builds an AABB tree over the triangles and answers `nearest(point)` with
nearest-first branch and bound: a node is skipped when the squared distance to
its box is already at least the best triangle distance found.  Leaves hold up to
eight triangles.  The index is derived state, cached with the distance function
for the polyhedron it came from, and never serialized.  Distances are unchanged;
`src/triangleIndex.test.ts` checks the index against a brute-force point-to-triangle
distance on a box, a sphere, and a sphere large enough to make a deep tree.

The index is built per polyhedron, not per union.  Flattening a union's members
would let an interior face of one overlapping member be the nearest one, giving
the wrong sign; the union stays the minimum of its members' signed distances.

When the closest point falls on an edge or vertex, several triangles tie and the
nearest one's normal can be the wrong choice for the sign.  `src/pseudonormals.ts`
now uses the angle-weighted pseudonormal (Bærentzen and Aanæs) instead: a face
interior uses its normal, an edge the sum of its adjacent face normals, and a
vertex the sum of incident face normals weighted by the corner angle.  The
classification comes from the barycentric coordinates of the closest point.
`src/pseudonormals.test.ts` checks a tetrahedron's face, edge, and angle-weighted
vertex normals; `src/sdf.test.ts` checks signs near an L prism's concave edge and
inside a pocketed box.

## 2026-12-06 - STL autofix and unions - S38S39 Pickle

Considered letting `store/stl/autofix` flatten a union by writing every member's
triangles into one file. Retracted that as well: the members may overlap, and
without overlap detection the result may contain interior or intersecting
surfaces, so it is not necessarily a valid solid. STL therefore keeps rejecting
unions even with `autofix`; the error points to `to-polyhedron` sampling, which
merges the members by their signed distance function. If a later version can
guarantee that union members do not overlap, autofix could accept those cases.
`SDFObject3D`s still require an explicit conversion because sampling needs a
resolution.

## 2026-12-07 - Empty objects, bounds, and union collapsing - S38S39 Pickle

`undefined` is reserved for "did not compute", "not applicable", or "don't know"; it is not a
way to spell an empty object.  An empty object is a union of nothing, which is a normal result.

- `boundsOfObject3d` now always returns a `Bounds`.  An empty object's bounds are the inverted
  infinite box `{min:[+infinity,...], max:[-infinity,...]}`, frozen at runtime.  That is the
  identity for union bounds, so folding members is a plain elementwise min/max and an empty
  member cannot widen the result.  An SDF eroded past an axis's width is empty, so its bounds
  collapse to the same value.  `isEmptyBounds` checks any inverted axis, with an identity fast
  path for the shared constant.
- `collapseUnions` flattens nested unions and reduces unions of zero or one member.  An empty
  union becomes an empty polyhedron.  `to-polyhedron` collapses before choosing exact or sampled
  geometry, so `to-polyhedron/exact` handles empty and singleton unions.  `store` does the same,
  so STL accepts a union of zero or one polyhedron and still rejects larger unions, which are
  the only ones whose members might overlap.

## 2026-12-29 - Marching cubes winding, pinched coplanar merges, and triangulation - Master Gemini

Simplifying `to-polyhedron/marching-cubes` output exposed three interacting bugs:

- `marchingCubes` (`src/marchingCubes.ts`) was orienting each triangle independently against a
  finite-difference gradient at its centroid (`h = step / 2`).  On coarse grids or thin features,
  that finite difference disagreed with the surface normal on individual triangles and flipped them
  relative to their neighbours, producing non-manifold meshes.  Paul Bourke's triangle table is
  already consistently oriented (clockwise viewed from the `>= 0` side), so reversing every table
  triple to `[a, c, b]` gives counter-clockwise outward winding everywhere without extra SDF calls.
  Grid samples within `1e-9 * step` of zero are snapped to `0`, and triangles with two identical
  vertexes (from edges meeting at a zero corner) are dropped, avoiding 1-ULP slivers when a grid
  plane lands on a flat face such as `bounds.min`.
- `mergeAcross` (`src/simplify.ts`) without `singleLoop` allowed coplanar merges whose boundary,
  even after cancelling opposite shared edge runs, still visited a vertex more than once (for
  example, a flat ring closing around a bump that touches another bump at one corner).  Because
  `Polyhedron3DData` stores each polygon as an unordered edge list grouped back into cycles by
  `loopsOfEdges`, no vertex in a polygon may start more than one edge.  `mergeAcross` now refuses
  merges whose remaining directed edges share a start vertex; temporary pinches are retried once
  an adjacent coplanar face bridges the corner.  `keyOf` caches vertex keys in a `WeakMap`,
  `mergeAcross` indexes `g`'s directed edges, `mergeCoplanar` avoids duplicate queued pairs, and
  `removeCollinearVertexes` maintains an index of vertex neighbours and incident loops instead of
  rebuilding both after each removal.
- `triangulateLoops` (`src/triangulate.ts`) previously treated any turn below an absolute `1e-9`
  as a zero-area ear and dropped it without emitting a triangle, deleting collinear boundary
  vertexes shared with neighbouring faces and breaking manifoldness, and rejected small valid
  polygons whose projected area was below `1e-9`.  Hole bridging also tested only strict open-segment
  crossings, so a bridge to the nearest ring vertex could cut through the hole's own interior, cross
  through a grid-aligned vertex of another loop, or attach to the wrong side of an earlier bridge at
  a repeated ring vertex.  Bridges now require interior cone visibility at both endpoints and reject
  closed-segment touches, area tolerances scale with the face's own projected area, strictly convex
  ears are preferred before collinear ones, and non-spur ears are always emitted.

## 2026-12-29 - Marching tetrahedrons - Master Pickle

Added `marchingTetrahedrons` (`src/marchingTetrahedrons.ts`, exported from `src/mod.ts`) and the
`to-polyhedron/marching-tetrahedrons::<resolution>` and `exact-or-marching-tetrahedrons::<resolution>`
modifiers as counterparts to marching cubes.  Grid sampling, bounds padding, and canonical grid-edge
vertex caching mirror `marchingCubes`.

- Each cube is split into 6 tetrahedra around the `0-6` body diagonal.  This shares the same face
  diagonals (`0-2`/`4-6` on z, `0-7`/`1-6` on x, `0-5`/`3-6` on y) with every axis-adjacent cube, so
  adjacent cubes agree on every shared face.  Tetrahedra have only 1/3 and 2/2 inside/outside splits
  (no saddle ambiguity), but need more triangles than marching cubes.
- Triangle winding is chosen per tetrahedron from the direction between the inside and outside
  corner centroids (`outwardDir`), with quads oriented from the combined normal of both halves so a
  slightly non-planar quad never flips one half relative to the other.
- Near-zero samples (`|d| <= 1e-3 * step`) snap to `+1e-3 * step` rather than `0` (or `-zeroTolerance`).
  Snapping to exact `0` collapses cross-section polygons onto lines/corners in a way that depends on
  the apex sign, breaking shared-face edge cancellation.  Keeping all values strictly positive at
  snap points guarantees every shared face cuts along one identical segment.  Using `1e-3` of a cell
  (positive matches `0` being outside) rather than `1e-9` keeps the offset well above float32 ULPs;
  a `1e-9` offset produced microscopic triangles along exact-zero grid planes that merged into
  non-manifold vertices after binary STL float32 rounding, and broke `simplify` + triangulation.

## 2026-12-29 - Smoother marching cubes diagonals - Master Pickle

Reduced diagonal shading grain on curved `marchingCubes` surfaces without changing which grid
edges are crossed:

- A grid-edge crossing now takes one secant step along the SDF after linear interpolation,
  cutting the O(step^2) error from sampling only corner distances.  Because the refined vertex
  stays on the same grid edge, all cubes sharing that edge compute the same position.
- Each cube's cross-section is re-split along interior diagonals when doing so reduces squared
  normal error against the SDF gradient plus a dihedral-angle penalty.  Only edges whose two
  endpoints lie on non-cofacial grid edges, and whose quad is convex in projection, are eligible
  for flipping; cube-face segments never change, so adjacent cubes keep agreeing on their shared
  faces regardless of processing order.

On the `p2658` conical seats with `expand::2` and resolution 50, RMS triangle-normal error against
the SDF gradient drops from 11.42° to 6.46° (circumferential component 0.099 -> 0.060), with the
surface still manifold after `simplify prune` and float32 STL round-trip.  Remaining banding comes
from grid-vertex quantization, not diagonal choice.

## 2026-12-29 - Linear-time polyhedron merging in simplify - Master Pickle

`mergePolyhedrons` grew its per-component face lists and per-face match lists using spread copies
(`[...list, item]`), making simplification quadratic in the number of input triangles. It also joined
component roots by reparenting one root to another, which could build long union-find chains. Both
now append in place, and union uses rank with iterative path compression.

On `p2658` with `to-polyhedron/marching-tetrahedrons::100 simplify`, simplification drops from
about 326s to 16s (whole pipeline ~14s, comparable to marching cubes), producing byte-identical
output.

## To-do

Keep this section at the end of the devlog until we have a more formal task list.

- Expose the whole scripting language through the library (`./mod`), composably and monadically: callers should be
  able to import it, parse operation tokens into operators, and build or compose operations without running them.
  Running is a separate step (`runOperations` is one way to do it). Currently only `parseOperationSpec`,
  `instantiateOperation`, and `runOperations` are exported from `./mod`.
- De-couple resource reading and writing from parsing and formatting data;
  `load` and `store` with no format modifiers load and store byte blobs.
  Corresponding `parse` and `format` operators convert byte blobs to/from Object3Ds
  (or potentially other things given the right modifier).
  - `ByteBlob` will be an abstract role and type; could be in-memory,
    could be lazily loaded from the web, could be generated procedurally
    (as is also the case for `Object3D`)
  - This will open the way for `concat` and other operators that work on blobs
    so that we can write custom output from our program.
  - This might also make it possible for several of the `.io.test.ts` tests
    to run without needing extra permissions, since they could just
    operate on in-memory `ByteBlob`s.
- Note the similarity betwen this language and that used by [TScript34.2](https://github.com/TOGoS/TScript34/tree/master/P0002).
  Maybe one of the LLM agent things can anylize their similarities
  and decide if it's worth trying to come up with a unified language, lolidk.
- Consider a shared, append-only list type so appending to a base does not need to copy the backing array.
- Collections are deferred; see Punted.
- Add numbers and strings to the stack (README's Internal Model anticipates this), so `expand` and
  `shrink` can take their distance from the stack instead of an operator parameter.
- Consider other `to-polyhedron` algorithms, e.g. surface nets, as modifiers.
  Marching cubes is cubey; the operation name keeps the algorithm visible for a reason.
- `expand` is a true (Minkowski) offset, which rounds sharp corners.  A mitered offset that keeps
  planar faces would be a separate operation, with its own clipping problems.
- Figure out a better system for names that start with digits (for example `Object3D` versus `ThreeDObject`).
