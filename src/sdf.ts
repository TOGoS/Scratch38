import {
	isSdfObject3d,
	isUnionObject3d,
	type Object3D,
	type Polyhedron3D,
	type SdfObject3D,
	trianglesOfObject3d,
} from "./object3d.ts";
import { fixPolygons } from "./fixPolygons.ts";
import type { Triangle, Vertex } from "./stl.ts";

/** The bounds of an object, for sampling. Re-exported so SDF operations need one import. */
export { boundsOfObject3d } from "./object3d.ts";

/**
 * Wraps any object in an `SdfObject3D` without working out its distances yet.
 * That is the root of an SDF: the conversion engine resolves it when a consumer needs distances.
 */
export function makeSdfObject3d(object: Object3D): SdfObject3D {
	return isSdfObject3d(object) ? object : {
		classRef: "tag:nuke24.net,2026-11:s38s39:SdfObject3D-v1",
		from: object,
		offset: 0,
	};
}

const resolvedDistances = new WeakMap<SdfObject3D, (point: Vertex) => number>();

/**
 * The distance function of an SDF. Resolves the object it was derived from if no operation has
 * replaced the distances, and caches the result.
 */
export function sdfOf(object: SdfObject3D): (point: Vertex) => number {
	if (object.distance !== undefined) return object.distance;
	const cached = resolvedDistances.get(object);
	if (cached !== undefined) return cached;
	const distance = distanceToObject3d(object.from);
	resolvedDistances.set(object, distance);
	return distance;
}

/**
 * Moves an object's surface outward by `distance` (negative moves it inward) and returns it as
 * an SDF. The object itself is kept for bounds, so repeated offsets do not compound sampling.
 */
export function offsetSdfObject3d(
	object: Object3D,
	distance: number,
): SdfObject3D {
	const sdf = makeSdfObject3d(object);
	const inner = sdfOf(sdf);
	return {
		classRef: "tag:nuke24.net,2026-11:s38s39:SdfObject3D-v1",
		from: sdf.from,
		distance: (point) => inner(point) - distance,
		offset: sdf.offset + distance,
	};
}

const objectDistances = new WeakMap<Object3D, (point: Vertex) => number>();

/**
 * A signed distance function for any object. A union is the minimum of its members, so
 * overlapping members are treated as one solid.
 */
export function distanceToObject3d(
	object: Object3D,
): (point: Vertex) => number {
	const cached = objectDistances.get(object);
	if (cached !== undefined) return cached;
	const distance = isSdfObject3d(object)
		? sdfOf(object)
		: isUnionObject3d(object)
		? unionDistance(object.members)
		: polyhedronDistance(object);
	objectDistances.set(object, distance);
	return distance;
}

function unionDistance(
	members: readonly Object3D[],
): (point: Vertex) => number {
	const distances = members.map(distanceToObject3d);
	return (point) => {
		let result = Infinity;
		for (const distance of distances) {
			result = Math.min(result, distance(point));
		}
		return result;
	};
}

function polyhedronDistance(
	object: Polyhedron3D,
): (point: Vertex) => number {
	// Triangulation gives every polygon a plane, including polygons with holes.
	const triangles = trianglesOfObject3d(fixPolygons(object, "triangles"));
	const planes = triangles.map((triangle) => ({
		triangle,
		normal: normalOf(triangle),
	}));
	return (point) => {
		let nearestSquared = Infinity;
		let nearest: Vertex = [0, 0, 0];
		let nearestNormal: Vertex = [0, 0, 0];
		for (const { triangle, normal } of planes) {
			const closest = closestPointOnTriangle(
				point,
				triangle[0],
				triangle[1],
				triangle[2],
			);
			const offset = subtract(point, closest);
			const squared = dot(offset, offset);
			if (squared < nearestSquared) {
				nearestSquared = squared;
				nearest = closest;
				nearestNormal = normal;
			}
		}
		if (nearestSquared === Infinity) {
			throw new Error(
				"Cannot find the distance to an object with no triangles",
			);
		}
		const distance = Math.sqrt(nearestSquared);
		const outward = dot(subtract(point, nearest), nearestNormal);
		return outward < 0 ? -distance : distance;
	};
}

function normalOf([a, b, c]: Triangle): Vertex {
	const normal = cross(subtract(b, a), subtract(c, a));
	const length = Math.sqrt(dot(normal, normal));
	return length === 0 ? [0, 0, 0] : [
		normal[0] / length,
		normal[1] / length,
		normal[2] / length,
	];
}

function subtract(a: Vertex, b: Vertex): Vertex {
	return [a[0] - b[0], a[1] - b[1], a[2] - b[2]];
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

function add(a: Vertex, b: Vertex): Vertex {
	return [a[0] + b[0], a[1] + b[1], a[2] + b[2]];
}

function scale(a: Vertex, factor: number): Vertex {
	return [a[0] * factor, a[1] * factor, a[2] * factor];
}
