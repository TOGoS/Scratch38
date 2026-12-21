# Contributing

This project is intentionally lightweight.
The main conventions are here so that generated agents and humans follow the same rules.

## Design principles

Aim for simplicity in API, then simplicity in implementation.

Whether something counts as an error and whether parsing gives up entirely are
orthogonal decisions. Fail fast when there is no easy way to continue. When
there is an obvious continuation -- a line or two of code, not machinery --
emit the error and keep parsing, so one run lists all the problems to fix in
the source file. `togetl import` exits 2 when it wrote output but noticed
syntax errors in the source material; soft warnings (an unrecognized header
such as `slt-file`, as-written legacy spellings, cardinality conflicts) do
not affect the exit code at all.

Known typos should be errors. Other unrecognized terms should be warnings.
Erroneous syntax (malformed TEF headers, unclosed drawers or blocks in Org,
etc.) is always reported as an error, whether or not parsing continues past
it; continuing is for letting the reader find the next error, not for
guessing the author's intent.

**Do** make an effort to provide clear and specific error messages
so that problems in the source material can be easily identified and corrected
(this is one reason we go out of our way to track line/column numbers through the entire process)
or parser rules can be adjusted to accomodate intentional variations.

## Versioning

Only bump versions when something nameable happened; changes that
affect neither output nor behavior need no bump - `-SNAPSHOT` already
means "moving target".

When bumping: `-SNAPSHOT` versions end in an ODD patch number. Even
patch numbers are reserved for tagged commits, so a version's parity
alone says whether provenance citing it can resolve to exactly one
commit.

Be sure to bump both in `pom.xml` *and* in `Version.java` (if applicable;
we may eventually change to derive it from `pom.xml` and remove the duplication).

## Documentation

Avoid redundant documentation -- it becomes confusing when things change.

Do not document implementation details in README or archived plan documents.

Code comments state the principle the code follows, not the history of
deciding it: avoid "round N" citations, decision dates, and ticket
references. A ticket citation is a time-bomb - done items get deleted
from TODO.org, and the settled rule must read self-explanarily even then
(deferred work belongs in TODO.org itself, with full sentences).
Archaeology lives in git history and commit messages. If a comment is
only meaningful with the story behind it, the comment needs rewriting
until the story *is* the comment.

The Java code itself is the canonical source of truth about the Java code.
Design decisions and the change-request backlog now live in the issue tracker / PR
discussion; there is no live PLAN.md or TODO.tef anymore (see `.archived-docs/`).

When in doubt, avoid cluttering README.
Notes about the current implementation, changes you have made, or changes you are planing
may go into DEVLOG.md under a header of the form "## <date> - <title> - <your name>"

## Java style

See [JAVASTYLE.md](./JAVASTYLE.md).

## Project notes and agent handoff

- Keep changes consistent with the architecture described in README.md
  and design / documentation principles indicated above.
- [AGENTS.md](./AGENTS.md) provides a reasonable primer for Clankers who
  are asked to contribute.

A good prompt to get your sessions primed:

> I would like you to internalize the information in AGENTS.md and perhaps do some extra reading on the side.
> I will then fork this conversation for new tasks in order to have the core information cached.

In VS Code, you can then `/fork My new pre-primed session` to have that info cached
and save some processing time.  OpenCode provides simialar facilities.

## Tooling

- The Java source tree is built, tested, and processed with `make` (see [Makefile](./Makefile)).
  `scripts/run-tests` runs the test suite with arguments.
- Use the project-local formatter for indentation-only cleanups rather than adding a heavy external dependency unless the project grows beyond its current size.
