# Setup

What TOGETL needs, and how to get it on Debian or Alpine.

## What you need

| Component | Needed for | Debian 13 | Alpine |
| --- | --- | --- | --- |
| Maven | building the Java code | `maven` | `maven` |
| JDK 8, or any newer JDK | build, tests, CLI | `default-jdk-headless` | `openjdk17` |
| curl, ca-certificates | fetch scripts | apt | apk |
| uv | `scripts/format-java-indent.py` | not in apt; Astral's installer (below) | same installer |
| Upstream fixtures | optional, manual checks only | `scripts/fetch-fixtures.sh` | same |

`scripts/install-deps.sh --distro debian|alpine` installs the apt/apk rows.
It does not install uv.
`make` uses the committed `fixtures/demo/` documents rather than the upstream
fixtures. It needs GNU Make 4.3 or later.
Use `--dry-run` to print the commands without running them.

To install uv (not from apt; this is Astral's standalone installer, run as `curl | bash`):

```sh
curl -fsSL https://docs.astral.sh/uv/install.sh | bash
exec $SHELL                        # refresh PATH
uv --version
```

## Toolchain policy: verify, don't provision

`make` checks that `mvn` and `java` exist on `PATH` and fails with a pointer
to this file if they don't; it never downloads a JDK or Maven itself
(S36CR-28). Provisioning belongs to whatever hosts the checkout: the dev
container (`scripts/install-deps.sh --distro alpine` runs in its
`postCreateCommand`), Nix, a CI image, or the host package manager.

Maven compiles with Java 8 as the API/bytecode target either way:
`--release 8` when it runs on a JDK 9+, `-source/-target 1.8` on a JDK 8
(pom profiles). The compiled output therefore runs on 1.8-compatible JVMs
regardless of which JDK built it. `JAVA_HOME` need not be set unless you
want to select a specific JVM for Maven to run on.

## Debian quick start

```sh
scripts/install-deps.sh --distro debian
make
```

## Alpine quick start

```sh
scripts/install-deps.sh --distro alpine
make
```

## Checking the result

```sh
mvn --version                      # Maven present, and which JVM it runs on
java -version                      # any 1.8+ for running the CLI/tests
uv --version                       # only needed for the formatter
```
