import type { Triangle, Vertex } from "./stl.ts";

/**
 * Outward normals for deciding which side of a closed triangle mesh a point is on.
 *
 * The normal of the nearest triangle is not enough when the closest point lies on an edge or
 * vertex shared by several triangles: which triangle is nearest is then a tie. An angle-weighted
 * pseudonormal (Bærentzen and Aanæs) averages the incident faces so the sign stays correct.
 */
export interface Pseudonormals {
	/** The outward pseudonormal at a point that lies on the given triangle. */
	at(triangle: number, point: Vertex): Vertex;
}

type Feature =
	| { readonly kind: "face" }
	| { readonly kind: "edge"; readonly index: 0 | 1 | 2 }
	| { readonly kind: "vertex"; readonly index: 0 | 1 | 2 };
	
/** Barycentric coordinates this close to zero count as on the corresponding edge. */
const EDGE_EPSILON = 1e-9;

export function buildPseudonormals(
	triangles: readonly Triangle[],
): Pseudonormals {
	const vertexIndexes = new Map<string, number>();
	const vertexes: Vertex[] = [];
	const triangleVertexes: [number, number, number][] = triangles.map((
		[a, b, c],
	) => [vertexIndex(a), vertexIndex(b), vertexIndex(c)]);
	
	function vertexIndex(vertex: Vertex): number {
		const key = vertex.join(",");
		let index = vertexIndexes.get(key);
		if (index === undefined) {
			index = vertexes.length;
			vertexes.push(vertex);
			vertexIndexes.set(key, index);
		}
		return index;
	}
	
	const faceNormals = triangles.map(normalOf);
	const edgeSums = new Map<string, Vertex>();
	const vertexSums: Vertex[] = vertexes.map(() => [0, 0, 0]);
	
	for (let t = 0; t < triangles.length; t++) {
		const triangle = triangles[t];
		const indexes = triangleVertexes[t];
		const normal = faceNormals[t];
		for (let i = 0; i < 3; i++) {
			const j = (i + 1) % 3;
			const key = edgeKey(indexes[i], indexes[j]);
			const sum = edgeSums.get(key) ?? [0, 0, 0];
			addTo(sum, normal);
			edgeSums.set(key, sum);
			
			addTo(
				vertexSums[indexes[i]],
				scale(normal, angleAt(triangle, i)),
			);
		}
	}
	
	const vertexNormals = vertexSums.map(unitOrZero);
	const edgeNormals = new Map<string, Vertex>();
	for (const [key, sum] of edgeSums) {
		edgeNormals.set(key, unitOrZero(sum));
	}
	
	const localVertexNormals: [Vertex, Vertex, Vertex][] = [];
	const localEdgeNormals: [Vertex, Vertex, Vertex][] = [];
	for (let t = 0; t < triangles.length; t++) {
		const [ia, ib, ic] = triangleVertexes[t];
		localVertexNormals.push([
			vertexNormals[ia],
			vertexNormals[ib],
			vertexNormals[ic],
		]);
		const normal = faceNormals[t];
		localEdgeNormals.push([
			edgeNormals.get(edgeKey(ia, ib)) ?? normal,
			edgeNormals.get(edgeKey(ib, ic)) ?? normal,
			edgeNormals.get(edgeKey(ic, ia)) ?? normal,
		]);
	}
	
	return {
		at(triangleIndex: number, point: Vertex): Vertex {
			const [a, b, c] = triangles[triangleIndex];
			const feature = featureAt(point, a, b, c);
			if (feature.kind === "vertex") {
				return localVertexNormals[triangleIndex][feature.index];
			}
			if (feature.kind === "edge") {
				return localEdgeNormals[triangleIndex][feature.index];
			}
			return faceNormals[triangleIndex];
		},
	};
}

/**
 * Which part of a triangle a point is closest to, from its barycentric coordinates. Any
 * coordinate near zero puts the point on the opposite edge; two near zero put it at a vertex.
 */
function featureAt(
	point: Vertex,
	a: Vertex,
	b: Vertex,
	c: Vertex,
): Feature {
	const ab = subtract(b, a);
	const ac = subtract(c, a);
	const ap = subtract(point, a);
	const d00 = dot(ab, ab);
	const d01 = dot(ab, ac);
	const d11 = dot(ac, ac);
	const d20 = dot(ap, ab);
	const d21 = dot(ap, ac);
	const denominator = d00 * d11 - d01 * d01;
	if (denominator <= 0) return { kind: "face" };
	
	const bWeight = (d11 * d20 - d01 * d21) / denominator;
	const cWeight = (d00 * d21 - d01 * d20) / denominator;
	const aWeight = 1 - bWeight - cWeight;
	const onA = aWeight <= EDGE_EPSILON;
	const onB = bWeight <= EDGE_EPSILON;
	const onC = cWeight <= EDGE_EPSILON;
	const count = (onA ? 1 : 0) + (onB ? 1 : 0) + (onC ? 1 : 0);
	
	if (count >= 2) {
		if (!onA) return { kind: "vertex", index: 0 };
		if (!onB) return { kind: "vertex", index: 1 };
		return { kind: "vertex", index: 2 };
	}
	if (count === 0) return { kind: "face" };
	if (onC) return { kind: "edge", index: 0 }; // edge a-b
	if (onA) return { kind: "edge", index: 1 }; // edge b-c
	return { kind: "edge", index: 2 }; // edge c-a
}

/** The angle of the triangle at its `corner`th vertex. */
function angleAt(triangle: Triangle, corner: number): number {
	const a = triangle[corner];
	const b = triangle[(corner + 1) % 3];
	const c = triangle[(corner + 2) % 3];
	const ab = subtract(b, a);
	const ac = subtract(c, a);
	return Math.atan2(
		Math.sqrt(dot(cross(ab, ac), cross(ab, ac))),
		dot(ab, ac),
	);
}

function edgeKey(a: number, b: number): string {
	return a < b ? `${a},${b}` : `${b},${a}`;
}

function normalOf([a, b, c]: Triangle): Vertex {
	return unitOrZero(cross(subtract(b, a), subtract(c, a)));
}

function unitOrZero(vector: Vertex): Vertex {
	const length = Math.sqrt(dot(vector, vector));
	return length === 0 ? [0, 0, 0] : scale(vector, 1 / length);
}

function addTo(target: Vertex, value: Vertex): void {
	target[0] += value[0];
	target[1] += value[1];
	target[2] += value[2];
}

function subtract(a: Vertex, b: Vertex): Vertex {
	return [a[0] - b[0], a[1] - b[1], a[2] - b[2]];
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
