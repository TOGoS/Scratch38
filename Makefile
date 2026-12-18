SHELL := bash
export TOGETL_ROOT := .

# Maven compiles the Java code; make drives it and runs the data-processing
# pipeline. The environment must already provide mvn + a JVM/JDK (1.8, or 9+
# which can target Java 8 via --release). We verify that shape and never
# fetch toolchains: provisioning belongs to the devcontainer, Nix, host
# package manager, etc. (S36CR-28)
MVN ?= mvn
JAVA ?= java
BUILD_SENTINEL := target/.maven-built

.DELETE_ON_ERROR:

.PHONY: all
all: out/.tests-ran out/vocab-report.tsv
	@echo '`make run-tests` to manually run tests again'

.PHONY: clean
clean:
	rm -rf out target

.PHONY: env-check
env-check:
	@command -v "$(MVN)" >/dev/null 2>&1 \
		|| { echo "togetl: '$(MVN)' not found on PATH; install Maven (see SETUP.md)" >&2; exit 1; }
	@command -v "$(JAVA)" >/dev/null 2>&1 \
		|| { echo "togetl: '$(JAVA)' not found on PATH; install a JDK (1.8, or 9+; see SETUP.md)" >&2; exit 1; }

# Demo fixtures are committed so builds are reproducible. They are
# syntax-fixed copies of owner corpus documents, curated for the test
# pipeline (format/dialect resolution never consults filenames or
# network state, so nothing else is needed).
DEMO_FIXTURES := fixtures/demo

MAPPINGS := $(shell find mappings -maxdepth 1 -name '*.tsv' ! -name '.#*' 2>/dev/null | sort)
VOCAB_FILES := $(shell find vocab -maxdepth 1 -name '*.tef' ! -name '.#*' 2>/dev/null | sort)
# '#*' exclusions: Emacs edit locks (.#File.java) match plain *.java globs
JAVA_SOURCES := $(shell find src/main/java src/test/java -name '*.java' ! -name '.#*' 2>/dev/null | sort)

# Maven keeps its own change tracking inside target/; the sentinel just gives
# the data-processing rules a file-level dependency to order against.
$(BUILD_SENTINEL): $(JAVA_SOURCES) pom.xml
	@$(MAKE) --no-print-directory env-check
	$(MVN) -q -B compile test-compile
	touch "$@"

TEST_CP := target/classes:target/test-classes:$$(cat target/classpath.txt)
RUN_TESTS := $(JAVA) -cp "$(TEST_CP)" net.nuke24.togetl.test.TestMain

out/.tests-ran: $(BUILD_SENTINEL)
	$(RUN_TESTS)
	mkdir -p "$(@D)"
	touch "$@"

# scripts/run-tests is the way to pass arguments to the test runner.
.PHONY: run-tests
run-tests: $(BUILD_SENTINEL)
	$(RUN_TESTS)

# Import reports are written alongside their TOGETLTSV output.
# Grouped targets (&:) need GNU Make 4.3 or later.
# The OpenSCADRenderings manifest (TSVFileManifestV1) rides along with the Parts TEF:
# --dialect=Parts reads the .manifest input through the part-rendering scan,
# adding <part> 3dparts:openscadRendering gateway-URL edges to the same stream (S36CR-44).
out/3DPrintingData.togetltsv out/3DPrintingData.report.tsv &: $(DEMO_FIXTURES)/3DPrintingData.tef $(DEMO_FIXTURES)/OpenSCADRenderings.manifest $(MAPPINGS) $(BUILD_SENTINEL)
	./togetl import --dialect=Parts \
		--derive-source-uri=bitprint \
		$(DEMO_FIXTURES)/3DPrintingData.tef $(DEMO_FIXTURES)/OpenSCADRenderings.manifest \
		--output="out/3DPrintingData.togetltsv" \
		--report="out/3DPrintingData.report.tsv"

out/namespaces.togetltsv: $(DEMO_FIXTURES)/namespaces.tef $(MAPPINGS) $(BUILD_SENTINEL)
	./togetl import --dialect=Namespaces \
		--derive-source-uri=bitprint \
		"$<" \
		--output="$@"

TOGETLTSV_INPUTS := out/3DPrintingData.togetltsv out/namespaces.togetltsv

out/vocab-report.tsv: $(TOGETLTSV_INPUTS) $(MAPPINGS) $(VOCAB_FILES) $(BUILD_SENTINEL)
	./togetl vocab --report="$@" \
		$(foreach f,$(TOGETLTSV_INPUTS),--input="$(f)")
