import { assertAlmostEquals, assertEquals, assertThrows } from "@std/assert";
import type { Vertex } from "./stl.ts";
import {
	checkManifold,
	Loop,
	makeObject3dFromPolygonLoops,
	Object3D,
	polygonLoopsOfPolyhedron,
	polyhedronLeaves,
	trianglesOfObject3d,
} from "./object3d.ts";
import { fixPolygons } from "./fixPolygons.ts";
import { boxPrism, lPrism, pocketBox } from "./testGeometry.ts";

// --- Measurements --------------------------------------------------------

/** The loops of each face of an object, in order. */
function facesOf(object: Object3D): Loop[][] {
	return polyhedronLeaves(object).flatMap((leaf) =>
		polygonLoopsOfPolyhedron(leaf)
	);
}

/** Half the sum of cross products around each loop of a face: the face's vector area. Hole loops count with their own orientation. */
function vectorAreaOf(loops: Loop[]): Vertex {
	const sum: Vertex = [0, 0, 0];
	for (const loop of loops) {
		loop.forEach((a, i) => {
			const b = loop[(i + 1) % loop.length];
			sum[0] += a[1] * b[2] - a[2] * b[1];
			sum[1] += a[2] * b[0] - a[0] * b[2];
			sum[2] += a[0] * b[1] - a[1] * b[0];
		});
	}
	return [sum[0] / 2, sum[1] / 2, sum[2] / 2];
}

function totalVectorArea(object: Object3D): Vertex {
	const total: Vertex = [0, 0, 0];
	for (const face of facesOf(object)) {
		const v = vectorAreaOf(face);
		total[0] += v[0];
		total[1] += v[1];
		total[2] += v[2];
	}
	return total;
}

function totalArea(object: Object3D): number {
	return facesOf(object).reduce((sum, face) => {
		const [x, y, z] = vectorAreaOf(face);
		return sum + Math.hypot(x, y, z);
	}, 0);
}

/** Whether a single loop is convex, given its own normal. */
function isConvex(loop: Loop): boolean {
	const normal = vectorAreaOf([loop]);
	return loop.every((a, i) => {
		const b = loop[(i + 1) % loop.length];
		const c = loop[(i + 2) % loop.length];
		const e1 = [b[0] - a[0], b[1] - a[1], b[2] - a[2]];
		const e2 = [c[0] - b[0], c[1] - b[1], c[2] - b[2]];
		const cross = [
			e1[1] * e2[2] - e1[2] * e2[1],
			e1[2] * e2[0] - e1[0] * e2[2],
			e1[0] * e2[1] - e1[1] * e2[0],
		];
		return cross[0] * normal[0] + cross[1] * normal[1] +
				cross[2] * normal[2] >= -1e-9;
	});
}

function assertSameSurface(before: Object3D, after: Object3D): void {
	const a = totalVectorArea(before);
	const b = totalVectorArea(after);
	for (let i = 0; i < 3; i++) assertAlmostEquals(a[i], b[i], 1e-9);
	assertAlmostEquals(totalArea(before), totalArea(after), 1e-9);
	checkManifold(after);
}

// --- fixPolygons/single-loop ---------------------------------------------

Deno.test("single-loop: a face with a hole is split into faces with one loop each", () => {
	const input = makeObject3dFromPolygonLoops([pocketBox()]);
	assertEquals(facesOf(input).some((loops) => loops.length > 1), true);
	const output = fixPolygons(input, "single-loop");
	for (const loops of facesOf(output)) {
		assertEquals(loops.length, 1);
	}
	assertSameSurface(input, output);
});

Deno.test("single-loop: faces that already have one loop are left as they are", () => {
	const input = makeObject3dFromPolygonLoops([lPrism()]);
	const output = fixPolygons(input, "single-loop");
	assertEquals(facesOf(output).length, facesOf(input).length);
	assertSameSurface(input, output);
});

// --- fixPolygons/convex --------------------------------------------------

