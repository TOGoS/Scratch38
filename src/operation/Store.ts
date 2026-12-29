import type Operation from "./Operation.ts";
import type { StackValue } from "./Operation.ts";
import type { FileFormat } from "./fileFormat.ts";
import { openResource } from "../resource.ts";
import { formatObj } from "../obj.ts";
import {
	collapseUnions,
	isUnionObject3d,
	trianglesOfObject3d,
} from "../object3d.ts";
import { fixPolygons } from "../fixPolygons.ts";
import { formatStlBinary, formatStlText } from "../stl.ts";
import { popObject } from "./stack.ts";

export default class Store implements Operation {
	private readonly format: FileFormat;
	private readonly name: string;
	private readonly autofix: boolean;
	
	constructor(format: FileFormat, name: string, autofix: boolean) {
		this.format = format;
		this.name = name;
		this.autofix = autofix;
	}
	
	async apply(stack: readonly StackValue[]): Promise<StackValue[]> {
		const { rest, object } = popObject("store", stack);
		const target = collapseUnions(object);
		let bytes: Uint8Array;
		if (this.format.kind === "obj") {
			// OBJ faces cannot have holes, so autofix makes every polygon single-loop.
			const writable = this.autofix
				? fixPolygons(target, "single-loop")
				: target;
			bytes = new TextEncoder().encode(formatObj(writable));
		} else {
			if (isUnionObject3d(target)) {
				const autofixNote = this.autofix
					? " STL autofix will not flatten a union because the members may overlap and this tool cannot yet prove they do not."
					: "";
				throw new Error(
					`STL can only hold one polyhedron, but this object is a union.${autofixNote} Convert it to one surface first with to-polyhedron/marching-cubes::<resolution> or to-polyhedron/marching-tetrahedrons::<resolution> (or the exact-or-... form), which merge the members by their signed distance function. (to-polyhedron/exact does not merge a union; merging non-overlapping members exactly is not implemented yet.)`,
				);
			}
			// STL only holds triangles, so autofix triangulates everything.
			const writable = this.autofix
				? fixPolygons(target, "triangles")
				: target;
			const triangles = trianglesOfObject3d(writable);
			bytes = this.format.variant === "binary"
				? formatStlBinary(triangles)
				: new TextEncoder().encode(formatStlText(triangles));
		}
		await openResource(this.name).write(bytes);
		return rest;
	}
}
