import {
	isSDFObject3d,
	isUnionObject3d,
	type Object3D,
	type Polyhedron3D,
	type SDFObject3D,
	trianglesOfObject3d,
} from "./object3d.ts";
import { fixPolygons } from "./fixPolygons.ts";
import type { Triangle, Vertex } from "./stl.ts";
import { buildTriangleIndex } from "./triangleIndex.ts";

/** The bounds of an object, for sampling. Re-exported so SDF operations need one import. */
export { boundsOfObject3d } from "./object3d.ts";

/**
 * Wraps any object in an `SDFObject3D` without working out its distances yet.
 * That is the root of an SDF: the conversion engine resolves it when a consumer needs distances.
 */
export function makeSDFObject3d(object: Object3D): SDFObject3D {
	return isSDFObject3d(object) ? object : {
		classRef: "tag:nuke24.net,2026-11:s38s39:SDFObject3D-v1",
		from: object,
		offset: 0,
	};
}

const resolvedDistances = new WeakMap<SDFObject3D, (point: Vertex) => number>();

/**
 * The distance function of an SDF. Resolves the object it was derived from if no operation has
 * replaced the distances, and caches the result.
 */
export function sdfOf(object: SDFObject3D): (point: Vertex) => number {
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
export function offsetSDFObject3d(
	object: Object3D,
	distance: number,
): SDFObject3D {
	const sdf = makeSDFObject3d(object);
	const inner = sdfOf(sdf);
	return {
		classRef: "tag:nuke24.net,2026-11:s38s39:SDFObject3D-v1",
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
	const distance = isSDFObject3d(object)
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
	const normals = triangles.map(normalOf);
	const index = buildTriangleIndex(triangles);
	return (point) => {
		const nearest = index.nearest(point);
		const distance = Math.sqrt(nearest.distanceSquared);
		const outward = dot(
			subtract(point, nearest.point),
			normals[nearest.triangle],
		);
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