Deno.test("convex: every output face is convex and has one loop", () => {
	const input = makeObject3dFromPolygonLoops([lPrism()]);
	const output = fixPolygons(input, "convex");
	for (const loops of facesOf(output)) {
		assertEquals(loops.length, 1);
		assertEquals(isConvex(loops[0]), true);
	}
	assertSameSurface(input, output);
});

Deno.test("convex: faces that are already convex are left as they are", () => {
	const input = makeObject3dFromPolygonLoops([boxPrism()]);
	const output = fixPolygons(input, "convex");
	assertEquals(facesOf(output).length, facesOf(input).length);
	assertSameSurface(input, output);
});

Deno.test("convex: fixing twice changes nothing more", () => {
	const once = fixPolygons(
		makeObject3dFromPolygonLoops([lPrism()]),
		"convex",
	);
	const twice = fixPolygons(once, "convex");
	assertEquals(facesOf(twice).length, facesOf(once).length);
});

// --- fixPolygons/triangles -----------------------------------------------

Deno.test("triangles: every output face is a triangle", () => {
	const input = makeObject3dFromPolygonLoops([lPrism()]);
	const output = fixPolygons(input, "triangles");
	for (const loops of facesOf(output)) {
		assertEquals(loops.length, 1);
		assertEquals(loops[0].length, 3);
	}
	assertSameSurface(input, output);
});

Deno.test("triangles: a face with a hole becomes triangles", () => {
	const input = makeObject3dFromPolygonLoops([pocketBox()]);
	const output = fixPolygons(input, "triangles");
	for (const loops of facesOf(output)) {
		assertEquals(loops.length, 1);
		assertEquals(loops[0].length, 3);
	}
	assertSameSurface(input, output);
});

Deno.test("triangles: the result can be written as STL", () => {
	const output = fixPolygons(
		makeObject3dFromPolygonLoops([pocketBox()]),
		"triangles",
	);
	assertEquals(trianglesOfObject3d(output).length, facesOf(output).length);
});

Deno.test("triangles: fixing twice changes nothing more", () => {
	const once = fixPolygons(
		makeObject3dFromPolygonLoops([pocketBox()]),
		"triangles",
	);
	const twice = fixPolygons(once, "triangles");
	assertEquals(facesOf(twice).length, facesOf(once).length);
});

Deno.test("triangles: collinear vertexes shared with adjacent faces stay manifold", () => {
	const faces: Loop[][] = [
		[[[0, 0, 1], [1, 0, 1], [1, 2, 1], [0, 2, 1]]],
		[[[1, 0, 1], [2, 0, 1], [2, 2, 1], [1, 2, 1]]],
		[[[0, 0, 0], [0, 2, 0], [2, 2, 0], [2, 0, 0]]],
		[[[0, 0, 0], [2, 0, 0], [2, 0, 1], [1, 0, 1], [0, 0, 1]]],
		[[[2, 0, 0], [2, 2, 0], [2, 2, 1], [2, 0, 1]]],
		[[[1, 2, 1], [2, 2, 1], [2, 2, 0], [0, 2, 0], [0, 2, 1]]],
		[[[0, 2, 0], [0, 0, 0], [0, 0, 1], [0, 2, 1]]],
	];
	const input = makeObject3dFromPolygonLoops([faces]);
	checkManifold(input);
	assertSameSurface(input, fixPolygons(input, "triangles"));
	assertSameSurface(input, fixPolygons(input, "convex"));
	assertSameSurface(input, fixPolygons(input, "single-loop"));
});

Deno.test("triangles: tiny faces well below unit scale can still be triangulated", () => {
	const scale = 1e-6;
	const tinyPocket = pocketBox().map((loops) =>
		loops.map((loop) =>
			loop.map(([x, y, z]): Vertex => [x * scale, y * scale, z * scale])
		)
	);
	const input = makeObject3dFromPolygonLoops([tinyPocket]);
	const output = fixPolygons(input, "triangles");
	checkManifold(output);
});

