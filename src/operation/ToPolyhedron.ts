import type Operation from "./Operation.ts";
import type { StackValue } from "./Operation.ts";
import { boundsOfObject3d, isSdfObject3d, makeObject3d } from "../object3d.ts";
import { sdfOf } from "../sdf.ts";
import { marchingCubes } from "../marchingCubes.ts";
import { popObject } from "./stack.ts";

export default class ToPolyhedron implements Operation {
	private readonly resolution: number;
	
	constructor(resolution: number) {
		this.resolution = resolution;
	}
	
	async apply(stack: readonly StackValue[]): Promise<StackValue[]> {
		const { rest, object } = popObject("to-polyhedron", stack);
		if (!isSdfObject3d(object)) {
			return [...rest, object];
		}
		if (object.distance === undefined) {
			// Nothing has moved the surface, so the original geometry is still exact.
			return [...rest, object.from];
		}
		const bounds = boundsOfObject3d(object);
		if (bounds === undefined) {
			return [...rest, makeObject3d([])];
		}
		const triangles = marchingCubes(
			sdfOf(object),
			bounds,
			this.resolution,
		);
		return [...rest, makeObject3d([triangles])];
	}
}
