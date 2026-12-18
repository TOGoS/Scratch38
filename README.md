# TOGETL (TOGoS's Extract, Transform, Load system)

Tools for converting TEF, Org, and music source documents into TOGETLTSV 202601
statement streams.

## Architecture

Source documents (TEF, Org, music) are parsed into TOGETLTSV 202601 statement
streams (a line-oriented RDF-like format: `source location subject predicate object`).

## Current status

Implemented:
- TEF reader (streams its input; a syntax error the reader can't continue past gives up on that document but not the run)
- Declarative mapping dialects driven by TSV tables under `mappings/` (each dialect names a format plus one table; `Parts` double-duty reads both TEF and manifest streams)
- TOGETLTSV 202601 writer and reader, with alias handling and round-trip tests
- Vocabulary reporting (`togetl vocab`)

Not yet implemented:
- Org importer (an Org parser library with tests exists, but no domain mapping to TOGETLTSV)
- Music importer
- Batch ontology formalization

## Build

```sh
./scripts/install-deps.sh --distro debian   # or --distro alpine; see SETUP.md
make
```

`make` builds `togetl`, runs the tests, imports the demo source documents into
TOGETLTSV streams, and generates `out/vocab-report.tsv`.
See the [Makefile](Makefile) for the individual targets.

See [SETUP.md](SETUP.md) for required packages and distro-specific notes.

The build uses Maven (invoked through `make`, which verifies the toolchain
but never installs it) and targets Java 8 bytecode.

## Usage

`make` runs the whole pipeline from the demo documents in `fixtures/demo/`.
The outputs are named after the source they are derived from, so
`out/3DPrintingData.togetltsv` comes from `fixtures/demo/3DPrintingData.tef`.
Aggregates get their own names.

The commands behind the Makefile rules are:

```sh
./togetl version

# Parts data with the domain mapping.
./togetl import --dialect=Parts \
    --derive-source-uri=bitprint \
    fixtures/demo/3DPrintingData.tef \
    --output=out/3DPrintingData.togetltsv \
    --report=out/3DPrintingData.report.tsv

# Shared namespace vocabulary.
./togetl import --dialect=Namespaces \
    --derive-source-uri=bitprint \
    fixtures/demo/namespaces.tef \
    --output=out/namespaces.togetltsv

# Check mapping terms against vocabulary definitions.
./togetl vocab --input=out/3DPrintingData.togetltsv \
    --input=out/namespaces.togetltsv \
    --report=out/vocab-report.tsv
```

`import` interprets each document through a format+dialect pair: the
dialect comes from `--dialect` or from the file itself
(`togetl:source-dialect:` header; `#+TOGETL-SOURCE-DIALECT:` in Org);
there is no default, and unresolvable documents are refused individually
while siblings continue. Formats are sniffed from the leading lines (a
`#format` URI names it exactly; `#+` keyword lines mean Org; otherwise
TEF); filename extensions never participate.
Source documents are given as bare arguments (or `--input`); `-` means
standard input, spooled to a temp file. A run may process several documents into one concatenated stream (each
document's section is self-contained), but `--source-uri` is limited to a
single input since it names one document. Every import needs a source URI,
given as exactly one of:

- `--derive-source-uri=bitprint` or `=sha1`: the source URI is a content-hash
  URN of the given scheme. The input is digested before it is parsed.
- `--source-uri=<uri>`: the source URI is given. If it is a content-hash URN
  (`urn:bitprint:` or `urn:sha1:`), the importer checks it against the content
  and fails on a mismatch. Any other URI is accepted with a warning.
  
  A `urn:sha1:` URN is `urn:sha1:` plus the Base32-encoded SHA-1 digest, the
  same shape `fileRef` values already use for gateway canonicalization.

Source documents may carry a file-level header block: `key: value` lines at
the top of the file, before the first blank line. Two configure the import:
`togetl:file-id:` names the file's registered entity and
`togetl:source-dialect:` selects the dialect; command-line flags override
both. Registered file entities live in `vocab/sources.tef` (`=source` entries
with `alias:` and `file-host:` headers); `file-host` sends that file's bare
filename references to one gateway host instead of the per-suffix defaults.
Imports record the resolution as `togetl:sourceFile`, `togetl:sourceFilename`,
and `togetl:dialect`, so a loader can group revisions of the same file.

Mapping tables live in `mappings/*.tsv` and are selected by name. Each table has
an `#entry` section mapping entry types to subject templates and RDF types, and a
`#field` section mapping headers to predicates, value parsers, and cardinality.
Rules with `entryType` `*` apply unless a more specific rule exists.

`vocab` exits non-zero when a mapping references an undefined term. Its report
has one row per term with `ok`, `undefined`, `proposed`, `unused`, `duplicate`,
`deprecated`, or `deprecated-in-use` status.

`import` exits 0 when clean (warnings do not change that), 2 when the TOGETLTSV
output was written but the source had syntax errors worth fixing (invalid IRIs,
unparseable or empty values), and 1 when it could not complete (usage, I/O, or a
TEF structure the reader could not parse past).
