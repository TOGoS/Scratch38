import { assertAlmostEquals } from "@std/assert";
import { buildPseudonormals } from "./pseudonormals.ts";
import type { Triangle, Vertex } from "./stl.ts";

const A: Vertex = [0, 0, 0];
const B: Vertex = [1, 0, 0];
const C: Vertex = [0, 1, 0];
const D: Vertex = [0, 0, 1];

/** A tetrahedron, with every face wound counter-clockwise from outside. */
const TETRAHEDRON: Triangle[] = [
	[A, C, B], // z = 0, normal (0, 0, -1)
	[A, B, D], // y = 0, normal (0, -1, 0)
	[A, D, C], // x = 0, normal (-1, 0, 0)
	[B, C, D], // normal (1, 1, 1) / sqrt(3)
];

function assertVertexAlmostEquals(
	actual: Vertex,
	expected: Vertex,
	tolerance = 1e-12,
): void {
	for (let axis = 0; axis < 3; axis++) {
		assertAlmostEquals(actual[axis], expected[axis], tolerance);
	}
}

function normalized(vector: Vertex): Vertex {
	const length = Math.hypot(...vector);
	return [vector[0] / length, vector[1] / length, vector[2] / length];
}

Deno.test("a point inside a face uses that face's normal", () => {
	const normals = buildPseudonormals(TETRAHEDRON);
	const centroid: Vertex = [1 / 3, 1 / 3, 0];
	assertVertexAlmostEquals(
		normals.at(0, centroid),
		[0, 0, -1],
	);
});

Deno.test("a point on an edge uses the sum of the adjacent face normals", () => {
	const normals = buildPseudonormals(TETRAHEDRON);
	const midpoint: Vertex = [0.5, 0, 0];
	const expected = normalized([0, -1, -1]);
	// The edge a-b belongs to the first two triangles, in different local positions.
	assertVertexAlmostEquals(normals.at(0, midpoint), expected);
	assertVertexAlmostEquals(normals.at(1, midpoint), expected);
});

Deno.test("a point at a vertex uses the angle-weighted normals", () => {
	const normals = buildPseudonormals(TETRAHEDRON);
	const vertexA: Vertex = [0, 0, 0];
	const expected = normalized([-1, -1, -1]);
	// Three right angles meet at a.
	for (const triangle of [0, 1, 2]) {
		assertVertexAlmostEquals(normals.at(triangle, vertexA), expected);
	}
	
	// At b the incident corner angles are 45, 45, and 60 degrees, so the
	// weighted sum is not the same as an equal average of the three normals.
	const vertexB: Vertex = [1, 0, 0];
	const weight45 = Math.PI / 4;
	const weight60 = Math.PI / 3;
	const weighted = normalized([
		weight60 / Math.sqrt(3),
		weight60 / Math.sqrt(3) - weight45,
		weight60 / Math.sqrt(3) - weight45,
	]);
	for (const triangle of [0, 1, 3]) {
		assertVertexAlmostEquals(normals.at(triangle, vertexB), weighted);
	}
});
