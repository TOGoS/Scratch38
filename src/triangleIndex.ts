import type { Triangle, Vertex } from "./stl.ts";

/** The result of a nearest-point query against a `TriangleIndex`. */
export interface NearestTriangle {
	/** Index into the triangles the index was built from. */
	readonly triangle: number;
	/** The point of that triangle closest to the query point. */
	readonly point: Vertex;
	/** The squared distance from the query point to `point`. */
	readonly distanceSquared: number;
}

/**
 * Triangles arranged in a bounding volume hierarchy, for repeated nearest-point queries.
 *
 * The hierarchy is built once and reused. Each query walks only the boxes that could hold a
 * closer triangle than the best one found so far, which turns distance lookups against a large
 * mesh into a small number of triangle tests. It is derived state: nothing here is serialized.
 */
export interface TriangleIndex {
	nearest(point: Vertex): NearestTriangle;
}

interface Node {
	min: Vertex;
	max: Vertex;
	/** Leaf: the range of `order` holding its triangles. Internal: unused. */
	start: number;
	count: number;
	/** Child node indexes, or -1 for a leaf. */
	left: number;
	right: number;
}

/** Leaves hold at most this many triangles. Small enough for tight boxes, large enough to prune well. */
const LEAF_TRIANGLES = 8;

export function buildTriangleIndex(
	triangles: readonly Triangle[],
): TriangleIndex {
	const centroids = triangles.map(centroidOf);
	const order = triangles.map((_, index) => index);
	const nodes: Node[] = [];
	
	function buildNode(start: number, count: number): number {
		const min: Vertex = [Infinity, Infinity, Infinity];
		const max: Vertex = [-Infinity, -Infinity, -Infinity];
		for (let i = start; i < start + count; i++) {
			for (const vertex of triangles[order[i]]) {
				for (let axis = 0; axis < 3; axis++) {
					if (vertex[axis] < min[axis]) min[axis] = vertex[axis];
					if (vertex[axis] > max[axis]) max[axis] = vertex[axis];
				}
			}
		}
		
		const node: Node = { min, max, start, count, left: -1, right: -1 };
		const nodeIndex = nodes.length;
		nodes.push(node);
		if (count <= LEAF_TRIANGLES) return nodeIndex;
		
		// Split across the widest spread of centroids, at the median, so both halves are balanced.
		const centroidMin: Vertex = [Infinity, Infinity, Infinity];
		const centroidMax: Vertex = [-Infinity, -Infinity, -Infinity];
		for (let i = start; i < start + count; i++) {
			const centroid = centroids[order[i]];
			for (let axis = 0; axis < 3; axis++) {
				if (centroid[axis] < centroidMin[axis]) {
					centroidMin[axis] = centroid[axis];
				}
				if (centroid[axis] > centroidMax[axis]) {
					centroidMax[axis] = centroid[axis];
				}
			}
		}
		let axis = 0;
		for (let candidate = 1; candidate < 3; candidate++) {
			if (
				centroidMax[candidate] - centroidMin[candidate] >
					centroidMax[axis] - centroidMin[axis]
			) {
				axis = candidate;
			}
		}
		const sorted = order.slice(start, start + count).sort((a, b) =>
			centroids[a][axis] - centroids[b][axis]
		);
		for (let i = 0; i < count; i++) order[start + i] = sorted[i];
		
		const leftCount = count >> 1;
		node.left = buildNode(start, leftCount);
		node.right = buildNode(start + leftCount, count - leftCount);
		return nodeIndex;
	}
	
	if (triangles.length > 0) buildNode(0, triangles.length);
	
	return {
		nearest(point: Vertex): NearestTriangle {
			if (triangles.length === 0) {
				throw new Error(
					"Cannot find the distance to an object with no triangles",
				);
			}
			let bestSquared = Infinity;
			let bestTriangle = -1;
			let bestPoint: Vertex = [0, 0, 0];
			
			function visit(nodeIndex: number): void {
				const node = nodes[nodeIndex];
				if (squaredDistanceToBounds(point, node) >= bestSquared) return;
				if (node.left < 0) {
					for (let i = node.start; i < node.start + node.count; i++) {
						const triangleIndex = order[i];
						const [a, b, c] = triangles[triangleIndex];
						const closest = closestPointOnTriangle(point, a, b, c);
						const offset = subtract(point, closest);
						const squared = dot(offset, offset);
						if (squared < bestSquared) {
							bestSquared = squared;
							bestTriangle = triangleIndex;
							bestPoint = closest;
						}
					}
					return;
				}
				
				// Visit the nearer child first so the best distance tightens before the other is considered.
				const leftDistance = squaredDistanceToBounds(
					point,
					nodes[node.left],
				);
				const rightDistance = squaredDistanceToBounds(
					point,
					nodes[node.right],
				);
				if (leftDistance <= rightDistance) {
					visit(node.left);
					if (rightDistance < bestSquared) visit(node.right);
				} else {
					visit(node.right);
					if (leftDistance < bestSquared) visit(node.left);
				}
			}
			
			visit(0);
			return {
				triangle: bestTriangle,
				point: bestPoint,
				distanceSquared: bestSquared,
			};
		},
	};
}

