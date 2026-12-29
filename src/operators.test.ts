import {
	assert,
	assertAlmostEquals,
	assertEquals,
	assertRejects,
	assertStrictEquals,
	assertThrows,
} from "@std/assert";
import { instantiateOperation, runOperations } from "./operators.ts";
import { parseOperationSpec } from "./operation-syntax.ts";
import {
	boundsOfObject3d,
	checkManifold,
	isSdfObject3d,
	isUnionObject3d,
	makeObject3d,
	makeObject3dFromPolygonLoops,
	type Object3D,
	polyhedronLeaves,
	trianglesOfObject3d,
} from "./object3d.ts";
import type { Triangle } from "./stl.ts";
import { boxPrism, prism } from "./testGeometry.ts";

const TRIANGLES: Triangle[] = [
	[[0, 0, 0], [1, 0, 0], [0, 1, 0]],
	[[0, 0, 0], [0, 1, 0], [0, 0, 1.5]],
];

// IMPLIED WINDING ORDER APPLIES HERE

const TETRAHEDRON: Triangle[] = [
	[[0, 0, 0], [0, 1, 0], [1, 0, 0]],
	[[0, 0, 0], [1, 0, 0], [0, 0, 1]],
	[[0, 0, 0], [0, 0, 1], [0, 1, 0]],
	[[1, 0, 0], [0, 1, 0], [0, 0, 1]],
];

const POCKET_OUTPUT = "store/obj/autofix";

/** A second box that overlaps the one from `boxPrism`. */
function shiftedBox(): ReturnType<typeof boxPrism> {
	return boxPrism().map((polygon) =>
		polygon.map((loop) =>
			loop.map(([x, y, z]): [number, number, number] => [x + 1, y, z])
		)
	);
}

Deno.test("crash throws with its message", async () => {
	await assertRejects(() => runOperations(["crash::boom"]), Error, "boom");
});

Deno.test("crash without a message uses the default", async () => {
	await assertRejects(
		() => runOperations(["crash"]),
		Error,
		"Crash operation invoked",
	);
});

Deno.test("crash accepts its message as a named parameter", async () => {
	await assertRejects(
		() => runOperations(["crash;message=a%20b"]),
		Error,
		"a b",
	);
});

Deno.test("crash rejects modifiers", async () => {
	await assertRejects(
		() => runOperations(["crash/x"]),
		Error,
		"takes no modifiers",
	);
});

Deno.test("rejects unknown operations", async () => {
	await assertRejects(
		() => runOperations(["bogus"]),
		Error,
		"Unknown operation: bogus",
	);
});

Deno.test("rejects unknown parameters and default values that have no target", async () => {
	await assertRejects(
		() => runOperations(["crash;nope=1"]),
		Error,
		"does not take parameter nope",
	);
	await assertRejects(
		() => runOperations(["crash;message=1::2"]),
		Error,
		"given both",
	);
});

Deno.test("checks all operations before running any", async () => {
	await assertRejects(
		() => runOperations(["crash::first", "bogus"]),
		Error,
		"Unknown operation: bogus",
	);
});

Deno.test("requires at least one operation", async () => {
	await assertRejects(() => runOperations([]), Error, "No operations given");
});

Deno.test("dup needs an object on the stack", async () => {
	await assertRejects(() => runOperations(["dup"]), Error, "stack is empty");
});

Deno.test("load requires a format modifier", async () => {
	await assertRejects(
		() => runOperations(["load::x.stl"]),
		Error,
		"takes stl, stl/bin, stl/text, obj, or obj/text",
	);
});

Deno.test("unknown formats are rejected", async () => {
	await assertRejects(
		() => runOperations(["load/xyz::x"]),
		Error,
		"takes stl, stl/bin, stl/text, obj, or obj/text, got xyz",
	);
});

Deno.test("binary OBJ is rejected", async () => {
	await assertRejects(
		() => runOperations(["load/obj/bin::x.mod"]),
		Error,
		"does not support binary OBJ",
	);
});

Deno.test("validate needs an object on the stack", async () => {
	await assertRejects(
		() => runOperations(["validate"]),
		Error,
		"stack is empty",
	);
});

Deno.test("simplify needs an object on the stack", async () => {
	await assertRejects(
		() => runOperations(["simplify"]),
		Error,
		"stack is empty",
	);
});

