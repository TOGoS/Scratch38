import { assert, assertAlmostEquals, assertEquals } from "@std/assert";
import type { Bounds } from "./object3d.ts";
import { checkManifold, EMPTY_BOUNDS, makeObject3d } from "./object3d.ts";
import { marchingCubes } from "./marchingCubes.ts";
import type { Triangle } from "./stl.ts";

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

Deno.test("marching cubes samples a sphere onto its surface", () => {
	const triangles = marchingCubes(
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

Deno.test("marching cubes surfaces are manifold", () => {
	const triangles = marchingCubes(sphereDistance, SPHERE_BOUNDS, 12);
	checkManifold(makeObject3d([triangles]));
});

Deno.test("marching cubes stays manifold on a thin feature and exact-zero grid corners", () => {
	// A thin rounded slab whose thickness is smaller than the grid step, and a box whose faces
	// lie directly on grid planes so many grid corners evaluate to 0.
	const slab = marchingCubes(
		([x, y, z]) =>
			Math.max(Math.hypot(x, y) - 0.8, Math.abs(z - 0.08 * x) - 0.09),
		SPHERE_BOUNDS,
		7,
	);
	assert(slab.length > 0);
	assert(volumeOf(slab) > 0);
	checkManifold(makeObject3d([slab]));
	
	const boxOnGrid = marchingCubes(
		([x, y, z]) => Math.max(Math.abs(x), Math.abs(y), Math.abs(z)) - 0.5,
		SPHERE_BOUNDS,
		4,
	);
	assert(boxOnGrid.length > 0);
	assert(volumeOf(boxOnGrid) > 0);
	checkManifold(makeObject3d([boxOnGrid]));
});

Deno.test("marching cubes stays manifold on curved saddle surfaces", () => {
	// Curved fields produce many ambiguous cube cases and interior diagonals to flip.
	const fields = [
		([x, y, z]: [number, number, number]) =>
			Math.hypot(Math.hypot(x, y) - 0.6, z) - 0.25,
		([x, y, z]: [number, number, number]) =>
			Math.max(
				Math.sin(4 * x) * Math.cos(4 * y) +
					Math.sin(4 * y) * Math.cos(4 * z) +
					Math.sin(4 * z) * Math.cos(4 * x),
				Math.hypot(x, y, z) - 0.85,
			),
	];
	for (const distance of fields) {
		for (const resolution of [7, 10, 13, 16]) {
			const triangles = marchingCubes(
				distance,
				SPHERE_BOUNDS,
				resolution,
			);
			assert(triangles.length > 0);
			assert(volumeOf(triangles) > 0);
			checkManifold(makeObject3d([triangles]));
		}
	}
});

Deno.test("marching cubes returns nothing for empty bounds", () => {
	assertEquals(
		marchingCubes(sphereDistance, {
			min: [0, 0, 0],
			max: [0, 0, 0],
		}, 8),
		[],
	);
});

Deno.test("marching cubes returns nothing for inverted bounds", () => {
	assertEquals(
		marchingCubes(sphereDistance, {
			min: [0, 0, 0],
			max: [1, 1, -1],
		}, 8),
		[],
	);
});

Deno.test("marching cubes returns nothing for EMPTY_BOUNDS", () => {
	assertEquals(marchingCubes(sphereDistance, EMPTY_BOUNDS, 8), []);
});
