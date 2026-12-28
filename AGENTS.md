# AGENTS.md

Quick startup context for coding agents working in this repository.

## What this project is

TOGETL converts source documents (mostly TEF today) into TOGETLTSV statement streams.

Primary references:
- [README.md](./README.md) for usage/build
- [CONTRIBUTING.md](./CONTRIBUTING.md) for conventions
- [ONTOLOGY.md](./ONTOLOGY.md) for settled modeling rules
  (provenance: commit messages and tests; the pre-2026-12 brainstorm log
  is archived in git history - `git log --oneline -- ONTOLOGY-BRAINSTORM.md`)

## Java style conventions

See [JAVASTYLE.md](./JAVASTYLE.md) and/or TSoft40's
[java-style-guide](../../docs/TSoft40/2026/ai-coding/java-style-guide.md)
(which should in theory say the same thing, but aren't necessarily kept in sync).

## Local terms (project-specific)

- **TEF**: vaguely MIME-like source document format parsed into entries (`=type value`), headers (`key: value`), content, comments, directives.
- **TOGETLTSV**: line-oriented RDF-like statement stream:
  `source position subject predicate object`
- **dialect**: a format+interpretation pair from the `Dialect` enum's registry; every import resolves one via `--dialect` or the document's `togetl:source-dialect` declaration. No defaults, no guessing.
- **mapped dialect**: domain/provenance output via TSV mapping tables in [mappings/](./mappings/). Unmapped constructs contribute report rows only (`the report is the fix list`); structural capture of raw entry/header data has no dialect and is intentionally absent.

## Vocabulary and namespaces

Canonical vocab files; these are the canonical source of information about RDF terms.
We may still decide to rename or reorganize terms in the tag:nuke24.net,2026-11` namespace,
but when that happens we should update these files first,
and then make sure their names and meanings elsewhere in the codebase match:
- [vocab/togetl.tef](./vocab/togetl.tef): `togetl:*` terms (project/infrastructure)
- [vocab/domain.tef](./vocab/domain.tef): non-`togetl` terms (`general:*`, `3dparts:*`)
  and the `wsitem:` alias for the Workspool item OID namespace
- [vocab/tef-dialect.tef](./vocab/tef-dialect.tef): TEF structural terms

Tag-URI base convention:
- `tag:nuke24.net,2026-11:togetl:` for project/infrastructure terms
- `tag:nuke24.net,2026-11:general:`, `tag:nuke24.net,2026-11:3dparts:`, etc. for domain/shared terms

The entire `tag:nuke24.net,2026-11:*` vocabulary namespace is, for now,
project-local and not yet externally standardized.
No outside consumers are known to depend on it yet,
so vocabulary renames are acceptable as long as this note remains.

Ask the architect (TOGoS, 'the user') for clarification before documenting
more precise meaning about terms.

## Important modeling decisions (do not regress)

- Predicate names should describe conceptual relationships, not TEF representation details
  (e.g. "-ref" suffixes should not be carried over, since RDF explicitly indicates by-value or by-reference as part of the value, rather than in the predicate name).
- TEF source header names may still include legacy spellings (typo variants),
  but those map to canonical RDF predicates, and should emit warnings or errors so that the source documents can eventually be normalized.

Some specific cases:
- `doc-ref` maps to `general:isDocumentedBy`.
- Mapped domain subjects should **not** get automatic `togetl:document` links just because they came from a TEF file;
  that is part of the 'provenance metadata' that is represented at a lower level (first two columns) in the TOGETLTSV stream.
- A document is identified by its source URI. That is either a content-hash URN
  (`--derive-source-uri=bitprint|sha1`) or a URI given explicitly (`--source-uri=<uri>`); the
  document IRI is the source URI itself. `general:sha256` is recorded as provenance.
  Content-hash schemes implement `HashURIScheme` (conceptual slot: the scheme is swappable;
  bitprint and sha1 both exist today).
- Above that version identity sits the stable source-file entity: imports
  link the document to `togetl:sourceFile` (a `tag:nuke24.net,2026-11:togetl:sources:<Name>`
  IRI, registered with aliases and an optional `file-host` in `vocab/sources.tef`),
  resolved by precedence: `--source-file-id` flag > file-level `togetl:file-id:`
  header > explicit `--source-uri` > extension-stripped filename
  (headers carry canonical full URIs, e.g. `tag:nuke24.net,2026-11:togetl:sources:BinTypes`
  and `tag:nuke24.net,2026-11:togetl:dialects:BinTypes`; bare short names are NOT accepted
  in file headers or registry - only `--dialect` takes them), and record
  `togetl:sourceFilename` as identity evidence.
- For `fileRef` values with `filename + urn:bitprint:*`, importer canonicalizes to:
  `http://<files-host>.nuke24.net/uri-res/raw/<urn>/<filename>`, where the host is
  `3dp-files` for STLs, `picture-files` for obvious image suffixes (png, jpg, gif,
  webp, svg, ...), and `wherever-files` otherwise;
  a source registered with `file-host` in `vocab/sources.tef` sends all of its
  bare refs to that one host instead,
  avoiding having to emit a blank node with separate `general:filename` / `rdf:type togetl:File` properties.

## Mapping system constraints

- Mapping tables are TSV under [mappings/](./mappings/), with `#entry` and `#field` sections.
- `valueParser`s currently support 1-header parsing, but can emit multiple statements.
- Cardinality rules:
  - `*`: keep all values
  - `1` / `?`: report conflicts on differing duplicates; do not silently last-write-win

## Validation workflow

Default verification after code changes:

```sh
make
```

This runs project build + tests + data processing (see [Makefile](./Makefile));
use it unless the change is documentation-only.

The build expects Maven and a JDK already on the machine; `make` verifies
their presence and does not provision or download toolchains.
Provisioning is the environment's job (`devcontainer.json`, Nix, host
package manager). The Maven build emits Java 8 bytecode whether Maven runs
on JDK 8 (`-source/-target`) or any newer JDK (`--release 8`).