Deno.test("simplify takes no modifiers", async () => {
	await assertRejects(
		() => runOperations(["simplify/keep-unused"]),
		Error,
		"takes no modifiers",
	);
});

Deno.test("prune needs an object on the stack", async () => {
	await assertRejects(
		() => runOperations(["prune"]),
		Error,
		"stack is empty",
	);
});

Deno.test("prune takes no modifiers", async () => {
	await assertRejects(
		() => runOperations(["prune/x"]),
		Error,
		"takes no modifiers",
	);
});

Deno.test("store needs an object on the stack", async () => {
	await assertRejects(
		() => runOperations(["store/stl/bin::x.stl"]),
		Error,
		"stack is empty",
	);
});

Deno.test("instantiation checks arguments before any operation is applied", () => {
	assertThrows(
		() => instantiateOperation(parseOperationSpec("crash/x")),
		Error,
		"takes no modifiers",
	);
});

Deno.test("apply returns a new stack and leaves the stack it was given alone", async () => {
	const object = makeObject3d([TETRAHEDRON]);
	const before = [object];
	const after = await instantiateOperation(parseOperationSpec("dup")).apply(
		before,
	);
	assertEquals(before.length, 1);
	assertEquals(after.length, 2);
	assertStrictEquals(after[0], object);
	assertStrictEquals(after[1], object);
});

Deno.test("fix-polygons takes single-loop, convex, or triangles", async () => {
	await assertRejects(
		() => runOperations(["fix-polygons"]),
		Error,
		"fix-polygons takes single-loop, convex, or triangles",
	);
});

Deno.test("fix-polygons rejects unknown modifiers", async () => {
	await assertRejects(
		() => runOperations(["fix-polygons/quads"]),
		Error,
		"fix-polygons takes single-loop, convex, or triangles, got quads",
	);
});

Deno.test("fix-polygons needs an object on the stack", async () => {
	await assertRejects(
		() => runOperations(["fix-polygons/convex"]),
		Error,
		"stack is empty",
	);
});

Deno.test("simplify/single-loop-polygons is accepted, and other modifiers are not", async () => {
	const operation = instantiateOperation(
		parseOperationSpec("simplify/single-loop-polygons"),
	);
	assertEquals(typeof operation.apply, "function");
	assertThrows(
		() => instantiateOperation(parseOperationSpec("simplify/keep-unused")),
		Error,
		"takes no modifiers except single-loop-polygons, got keep-unused",
	);
});

Deno.test("autofix must follow a format", async () => {
	assertThrows(
		() => instantiateOperation(parseOperationSpec("store/autofix::x.obj")),
		Error,
		"takes stl, stl/bin, stl/text, obj, or obj/text, got no format",
	);
});

Deno.test("to-sdf defers the distances of the object it wraps", async () => {
	const object = makeObject3dFromPolygonLoops([boxPrism()]);
	const [sdf] = await instantiateOperation(parseOperationSpec("to-sdf"))
		.apply([object]);
	assert(isSdfObject3d(sdf));
	assertStrictEquals(sdf.from, object);
	assertEquals(sdf.offset, 0);
});

Deno.test("to-sdf takes no modifiers", async () => {
	assertThrows(
		() => instantiateOperation(parseOperationSpec("to-sdf/lazy")),
		Error,
		"takes no modifiers",
	);
});

Deno.test("expand and shrink need a positive distance", async () => {
	assertThrows(
		() => instantiateOperation(parseOperationSpec("expand")),
		Error,
		"expand needs a distance",
	);
	assertThrows(
		() => instantiateOperation(parseOperationSpec("expand::0")),
		Error,
		"expand distance must be positive",
	);
	assertThrows(
		() => instantiateOperation(parseOperationSpec("expand::not-a-number")),
		Error,
		"expand distance must be a number",
	);
	assertThrows(
		() => instantiateOperation(parseOperationSpec("shrink::-1")),
		Error,
		"shrink distance must be positive",
	);
	assertThrows(
		() => instantiateOperation(parseOperationSpec("expand/x::1")),
		Error,
		"takes no modifiers",
	);
});

Deno.test("expand and shrink accept an object that is not an SDF", async () => {
	const object = makeObject3dFromPolygonLoops([boxPrism()]);
	const expanded = await instantiateOperation(
		parseOperationSpec("expand::0.5"),
	)
		.apply([object]);
	const shrunk = await instantiateOperation(parseOperationSpec(
		"shrink;distance=0.25",
	)).apply([object]);
	assert(isSdfObject3d(expanded[0]));
	assert(isSdfObject3d(shrunk[0]));
	assertEquals(expanded[0].offset, 0.5);
	assertEquals(shrunk[0].offset, -0.25);
});

