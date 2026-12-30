import { type Bounds, isEmptyBounds } from "./object3d.ts";
import type { Triangle, Vertex } from "./stl.ts";

const CORNERS: readonly Vertex[] = [
	[0, 0, 0],
	[1, 0, 0],
	[1, 1, 0],
	[0, 1, 0],
	[0, 0, 1],
	[1, 0, 1],
	[1, 1, 1],
	[0, 1, 1],
];

/**
 * Six tetrahedra covering a cube, all sharing the 0-6 body diagonal, listed in cyclic order.
 * Adjacent cubes share the same face diagonals, so cross-section segments on shared tetrahedron
 * faces meet along identical segments.
 */
const TETRAHEDRA: readonly (readonly [number, number, number, number])[] = [
	[0, 1, 2, 6],
	[0, 2, 3, 6],
	[0, 3, 7, 6],
	[0, 7, 4, 6],
	[0, 4, 5, 6],
	[0, 5, 1, 6],
];

/**
 * Samples a signed distance function on a cubic grid and returns the surface as triangles,
 * with vertexes counter-clockwise when viewed from outside, as this project requires.
 *
 * Each cube is split into six tetrahedra. Tetrahedra have only 3 inside/1 outside and 2 inside/2
 * outside cases (no saddle ambiguities like marching cubes), at the cost of more triangles.
 *
 * `resolution` is the number of cells along the longest axis of the bounds. The grid is
 * padded by one cell on every side so that the surface does not touch its edge.
 */
export function marchingTetrahedrons(
	distance: (point: Vertex) => number,
	bounds: Bounds,
	resolution: number,
): Triangle[] {
	if (isEmptyBounds(bounds)) return [];
	const extent: Vertex = [
		bounds.max[0] - bounds.min[0],
		bounds.max[1] - bounds.min[1],
		bounds.max[2] - bounds.min[2],
	];
	const longest = Math.max(extent[0], extent[1], extent[2]);
	if (!(longest > 0)) return [];
	const step = longest / resolution;
	const start: Vertex = [
		bounds.min[0] - step,
		bounds.min[1] - step,
		bounds.min[2] - step,
	];
	const counts: [number, number, number] = [
		Math.ceil(extent[0] / step) + 3,
		Math.ceil(extent[1] / step) + 3,
		Math.ceil(extent[2] / step) + 3,
	];
	
	const values = new Float64Array(counts[0] * counts[1] * counts[2]);
	const valueIndex = (i: number, j: number, k: number): number =>
		(i * counts[1] + j) * counts[2] + k;
	// Offset the whole field by a small positive amount instead of evaluating at 0. Keeping
	// every sample strictly non-zero means cross-sections never pass through corners: two tets
	// sharing a face always cut it along the exact same segment (so every directed edge pairs
	// with its reverse), and cut points never collapse onto grid corners. The offset is 1e-3 of
	// a cell rather than machine epsilon so that the shifted surface stays clear of the grid
	// plane by far more than float32 precision; a 1e-9 offset vanishes under float32 STL
	// rounding and merges neighboring vertices into non-manifold corners. A uniform offset
	// moves the surface smoothly, unlike clamping near-zero samples to a constant, which
	// creates a plateau around grid corners and produces sliver triangles where the plateau
	// ends.
	const zeroTolerance = 1e-3 * step;
	for (let i = 0; i < counts[0]; i++) {
		for (let j = 0; j < counts[1]; j++) {
			for (let k = 0; k < counts[2]; k++) {
				const d = distance(gridPoint(start, step, [i, j, k])) +
					zeroTolerance;
				values[valueIndex(i, j, k)] = d === 0 ? Number.MIN_VALUE : d;
			}
		}
	}
	
	const vertexPositions = new Map<string, Vertex>();
	const vertexOnEdge = (
		fromCorner: number,
		toCorner: number,
		cell: readonly [number, number, number],
	): Vertex => {
		const a = cellCorner(cell, CORNERS[fromCorner]);
		const b = cellCorner(cell, CORNERS[toCorner]);
		// The same grid edge is reached from several cells and tetrahedra. Order its endpoints
		// canonically so that every cell interpolates to exactly the same point.
		const [first, second] = comparePoints(a, b) < 0 ? [a, b] : [b, a];
		const key = `${first.join(",")}|${second.join(",")}`;
		const cached = vertexPositions.get(key);
		if (cached !== undefined) return cached;
		const firstValue = values[valueIndex(first[0], first[1], first[2])];
		const secondValue = values[valueIndex(second[0], second[1], second[2])];
		let t = firstValue / (firstValue - secondValue);
		// Push cut points that are extremely close to a grid corner away from it by a small,
		// fixed fraction of a cell. A crossing that lands within float32 precision of a grid
		// corner can round onto that corner in a binary STL, merging distinct edges; keeping a
		// small margin preserves edge identity while barely moving the surface.
		const EDGE_MARGIN = 1 / 256;
		if (t < EDGE_MARGIN) t = EDGE_MARGIN;
		if (t > 1 - EDGE_MARGIN) t = 1 - EDGE_MARGIN;
		const position: Vertex = [
			start[0] + (first[0] + t * (second[0] - first[0])) * step,
			start[1] + (first[1] + t * (second[1] - first[1])) * step,
			start[2] + (first[2] + t * (second[2] - first[2])) * step,
		];
		vertexPositions.set(key, position);
		return position;
	};
	
	const triangles: Triangle[] = [];
	// IMPLIED WINDING ORDER APPLIES HERE
	const addTriangle = (a: Vertex, b: Vertex, c: Vertex): void => {
		if (sameVertex(a, b) || sameVertex(b, c) || sameVertex(a, c)) return;
		triangles.push([a, b, c]);
	};
	
	for (let i = 0; i < counts[0] - 1; i++) {
		for (let j = 0; j < counts[1] - 1; j++) {
			for (let k = 0; k < counts[2] - 1; k++) {
				const cell: [number, number, number] = [i, j, k];
				for (const tet of TETRAHEDRA) {
					const tetValues = tet.map((corner) => {
						const [dx, dy, dz] = CORNERS[corner];
						return values[valueIndex(i + dx, j + dy, k + dz)];
					});
					emitTetrahedron(
						tet,
						tetValues,
						(fromLocal, toLocal) =>
							vertexOnEdge(tet[fromLocal], tet[toLocal], cell),
						addTriangle,
					);
				}
			}
		}
	}
	return triangles;
}

