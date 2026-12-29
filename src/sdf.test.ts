import {
	assert,
	assertAlmostEquals,
	assertEquals,
	assertStrictEquals,
	assertThrows,
} from "@std/assert";
import type { Loop, Object3D } from "./object3d.ts";
import {
	boundsOfObject3d,
	checkManifold,
	EMPTY_BOUNDS,
	isSdfObject3d,
	isUnionObject3d,
	makeObject3d,
	makeObject3dFromPolygonLoops,
	polyhedronLeaves,
} from "./object3d.ts";
import { marchingCubes } from "./marchingCubes.ts";
import {
	boxPrism,
	lPrism,
	pocketBox,
	prism,
	uvSphere,
} from "./testGeometry.ts";
import { makeSdfObject3d, offsetSdfObject3d, sdfOf } from "./sdf.ts";
import type { Vertex } from "./stl.ts";

function box(): Object3D {
	return makeObject3dFromPolygonLoops([boxPrism()]);
}

function sphere(): Object3D {
	return makeObject3dFromPolygonLoops([uvSphere(16, 32)]);
}

function shiftedLoops(loops: Loop[][], dx: number): Loop[][] {
	return loops.map((polygon) =>
		polygon.map((loop) => loop.map(([x, y, z]): Vertex => [x + dx, y, z]))
	);
}

/**
 * Offsets an object, samples its SDF into a polyhedron with marching cubes, and
 * checks that the new SDF agrees with the old one about what is inside and outside.
 * Points close to the sampled surface are skipped, since marching cubes only
 * approximates the surface.
 */
function assertRoundTripKeepsSigns(
	object: Object3D,
	distance: number,
	samples: readonly Vertex[],
): void {
	const expanded = offsetSdfObject3d(object, distance);
	const original = sdfOf(expanded);
	const bounds = boundsOfObject3d(expanded);
	assert(bounds !== undefined);
	const roundTripped = makeObject3d([
		marchingCubes(original, bounds, 16),
	]);
	checkManifold(roundTripped);
	const roundTripDistance = sdfOf(makeSdfObject3d(roundTripped));
	for (const point of samples) {
		const expected = original(point);
		assert(
			Math.abs(expected) > 0.2,
			`sample ${point} is too close to the surface`,
		);
		assertEquals(Math.sign(roundTripDistance(point)), Math.sign(expected));
	}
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

Deno.test("distances to an approximate sphere follow its surface", () => {
	const distance = sdfOf(makeSdfObject3d(sphere()));
	assert(distance([0, 0, 0]) < -0.9);
	assert(distance([0.5, 0.5, 0.5]) < 0);
	assert(distance([1.5, 0, 0]) > 0.3);
	assert(distance([0, 1.5, 0]) > 0.3);
	assert(distance([0, 0, 1.5]) > 0.3);
	// The poles and the first vertex on the equator are exact vertices.
	assertAlmostEquals(distance([0, 1, 0]), 0);
	assertAlmostEquals(distance([1, 0, 0]), 0);
});

Deno.test("a union is as far away as its nearest member", () => {
	const object = makeObject3dFromPolygonLoops([
		boxPrism(),
		shiftedLoops(boxPrism(), 4),
	]);
	assert(isUnionObject3d(object));
	const distance = sdfOf(makeSdfObject3d(object));
	assertEquals(distance([1, 0.5, 0.5]), -0.5);
	assertEquals(distance([5, 0.5, 0.5]), -0.5);
	assertEquals(distance([3, 0.5, 0.5]), 1);
	assertEquals(distance([2.5, 0.5, 0.5]), 0.5);
	assertEquals(distance([3.5, 0.5, 0.5]), 0.5);
	assertEquals(distance([0, 0.5, 0.5]), 0);
	assertEquals(distance([6, 0.5, 0.5]), 0);
});

Deno.test("signs are right on the concave edges of an L prism", () => {
	const distance = sdfOf(
		makeSdfObject3d(makeObject3dFromPolygonLoops([lPrism()])),
	);
	// (0.99, 0.99) is inside, with the concave edge at (1, 1) as its nearest feature.
	assert(distance([0.99, 0.99, 0.5]) < 0);
	// The same spot in the notch is outside.
	assert(distance([1.01, 1.01, 0.5]) > 0);
	// Ordinary inside and outside points.
	assert(distance([0.5, 0.5, 0.5]) < 0);
	assert(distance([1.5, 0.5, 0.5]) < 0);
	assert(distance([0.5, 1.5, 0.5]) < 0);
	assert(distance([1.5, 1.5, 0.5]) > 0);
	assert(distance([0.5, 0.5, 1.5]) > 0);
});

Deno.test("signs are right inside a box with a pocket", () => {
	const distance = sdfOf(
		makeSdfObject3d(makeObject3dFromPolygonLoops([pocketBox()])),
	);
	assert(distance([0.25, 0.25, 0.75]) < 0); // solid corner
	assert(distance([1, 1, 0.75]) > 0); // middle of the pocket
	assert(distance([0.51, 1, 0.75]) > 0); // just inside the pocket wall
	assert(distance([0.49, 1, 0.75]) < 0); // just outside the pocket wall
	assert(distance([1, 1, 0.49]) < 0); // material under the pocket floor
});

Deno.test("a box keeps its inside and outside through an SDF round trip", () => {
	assertRoundTripKeepsSigns(box(), 0.25, [
		[1, 0.5, 0.5],
		[0.5, 0.5, 0.5],
		[3, 0.5, 0.5],
		[2.6, 1.6, 1.6],
		[-0.5, 0.5, 0.5],
		[2.5, 0.5, 0.5],
	]);
});

Deno.test("a sphere keeps its inside and outside through an SDF round trip", () => {
	assertRoundTripKeepsSigns(sphere(), 0.2, [
		[0, 0, 0],
		[0.5, 0, 0],
		[0.8, 0, 0],
		[1.5, 0, 0],
		[0, 1.5, 0],
		[1.3, 1.3, 1.3],
	]);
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

Deno.test("shrinking past an object's thinnest axis leaves empty bounds", () => {
	const plate = makeObject3dFromPolygonLoops([
		prism([[0, 0], [4, 0], [4, 4], [0, 4]], 0.2),
	]);
	const shrunk = offsetSdfObject3d(plate, -1);
	assertStrictEquals(boundsOfObject3d(shrunk), EMPTY_BOUNDS);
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
		"to-polyhedron/exact-or-marching-cubes::<resolution> (or exact-or-marching-tetrahedrons) first",
	);
});