Deno.test("to-polyhedron needs a known modifier and a resolution", () => {
	assertThrows(
		() => instantiateOperation(parseOperationSpec("to-polyhedron")),
		Error,
		"to-polyhedron modifier must be one of exact, marching-cubes, exact-or-marching-cubes, marching-tetrahedrons, exact-or-marching-tetrahedrons, got none",
	);
	assertThrows(
		() =>
			instantiateOperation(
				parseOperationSpec("to-polyhedron/surface-nets"),
			),
		Error,
		", got surface-nets",
	);
	for (
		const modifier of [
			"marching-cubes",
			"exact-or-marching-cubes",
			"marching-tetrahedrons",
			"exact-or-marching-tetrahedrons",
		]
	) {
		assertThrows(
			() =>
				instantiateOperation(
					parseOperationSpec(`to-polyhedron/${modifier}`),
				),
			Error,
			"to-polyhedron needs a resolution",
		);
		assertThrows(
			() =>
				instantiateOperation(
					parseOperationSpec(`to-polyhedron/${modifier}::1`),
				),
			Error,
			"resolution must be at least 2",
		);
		assertThrows(
			() =>
				instantiateOperation(
					parseOperationSpec(`to-polyhedron/${modifier}::2.5`),
				),
			Error,
			"resolution must be an integer",
		);
	}
	assertThrows(
		() =>
			instantiateOperation(
				parseOperationSpec("to-polyhedron/exact::8"),
			),
		Error,
		"to-polyhedron/exact takes no resolution",
	);
});

Deno.test("exact and exact-or-* to-polyhedron modifiers leave one polyhedron alone", async () => {
	const object = makeObject3dFromPolygonLoops([boxPrism()]);
	for (
		const operation of [
			"to-polyhedron/exact",
			"to-polyhedron/exact-or-marching-cubes::8",
			"to-polyhedron/exact-or-marching-tetrahedrons::8",
		]
	) {
		const [result] = await instantiateOperation(
			parseOperationSpec(operation),
		).apply([object]);
		assertStrictEquals(result, object);
	}
});

Deno.test("sampling to-polyhedron modifiers sample even an exact polyhedron", async () => {
	const object = makeObject3dFromPolygonLoops([boxPrism()]);
	for (
		const op of [
			"to-polyhedron/marching-cubes::8",
			"to-polyhedron/marching-tetrahedrons::8",
		]
	) {
		const [result] = await instantiateOperation(
			parseOperationSpec(op),
		).apply([object]);
		assert(!isSdfObject3d(result));
		assert(!isUnionObject3d(result));
		assert(result !== object);
		checkManifold(result);
	}
});

Deno.test("to-polyhedron of an unchanging SDF returns its source when asked to be exact", async () => {
	const object = makeObject3dFromPolygonLoops([boxPrism()]);
	const [sdf] = await instantiateOperation(parseOperationSpec("to-sdf"))
		.apply([object]);
	for (
		const operation of [
			"to-polyhedron/exact",
			"to-polyhedron/exact-or-marching-cubes::8",
		]
	) {
		const [result] = await instantiateOperation(
			parseOperationSpec(operation),
		).apply([sdf]);
		assertStrictEquals(result, object);
	}
});

Deno.test("to-polyhedron/exact refuses a union or a moved SDF", async () => {
	const union = makeObject3dFromPolygonLoops([boxPrism(), shiftedBox()]);
	await assertRejects(
		() =>
			instantiateOperation(parseOperationSpec("to-polyhedron/exact"))
				.apply([union]),
		Error,
		"needs the object's current surface to already be one polyhedron",
	);
	const [expanded] = await instantiateOperation(
		parseOperationSpec("expand::0.1"),
	).apply([union]);
	await assertRejects(
		() =>
			instantiateOperation(parseOperationSpec("to-polyhedron/exact"))
				.apply([expanded]),
		Error,
		"needs the object's current surface to already be one polyhedron",
	);
});

