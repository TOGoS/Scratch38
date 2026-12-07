import type Operation from "./Operation.ts";
import type { StackValue } from "./Operation.ts";
import {
	boundsOfObject3d,
	isSdfObject3d,
	isUnionObject3d,
	makeObject3d,
	type Object3D,
	type Polyhedron3D,
} from "../object3d.ts";
import { makeSdfObject3d, sdfOf } from "../sdf.ts";
import { marchingCubes } from "../marchingCubes.ts";
import { popObject } from "./stack.ts";

/** How `to-polyhedron` should get from any `Object3D` to one `Polyhedron3D`. */
export type ToPolyhedronStrategy =
	| { readonly kind: "exact" }
	| { readonly kind: "marching-cubes"; readonly resolution: number }
	| { readonly kind: "exact-or-marching-cubes"; readonly resolution: number };
	
export default class ToPolyhedron implements Operation {
	private readonly strategy: ToPolyhedronStrategy;
	
	constructor(strategy: ToPolyhedronStrategy) {
		this.strategy = strategy;
	}
	
	async apply(stack: readonly StackValue[]): Promise<StackValue[]> {
		const { rest, object } = popObject("to-polyhedron", stack);
		const exact = exactPolyhedron(object);
		if (this.strategy.kind !== "marching-cubes" && exact !== undefined) {
			return [...rest, exact];
		}
		if (this.strategy.kind === "exact") {
			throw new Error(
				"to-polyhedron/exact needs the object's current surface to already be one polyhedron; a union or a moved SDF has to be sampled with to-polyhedron/marching-cubes::<resolution> or to-polyhedron/exact-or-marching-cubes::<resolution>",
			);
		}
		return [
			...rest,
			samplePolyhedron(object, this.strategy.resolution),
		];
	}
}

/** The object's exact geometry, if it is already one polyhedron rather than a union or moved surface. */
function exactPolyhedron(object: Object3D): Polyhedron3D | undefined {
	if (isSdfObject3d(object)) {
		return object.distance === undefined && object.offset === 0
			? exactPolyhedron(object.from)
			: undefined;
	}
	if (isUnionObject3d(object)) return undefined;
	return object;
}

/** Samples the object's SDF into one polyhedron. */
function samplePolyhedron(object: Object3D, resolution: number): Object3D {
	const sdf = makeSdfObject3d(object);
	const bounds = boundsOfObject3d(sdf);
	if (bounds === undefined) {
		// An empty Polyhedron3D rather than an empty union.
		return makeObject3d([[]]);
	}
	return makeObject3d([marchingCubes(sdfOf(sdf), bounds, resolution)]);
}
