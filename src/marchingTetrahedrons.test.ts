import { assert, assertAlmostEquals, assertEquals } from "@std/assert";
import type { Bounds } from "./object3d.ts";
import {
	checkManifold,
	EMPTY_BOUNDS,
	makeObject3d,
	pruneObject3d,
} from "./object3d.ts";
import { marchingCubes } from "./marchingCubes.ts";
import { marchingTetrahedrons } from "./marchingTetrahedrons.ts";
import { formatStlBinary, parseStl, type Triangle } from "./stl.ts";
import { simplifyObject3d } from "./simplify.ts";

const SPHERE_BOUNDS: Bounds = {
	min: [-1, -1, -1],
	max: [1, 1, 1],
};

function sphereDistance([x, y, z]: [number, number, number]): number {
	return Math.hypot(x, y, z) - 1;
}

function volumeOf(triangles: readonly Triangle[]): number {
	let volume = 0;
	for (const [a, b, c] of triangles) {
		volume += (
			a[0] * (b[1] * c[2] - b[2] * c[1]) -
			a[1] * (b[0] * c[2] - b[2] * c[0]) +
			a[2] * (b[0] * c[1] - b[1] * c[0])
		) / 6;
	}
	return volume;
}

Deno.test("marching tetrahedrons samples a sphere onto its surface", () => {
	const triangles = marchingTetrahedrons(
		sphereDistance,
		SPHERE_BOUNDS,
		16,
	);
	assert(triangles.length > 0);
	for (const triangle of triangles) {
		for (const vertex of triangle) {
			assertAlmostEquals(Math.hypot(...vertex), 1, 0.06);
		}
	}
	// Counter-clockwise-from-outside triangles have positive signed volume.
	assertAlmostEquals(volumeOf(triangles), 4 * Math.PI / 3, 0.6);
});

Deno.test("marching tetrahedrons surfaces are manifold", () => {
	const triangles = marchingTetrahedrons(sphereDistance, SPHERE_BOUNDS, 12);
	checkManifold(makeObject3d([triangles]));
});

Deno.test("marching tetrahedrons stays manifold on a thin feature and exact-zero grid corners", () => {
	// A thin rounded slab whose thickness is smaller than the grid step, and a box whose faces
	// lie directly on grid planes so many grid corners evaluate to 0.
	const slab = marchingTetrahedrons(
		([x, y, z]) =>
			Math.max(Math.hypot(x, y) - 0.8, Math.abs(z - 0.08 * x) - 0.09),
		SPHERE_BOUNDS,
		7,
	);
	assert(slab.length > 0);
	assert(volumeOf(slab) > 0);
	checkManifold(makeObject3d([slab]));
	
	const boxOnGrid = marchingTetrahedrons(
		([x, y, z]) => Math.max(Math.abs(x), Math.abs(y), Math.abs(z)) - 0.5,
		SPHERE_BOUNDS,
		4,
	);
	assert(boxOnGrid.length > 0);
	assert(volumeOf(boxOnGrid) > 0);
	checkManifold(makeObject3d([boxOnGrid]));
});

Deno.test("marching tetrahedrons flat faces on grid planes survive binary STL rounding and simplify", () => {
	// Bounds and flat faces chosen so internal grid planes land exactly on the box's faces
	// (hundreds of exact-zero samples), on coordinates large enough for float32 rounding to matter.
	const bounds: Bounds = {
		min: [-59, -20.899999618530273, -1.8499999940395355],
		max: [59, 20.899999618530273, 39.94999694824219],
	};
	const boxDistance = ([x, y, z]: [number, number, number]): number =>
		Math.max(Math.abs(x) - 55, Math.abs(y) - 15, Math.abs(z - 19) - 19);
	for (const resolution of [8, 12, 20]) {
		const triangles = marchingTetrahedrons(boxDistance, bounds, resolution);
		checkManifold(makeObject3d([triangles]));
		const reloaded = makeObject3d([parseStl(formatStlBinary(triangles))]);
		checkManifold(reloaded);
	}
	const simplified = pruneObject3d(
		simplifyObject3d(
			makeObject3d([marchingTetrahedrons(boxDistance, bounds, 12)]),
			{ singleLoopPolygons: false },
		),
	);
	checkManifold(simplified);
});

Deno.test("marching tetrahedrons returns nothing for empty bounds", () => {
	assertEquals(
		marchingTetrahedrons(sphereDistance, {
			min: [0, 0, 0],
			max: [0, 0, 0],
		}, 8),
		[],
	);
});

Deno.test("marching tetrahedrons returns nothing for inverted bounds", () => {
	assertEquals(
		marchingTetrahedrons(sphereDistance, {
			min: [0, 0, 0],
			max: [1, 1, -1],
		}, 8),
		[],
	);
});

Deno.test("marching tetrahedrons returns nothing for EMPTY_BOUNDS", () => {
	assertEquals(marchingTetrahedrons(sphereDistance, EMPTY_BOUNDS, 8), []);
});

Deno.test("marching tetrahedrons and marching cubes agree on volume", () => {
	const cubes = marchingCubes(sphereDistance, SPHERE_BOUNDS, 10);
	const tets = marchingTetrahedrons(sphereDistance, SPHERE_BOUNDS, 10);
	checkManifold(makeObject3d([cubes]));
	checkManifold(makeObject3d([tets]));
	assertAlmostEquals(volumeOf(tets), volumeOf(cubes), 0.2);
	// MT decomposes each cube into 6 tetrahedra; it usually emits more triangles.
	assert(tets.length >= cubes.length);
});