Deno.test("to-polyhedron merges a union into one polyhedron", async () => {
	const union = makeObject3dFromPolygonLoops([boxPrism(), shiftedBox()]);
	assert(isUnionObject3d(union));
	for (
		const operation of [
			"to-polyhedron/marching-cubes::8",
			"to-polyhedron/exact-or-marching-cubes::8",
			"to-polyhedron/marching-tetrahedrons::8",
			"to-polyhedron/exact-or-marching-tetrahedrons::8",
		]
	) {
		const [result] = await instantiateOperation(
			parseOperationSpec(operation),
		).apply([union]);
		assert(!isSdfObject3d(result));
		assert(!isUnionObject3d(result));
		checkManifold(result);
	}
});

Deno.test("to-polyhedron/exact collapses unions of zero or one member", async () => {
	const box = makeObject3d([TETRAHEDRON]);
	const singleton: Object3D = {
		classRef: "tag:nuke24.net,2026-11:s38s39:UnionObject3D-v1",
		members: [box],
	};
	const nested: Object3D = {
		classRef: "tag:nuke24.net,2026-11:s38s39:UnionObject3D-v1",
		members: [
			{
				classRef: "tag:nuke24.net,2026-11:s38s39:UnionObject3D-v1",
				members: [singleton],
			},
		],
	};
	const empty: Object3D = {
		classRef: "tag:nuke24.net,2026-11:s38s39:UnionObject3D-v1",
		members: [],
	};
	const exact = instantiateOperation(
		parseOperationSpec("to-polyhedron/exact"),
	);
	for (const object of [singleton, nested]) {
		const [result] = await exact.apply([object]);
		assertStrictEquals(result, box);
	}
	const [emptyResult] = await exact.apply([empty]);
	assert(!isUnionObject3d(emptyResult));
	assertEquals(trianglesOfObject3d(emptyResult), []);
});

Deno.test("to-polyhedron samples an SDF that wraps a union", async () => {
	const union = makeObject3dFromPolygonLoops([boxPrism(), shiftedBox()]);
	const [sdf] = await instantiateOperation(parseOperationSpec("to-sdf"))
		.apply([union]);
	const [result] = await instantiateOperation(
		parseOperationSpec("to-polyhedron/exact-or-marching-cubes::8"),
	).apply([sdf]);
	assert(!isSdfObject3d(result));
	assert(!isUnionObject3d(result));
	checkManifold(result);
});

Deno.test("expand, then marching cubes or marching tetrahedrons, produces a manifold polyhedron", async () => {
	const object = makeObject3dFromPolygonLoops([boxPrism()]);
	for (const sampler of ["marching-cubes", "marching-tetrahedrons"]) {
		const stack = await runOperationsOnStack([
			"to-sdf",
			"expand::0.5",
			`to-polyhedron/${sampler}::8`,
		], [object]);
		assertEquals(stack.length, 1);
		const result = stack[0];
		assert(!isSdfObject3d(result));
		checkManifold(result);
		const bounds = boundsOfObject3d(result);
		assertAlmostEquals(bounds.min[0], -0.5, 0.13);
		assertAlmostEquals(bounds.max[0], 2.5, 0.13);
	}
});

Deno.test("shrinking a slender object to nothing converts to an empty polyhedron", async () => {
	const plate = makeObject3dFromPolygonLoops([
		prism([[0, 0], [4, 0], [4, 4], [0, 4]], 0.2),
	]);
	const stack = await runOperationsOnStack([
		"shrink::1",
		"to-polyhedron/exact-or-marching-cubes::8",
	], [plate]);
	const result = stack[0];
	assert(!isSdfObject3d(result));
	assert(!isUnionObject3d(result));
	assertEquals(trianglesOfObject3d(result), []);
});

Deno.test("polyhedron operations ask for a conversion of an SDF", async () => {
	const object = makeObject3dFromPolygonLoops([boxPrism()]);
	const sdf = await instantiateOperation(parseOperationSpec("to-sdf"))
		.apply([object]);
	assertThrows(
		() => polyhedronLeaves(sdf[0]),
		Error,
		"to-polyhedron/exact-or-marching-cubes::<resolution> (or exact-or-marching-tetrahedrons) first",
	);
});

/** Applies parsed operations to a given stack; `runOperations` always starts empty. */
async function runOperationsOnStack(
	args: string[],
	stack: readonly ReturnType<typeof makeObject3d>[],
): Promise<ReturnType<typeof makeObject3d>[]> {
	let current = stack;
	for (const arg of args) {
		current = await instantiateOperation(parseOperationSpec(arg))
			.apply(current);
	}
	return [...current];
}