function centroidOf([a, b, c]: Triangle): Vertex {
	return [
		(a[0] + b[0] + c[0]) / 3,
		(a[1] + b[1] + c[1]) / 3,
		(a[2] + b[2] + c[2]) / 3,
	];
}

function squaredDistanceToBounds(point: Vertex, node: Node): number {
	let squared = 0;
	for (let axis = 0; axis < 3; axis++) {
		let gap = 0;
		if (point[axis] < node.min[axis]) {
			gap = node.min[axis] - point[axis];
		} else if (point[axis] > node.max[axis]) {
			gap = point[axis] - node.max[axis];
		}
		squared += gap * gap;
	}
	return squared;
}

/**
 * The point of a triangle closest to `point`, after Ericson, *Real-Time Collision Detection*.
 */
function closestPointOnTriangle(
	point: Vertex,
	a: Vertex,
	b: Vertex,
	c: Vertex,
): Vertex {
	const ab = subtract(b, a);
	const ac = subtract(c, a);
	const ap = subtract(point, a);
	const d1 = dot(ab, ap);
	const d2 = dot(ac, ap);
	if (d1 <= 0 && d2 <= 0) return a;
	
	const bp = subtract(point, b);
	const d3 = dot(ab, bp);
	const d4 = dot(ac, bp);
	if (d3 >= 0 && d4 <= d3) return b;
	
	const vc = d1 * d4 - d3 * d2;
	if (vc <= 0 && d1 >= 0 && d3 <= 0) {
		const v = d1 / (d1 - d3);
		return add(a, scale(ab, v));
	}
	
	const cp = subtract(point, c);
	const d5 = dot(ab, cp);
	const d6 = dot(ac, cp);
	if (d6 >= 0 && d5 <= d6) return c;
	
	const vb = d5 * d2 - d1 * d6;
	if (vb <= 0 && d2 >= 0 && d6 <= 0) {
		const w = d2 / (d2 - d6);
		return add(a, scale(ac, w));
	}
	
	const va = d3 * d6 - d5 * d4;
	if (va <= 0 && d4 - d3 >= 0 && d5 - d6 >= 0) {
		const w = (d4 - d3) / (d4 - d3 + (d5 - d6));
		return add(b, scale(subtract(c, b), w));
	}
	
	const denominator = 1 / (va + vb + vc);
	const v = vb * denominator;
	const w = vc * denominator;
	return add(a, add(scale(ab, v), scale(ac, w)));
}

function subtract(a: Vertex, b: Vertex): Vertex {
	return [a[0] - b[0], a[1] - b[1], a[2] - b[2]];
}

function dot(a: Vertex, b: Vertex): number {
	return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
}

function add(a: Vertex, b: Vertex): Vertex {
	return [a[0] + b[0], a[1] + b[1], a[2] + b[2]];
}

function scale(a: Vertex, factor: number): Vertex {
	return [a[0] * factor, a[1] * factor, a[2] * factor];
}
