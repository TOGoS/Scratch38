import { assertEquals, assertThrows } from "@std/assert";
import { parseOperationSpec } from "./operation-syntax.ts";

Deno.test("parses a bare operation name", () => {
	assertEquals(parseOperationSpec("crash"), {
		name: "crash",
		modifiers: [],
		namedParams: new Map(),
		defaultValue: undefined,
	});
});

Deno.test("parses multi-part modifiers", () => {
	const spec = parseOperationSpec("store/stl/bin::out.stl");
	assertEquals(spec.name, "store");
	assertEquals(spec.modifiers, ["stl", "bin"]);
	assertEquals(spec.defaultValue, "out.stl");
});

Deno.test("keeps everything after the first double colon as the literal default value", () => {
	const spec = parseOperationSpec("load/stl::https://example.com/a::b");
	assertEquals(spec.defaultValue, "https://example.com/a::b");
	assertEquals(spec.namedParams.size, 0);
});

Deno.test("single colons in named parameter values are literal", () => {
	const spec = parseOperationSpec("op;url=https://example.com/a::payload");
	assertEquals(spec.namedParams.get("url"), "https://example.com/a");
	assertEquals(spec.defaultValue, "payload");
});

Deno.test("rejects a single-colon default value", () => {
	assertThrows(
		() => parseOperationSpec("store/stl:out.stl"),
		Error,
		'Use "::"',
	);
});

Deno.test("percent-decodes named parameter names and values", () => {
	const spec = parseOperationSpec("op;first%20name=a%3Bb;flag");
	assertEquals(
		spec.namedParams,
		new Map([["first name", "a;b"], ["flag", ""]]),
	);
});

Deno.test("rejects empty operation names and modifiers", () => {
	assertThrows(
		() => parseOperationSpec(""),
		Error,
		"Operation name is empty",
	);
	assertThrows(
		() => parseOperationSpec("::value"),
		Error,
		"Operation name is empty",
	);
	assertThrows(() => parseOperationSpec("load//x"), Error, "Empty modifier");
});

Deno.test("rejects duplicate named parameters", () => {
	assertThrows(
		() => parseOperationSpec("op;a=1;a=2"),
		Error,
		"given more than once",
	);
});