## Documentation and design principles

See CONTRIBUTING.md for documentation conventions and design principles.

## Branch names

This project is, for now, the 'S0036' sub-project of 'Scratch38', hence the `subtrees/s0036/` branch name prefix.
When talking about branches, we usually don't mention that prefix, as it is implied.
`master` (short branch name) means `subtrees/s0036/master` (full branch name).

## Worktrees

When doing work in a branch, create a worktree in `./.worktrees/` + short branch name.

## IDs for TODO items

When adding new items to a project task queue (e.g. TODO.org),
consume the first line of `.available-ticket-ids.txt` and use it as the ID.
In OpenCode sessions, prefer the `ticket_next` tool (project plugin at
`.opencode/plugins/ticket-next.ts`): it locates the file by walking up to
the main checkout (worktrees don't carry it), skips blank lines, and
complains when the file is missing or exhausted instead of handing out a
stale ID. Manually, from the main checkout root:

```sh
ID=$(head -1 .available-ticket-ids.txt) && sed -i '1d' .available-ticket-ids.txt && echo "$ID"
```

This file is not versioned, and different IDs are listed in different checkouts.
This guarantees each task gets a unique ID,
races between checkouts notwithstanding (but this should not happen
given that you will normally only write new tasks in response to a
conversation with the architect).

## Self-review before committing

Before committing, do a self-review make sure you didn't add more code than you needed,
that the comments are useful, concise, and don't digress into history,
method names are verb-ish descriptions (or, if more idiomatic, at least describe what they return,
a la `indexOf` or static factories),
and that you didn't accidentally introduce a separate way of doing something
that we already had machinery for (if said machinery would need new parameters,
think whether those parameters make sense for the domain, and/or ask the architect).

## Commit attribution

When an agent makes a commit entirely on its own, set author identity per commit command
(e.g. using `git -c user.name=... -c user.email=... commit ...`),
rather than changing repository or global git config.

The identity encodes the agent and the tool that ran it:

- Name: the agent's display name, e.g. `Master Haiku`.
- Email: `togos00+<agent>.<harness>@gmail.com`, where `<agent>` is the display name in lowercase
  with spaces replaced by dots, and `<harness>` is `opencode`, `copilot`, or the tool's name in lowercase.
  The `togos00+` prefix records that the owner is responsible for the commit.

For example, `Master Haiku <togos00+master.haiku.opencode@gmail.com>`. The same agent running
under CoPilot uses `togos00+master.haiku.copilot@gmail.com`.