Deno.test("triangles: hole bridging does not cut across the hole or through another vertex", () => {
	// The nearest outer vertex to the hole's rightmost corner (3, 1) is (0, 4); the line between
	// them runs right through the hole's interior and exits through its opposite corner (1, 3).
	const outer = [[-2, -4], [8, -4], [8, 8], [0, 4]];
	const hole = [[1, 1], [1, 3], [2.9, 3], [3, 1]];
	const at = (xy: number[][], z: number): Vertex[] =>
		xy.map(([x, y]): Vertex => [x, y, z]);
	const polygons: Loop[][] = [
		[at(outer, 1), at(hole, 1)],
		[at(outer, 0).reverse()],
		[at(hole, 0.5).reverse()],
	];
	outer.forEach((_, i) => {
		const j = (i + 1) % outer.length;
		polygons.push([[
			[outer[i][0], outer[i][1], 0],
			[outer[j][0], outer[j][1], 0],
			[outer[j][0], outer[j][1], 1],
			[outer[i][0], outer[i][1], 1],
		]]);
	});
	hole.forEach((_, i) => {
		const j = (i + 1) % hole.length;
		polygons.push([[
			[hole[i][0], hole[i][1], 0.5],
			[hole[j][0], hole[j][1], 0.5],
			[hole[j][0], hole[j][1], 1],
			[hole[i][0], hole[i][1], 1],
		]]);
	});
	const input = makeObject3dFromPolygonLoops([polygons]);
	checkManifold(input);
	assertSameSurface(input, fixPolygons(input, "triangles"));
	assertSameSurface(input, fixPolygons(input, "single-loop"));
});

Deno.test("triangles: two holes bridging to the same vertex pick the matching side of the first bridge", () => {
	const outer = [[0, 0], [5, 0], [8, 1], [7, 5], [0, 6]];
	const holes = [
		// Bridges first (maxX = 5.2, at (5.2, 1.8)) to (5, 0), splitting (5, 0) into two occurrences.
		[[4.2, 1.8], [4.2, 3], [5, 3], [5.2, 1.8]],
		// Bridges second (maxX = 5.1) from (5.1, 0.5), which lies to the right of the first bridge.
		[[4.6, 0.5], [4.6, 0.9], [5, 0.9], [5.1, 0.5]],
	];
	const at = (xy: number[][], z: number): Vertex[] =>
		xy.map(([x, y]): Vertex => [x, y, z]);
	const polygons: Loop[][] = [
		[at(outer, 1), ...holes.map((h) => at(h, 1))],
		[at(outer, 0).reverse()],
		...holes.map((h) => [at(h, 0.5).reverse()]),
	];
	outer.forEach((_, i) => {
		const j = (i + 1) % outer.length;
		polygons.push([[
			[outer[i][0], outer[i][1], 0],
			[outer[j][0], outer[j][1], 0],
			[outer[j][0], outer[j][1], 1],
			[outer[i][0], outer[i][1], 1],
		]]);
	});
	for (const h of holes) {
		h.forEach((_, i) => {
			const j = (i + 1) % h.length;
			polygons.push([[
				[h[i][0], h[i][1], 0.5],
				[h[j][0], h[j][1], 0.5],
				[h[j][0], h[j][1], 1],
				[h[i][0], h[i][1], 1],
			]]);
		});
	}
	const input = makeObject3dFromPolygonLoops([polygons]);
	checkManifold(input);
	assertSameSurface(input, fixPolygons(input, "triangles"));
	assertSameSurface(input, fixPolygons(input, "single-loop"));
});

// --- Errors --------------------------------------------------------------

Deno.test("fixPolygons rejects an unknown target", () => {
	assertThrows(
		() =>
			fixPolygons(
				makeObject3dFromPolygonLoops([boxPrism()]),
				"quads" as "convex",
			),
		Error,
		"unknown polygon fix",
	);
});
