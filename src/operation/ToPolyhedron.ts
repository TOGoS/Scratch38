import type Operation from "./Operation.ts";
import type { StackValue } from "./Operation.ts";
import {
	boundsOfObject3d,
	collapseUnions,
	isSdfObject3d,
	isUnionObject3d,
	makeObject3d,
	type Object3D,
	type Polyhedron3D,
} from "../object3d.ts";
import { makeSdfObject3d, sdfOf } from "../sdf.ts";
import { marchingCubes } from "../marchingCubes.ts";
import { marchingTetrahedrons } from "../marchingTetrahedrons.ts";
import { popObject } from "./stack.ts";

/** How `to-polyhedron` should get from any `Object3D` to one `Polyhedron3D`. */
export type ToPolyhedronStrategy =
	| { readonly kind: "exact" }
	| { readonly kind: "marching-cubes"; readonly resolution: number }
	| { readonly kind: "exact-or-marching-cubes"; readonly resolution: number }
	| { readonly kind: "marching-tetrahedrons"; readonly resolution: number }
	| {
		readonly kind: "exact-or-marching-tetrahedrons";
		readonly resolution: number;
	};
	
export default class ToPolyhedron implements Operation {
	private readonly strategy: ToPolyhedronStrategy;
	
	constructor(strategy: ToPolyhedronStrategy) {
		this.strategy = strategy;
	}
	
	async apply(stack: readonly StackValue[]): Promise<StackValue[]> {
		const { rest, object } = popObject("to-polyhedron", stack);
		const target = collapseUnions(object);
		const exact = exactPolyhedron(target);
		const isSampling = this.strategy.kind === "marching-cubes" ||
			this.strategy.kind === "marching-tetrahedrons";
		if (!isSampling && exact !== undefined) {
			return [...rest, exact];
		}
		if (this.strategy.kind === "exact") {
			throw new Error(
				"to-polyhedron/exact needs the object's current surface to already be one polyhedron; a union or a moved SDF has to be sampled with to-polyhedron/marching-cubes::<resolution>, to-polyhedron/marching-tetrahedrons::<resolution>, or the matching exact-or-... form",
			);
		}
		return [
			...rest,
			samplePolyhedron(target, this.strategy),
		];
	}
}

/** The object's exact geometry, if it is already one polyhedron rather than a union or moved surface. */
function exactPolyhedron(object: Object3D): Polyhedron3D | undefined {
	if (isSdfObject3d(object)) {
		return object.distance === undefined && object.offset === 0
			? exactPolyhedron(collapseUnions(object.from))
			: undefined;
	}
	if (isUnionObject3d(object)) return undefined;
	return object;
}

type SamplingStrategy = Exclude<
	ToPolyhedronStrategy,
	{ readonly kind: "exact" }
>;

/** Samples the object's SDF into one polyhedron. An empty object produces an empty polyhedron. */
function samplePolyhedron(
	object: Object3D,
	strategy: SamplingStrategy,
): Object3D {
	const sdf = makeSdfObject3d(object);
	const sampler = strategy.kind === "marching-cubes" ||
			strategy.kind === "exact-or-marching-cubes"
		? marchingCubes
		: marchingTetrahedrons;
	return makeObject3d([
		sampler(sdfOf(sdf), boundsOfObject3d(sdf), strategy.resolution),
	]);
}