function emitTetrahedron(
	tet: readonly [number, number, number, number],
	values: readonly number[],
	edgeVertex: (fromLocal: number, toLocal: number) => Vertex,
	addTriangle: (a: Vertex, b: Vertex, c: Vertex) => void,
): void {
	// Bit i set when corner i is inside (negative distance).
	let caseIndex = 0;
	for (let i = 0; i < 4; i++) {
		if (values[i] < 0) caseIndex |= 1 << i;
	}
	if (caseIndex === 0 || caseIndex === 15) return;
	
	const inside: number[] = [];
	const outside: number[] = [];
	for (let i = 0; i < 4; i++) {
		((caseIndex & (1 << i)) !== 0 ? inside : outside).push(i);
	}
	
	// Direction from the inside corners' centroid to the outside corners' centroid, used to
	// orient triangles outward (away from the negative region, toward the positive region).
	// IMPLIED WINDING ORDER APPLIES HERE
	const centerOf = (indices: readonly number[]): Vertex => {
		const sum: Vertex = [0, 0, 0];
		for (const index of indices) {
			const corner = CORNERS[tet[index]];
			sum[0] += corner[0] / indices.length;
			sum[1] += corner[1] / indices.length;
			sum[2] += corner[2] / indices.length;
		}
		return sum;
	};
	const outwardDir = subtract(centerOf(outside), centerOf(inside));
	
	if (inside.length === 1) {
		const i0 = inside[0];
		const [o0, o1, o2] = outside as [number, number, number];
		emitOriented(
			[edgeVertex(i0, o0), edgeVertex(i0, o1), edgeVertex(i0, o2)],
			outwardDir,
			addTriangle,
		);
	} else if (outside.length === 1) {
		const o0 = outside[0];
		const [i0, i1, i2] = inside as [number, number, number];
		emitOriented(
			[edgeVertex(i0, o0), edgeVertex(i1, o0), edgeVertex(i2, o0)],
			outwardDir,
			addTriangle,
		);
	} else {
		// Two inside, two outside: a quad whose vertices in order around the cut are
		// i0-o0, i0-o1, i1-o1, i1-o0. Orient both halves from the combined quad normal so
		// a slightly non-planar quad never gives its halves opposite windings.
		const [i0, i1] = inside as [number, number];
		const [o0, o1] = outside as [number, number];
		const p00 = edgeVertex(i0, o0);
		const p01 = edgeVertex(i0, o1);
		const p11 = edgeVertex(i1, o1);
		const p10 = edgeVertex(i1, o0);
		const n1 = cross(subtract(p01, p00), subtract(p11, p00));
		const n2 = cross(subtract(p11, p00), subtract(p10, p00));
		const normal: Vertex = [n1[0] + n2[0], n1[1] + n2[1], n1[2] + n2[2]];
		// IMPLIED WINDING ORDER APPLIES HERE
		if (dot(normal, outwardDir) < 0) {
			addTriangle(p00, p11, p01);
			addTriangle(p00, p10, p11);
		} else {
			addTriangle(p00, p01, p11);
			addTriangle(p00, p11, p10);
		}
	}
}

function emitOriented(
	[a, b, c]: Triangle,
	outwardDir: Vertex,
	addTriangle: (a: Vertex, b: Vertex, c: Vertex) => void,
): void {
	const n = cross(subtract(b, a), subtract(c, a));
	// IMPLIED WINDING ORDER APPLIES HERE
	if (dot(n, outwardDir) >= 0) {
		addTriangle(a, b, c);
	} else {
		addTriangle(a, c, b);
	}
}

function cellCorner(
	cell: readonly [number, number, number],
	corner: Vertex,
): [number, number, number] {
	return [cell[0] + corner[0], cell[1] + corner[1], cell[2] + corner[2]];
}

function comparePoints(
	a: readonly [number, number, number],
	b: readonly [number, number, number],
): number {
	for (let i = 0; i < 3; i++) {
		if (a[i] !== b[i]) return a[i] - b[i];
	}
	return 0;
}

function sameVertex(a: Vertex, b: Vertex): boolean {
	return a[0] === b[0] && a[1] === b[1] && a[2] === b[2];
}

function gridPoint(
	start: Vertex,
	step: number,
	point: readonly [number, number, number],
): Vertex {
	return [
		start[0] + point[0] * step,
		start[1] + point[1] * step,
		start[2] + point[2] * step,
	];
}

function subtract(a: Vertex, b: Vertex): Vertex {
	return [a[0] - b[0], a[1] - b[1], a[2] - b[2]];
}

function cross(a: Vertex, b: Vertex): Vertex {
	return [
		a[1] * b[2] - a[2] * b[1],
		a[2] * b[0] - a[0] * b[2],
		a[0] * b[1] - a[1] * b[0],
	];
}

function dot(a: Vertex, b: Vertex): number {
	return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
}
