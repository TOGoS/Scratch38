import {
	assert,
	assertAlmostEquals,
	assertEquals,
	assertThrows,
} from "@std/assert";
import { fixPolygons } from "./fixPolygons.ts";
import {
	makeObject3dFromPolygonLoops,
	trianglesOfObject3d,
} from "./object3d.ts";
import type { Loop } from "./object3d.ts";
import type { Triangle, Vertex } from "./stl.ts";
import { boxPrism, uvSphere } from "./testGeometry.ts";
import { buildTriangleIndex } from "./triangleIndex.ts";

function trianglesOf(loops: Loop[][]): Triangle[] {
	return trianglesOfObject3d(
		fixPolygons(makeObject3dFromPolygonLoops([loops]), "triangles"),
	);
}

/** A repeatable pseudo-random sequence, so a failure can be reproduced. */
function randomPoints(
	count: number,
	min: number,
	max: number,
): Vertex[] {
	let state = 1;
	const next = () => {
		state = (state * 1664525 + 1013904223) % 4294967296;
		return state / 4294967296;
	};
	const points: Vertex[] = [];
	for (let i = 0; i < count; i++) {
		points.push([
			min + (max - min) * next(),
			min + (max - min) * next(),
			min + (max - min) * next(),
		]);
	}
	return points;
}

/**
 * The nearest distance by testing the plane projection and the three edges directly,
 * independently of how the index finds the closest point.
 */
function bruteDistanceSquared(
	point: Vertex,
	triangles: readonly Triangle[],
): number {
	let best = Infinity;
	for (const [a, b, c] of triangles) {
		best = Math.min(
			best,
			pointTriangleDistanceSquared(point, a, b, c),
		);
	}
	return best;
}

function pointTriangleDistanceSquared(
	point: Vertex,
	a: Vertex,
	b: Vertex,
	c: Vertex,
): number {
	const normal = cross(subtract(b, a), subtract(c, a));
	const normalSquared = dot(normal, normal);
	if (normalSquared > 0) {
		const t = dot(subtract(point, a), normal) / normalSquared;
		const projection = add(point, scale(normal, -t));
		if (insideTriangle(projection, a, b, c)) {
			return t * t * normalSquared;
		}
	}
	return Math.min(
		pointSegmentDistanceSquared(point, a, b),
		pointSegmentDistanceSquared(point, b, c),
		pointSegmentDistanceSquared(point, c, a),
	);
}

function insideTriangle(
	point: Vertex,
	a: Vertex,
	b: Vertex,
	c: Vertex,
): boolean {
	const normal = cross(subtract(b, a), subtract(c, a));
	const ab = dot(cross(subtract(b, a), subtract(point, a)), normal);
	const bc = dot(cross(subtract(c, b), subtract(point, b)), normal);
	const ca = dot(cross(subtract(a, c), subtract(point, c)), normal);
	return (ab >= 0 && bc >= 0 && ca >= 0) ||
		(ab <= 0 && bc <= 0 && ca <= 0);
}

function pointSegmentDistanceSquared(
	point: Vertex,
	a: Vertex,
	b: Vertex,
): number {
	const ab = subtract(b, a);
	const lengthSquared = dot(ab, ab);
	if (lengthSquared === 0) return distanceSquared(point, a);
	const t = Math.max(
		0,
		Math.min(1, dot(subtract(point, a), ab) / lengthSquared),
	);
	return distanceSquared(point, add(a, scale(ab, t)));
}

function distanceSquared(a: Vertex, b: Vertex): number {
	const offset = subtract(a, b);
	return dot(offset, offset);
}

function subtract(a: Vertex, b: Vertex): Vertex {
	return [a[0] - b[0], a[1] - b[1], a[2] - b[2]];
}

function add(a: Vertex, b: Vertex): Vertex {
	return [a[0] + b[0], a[1] + b[1], a[2] + b[2]];
}

function scale(a: Vertex, factor: number): Vertex {
	return [a[0] * factor, a[1] * factor, a[2] * factor];
}

function dot(a: Vertex, b: Vertex): number {
	return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
}

function cross(a: Vertex, b: Vertex): Vertex {
	return [
		a[1] * b[2] - a[2] * b[1],
		a[2] * b[0] - a[0] * b[2],
		a[0] * b[1] - a[1] * b[0],
	];
}

function assertMatchesBruteForce(
	triangles: readonly Triangle[],
	points: readonly Vertex[],
): void {
	const index = buildTriangleIndex(triangles);
	for (const point of points) {
		const nearest = index.nearest(point);
		const expected = bruteDistanceSquared(point, triangles);
		assert(
			nearest.triangle >= 0 && nearest.triangle < triangles.length,
			`nearest triangle ${nearest.triangle} is out of range`,
		);
		assertAlmostEquals(
			nearest.distanceSquared,
			expected,
			1e-9,
			`wrong distance at ${point}`,
		);
		assertAlmostEquals(
			distanceSquared(point, nearest.point),
			nearest.distanceSquared,
			1e-9,
			`reported point is not at the reported distance from ${point}`,
		);
	}
}

Deno.test("nearest agrees with brute force around a box", () => {
	const triangles = trianglesOf(boxPrism());
	assertMatchesBruteForce(triangles, [
		...randomPoints(200, -1, 3),
		// Points on faces, edges, corners, and inside.
		[1, 0.5, 0.5],
		[0, 0.5, 0.5],
		[2, 0.5, 0.5],
		[1, 0, 0.5],
		[1, 1, 0.5],
		[0, 0, 0],
		[2, 1, 1],
		[1, 0.5, 0],
		[1, 0.5, 1],
	]);
});

Deno.test("nearest agrees with brute force around an approximate sphere", () => {
	const triangles = trianglesOf(uvSphere(12, 24));
	assert(triangles.length > 500);
	assertMatchesBruteForce(triangles, randomPoints(300, -1.5, 1.5));
});

Deno.test("nearest agrees with brute force on a deep tree", () => {
	const triangles = trianglesOf(uvSphere(32, 64));
	assert(triangles.length > 3000);
	assertMatchesBruteForce(triangles, randomPoints(40, -1.5, 1.5));
});

Deno.test("a single triangle has an exact distance", () => {
	const triangle: Triangle = [[0, 0, 0], [2, 0, 0], [0, 2, 0]];
	const index = buildTriangleIndex([triangle]);
	const above = index.nearest([0, 0, 1]);
	assertEquals(above.triangle, 0);
	assertAlmostEquals(above.distanceSquared, 1);
	assertAlmostEquals(above.point[0], 0);
	assertAlmostEquals(above.point[1], 0);
	assertAlmostEquals(above.point[2], 0);
});

Deno.test("no triangles is an error", () => {
	const index = buildTriangleIndex([]);
	assertThrows(
		() => index.nearest([0, 0, 0]),
		Error,
		"no triangles",
	);
});
