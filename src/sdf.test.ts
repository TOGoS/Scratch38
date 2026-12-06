import {
	assert,
	assertAlmostEquals,
	assertEquals,
	assertStrictEquals,
	assertThrows,
} from "@std/assert";
import type { Object3D } from "./object3d.ts";
import {
	boundsOfObject3d,
	isSdfObject3d,
	makeObject3dFromPolygonLoops,
	polyhedronLeaves,
} from "./object3d.ts";
import { boxPrism } from "./testGeometry.ts";
import { makeSdfObject3d, offsetSdfObject3d, sdfOf } from "./sdf.ts";
import type { Vertex } from "./stl.ts";

function box(): Object3D {
	return makeObject3dFromPolygonLoops([boxPrism()]);
}

Deno.test("to-sdf keeps the object and defers its distances", () => {
	const object = box();
	const sdf = makeSdfObject3d(object);
	assert(isSdfObject3d(sdf));
	assertStrictEquals(sdf.from, object);
	assertEquals(sdf.distance, undefined);
	assertEquals(sdf.offset, 0);
});

Deno.test("to-sdf leaves an SDF alone", () => {
	const sdf = makeSdfObject3d(box());
	assertStrictEquals(makeSdfObject3d(sdf), sdf);
});

Deno.test("distances to a box are negative inside and positive outside", () => {
	const distance = sdfOf(makeSdfObject3d(box()));
	assertEquals(distance([1, 0.5, 0.5]), -0.5);
	assertEquals(distance([0, 0.5, 0.5]), 0);
	assertEquals(distance([3, 0.5, 0.5]), 1);
	assertAlmostEquals(
		distance([3, 2, 2]),
		Math.sqrt(3),
	);
});

Deno.test("expand moves the surface and its bounds outward", () => {
	const expanded = offsetSdfObject3d(box(), 0.5);
	assertEquals(expanded.offset, 0.5);
	assertEquals(sdfOf(expanded)([1, 0.5, 0.5]), -1);
	assertEquals(sdfOf(expanded)([2.5, 0.5, 0.5]), 0);
	assertEquals(sdfOf(expanded)([3, 0.5, 0.5]), 0.5);
	assertEquals(boundsOfObject3d(expanded), {
		min: [-0.5, -0.5, -0.5],
		max: [2.5, 1.5, 1.5],
	});
});

Deno.test("shrink moves the surface and its bounds inward", () => {
	const shrink = offsetSdfObject3d(box(), -0.25);
	assertEquals(shrink.offset, -0.25);
	assertEquals(sdfOf(shrink)([1, 0.5, 0.5]), -0.25);
	assertEquals(boundsOfObject3d(shrink), {
		min: [0.25, 0.25, 0.25],
		max: [1.75, 0.75, 0.75],
	});
});

Deno.test("repeated offsets add up", () => {
	const once = offsetSdfObject3d(box(), 0.5);
	const twice = offsetSdfObject3d(once, 0.25);
	assertEquals(twice.offset, 0.75);
	assertEquals(sdfOf(twice)([1, 0.5, 0.5]), -1.25);
	assertEquals(boundsOfObject3d(twice), {
		min: [-0.75, -0.75, -0.75],
		max: [2.75, 1.75, 1.75],
	});
});

Deno.test("expansion rounds convex corners", () => {
	const expanded = offsetSdfObject3d(box(), 0.5);
	// (2.5, 1.5, 1.5) is the expanded box's sharp corner; the offset surface
	// is a rounded box, so the corner is only the limit of the rounding.
	assertAlmostEquals(
		sdfOf(expanded)([2.5, 1.5, 1.5]),
		0.5 * Math.sqrt(3) - 0.5,
	);
	const onRoundedCorner: Vertex = [
		2 + 0.5 / Math.sqrt(3),
		1 + 0.5 / Math.sqrt(3),
		1 + 0.5 / Math.sqrt(3),
	];
	assertAlmostEquals(sdfOf(expanded)(onRoundedCorner), 0, 1e-9);
});

Deno.test("polyhedron operations reject SDFs", () => {
	const sdf = makeSdfObject3d(box());
	assertThrows(
		() => polyhedronLeaves(sdf),
		Error,
		"to-polyhedron/marching-cubes first",
	);
});
