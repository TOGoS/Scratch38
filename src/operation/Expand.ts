import type Operation from "./Operation.ts";
import type { StackValue } from "./Operation.ts";
import { offsetSDFObject3d } from "../sdf.ts";
import { popObject } from "./stack.ts";

export default class Expand implements Operation {
	private readonly distance: number;
	
	constructor(distance: number) {
		this.distance = distance;
	}
	
	async apply(stack: readonly StackValue[]): Promise<StackValue[]> {
		const { rest, object } = popObject("expand", stack);
		return [...rest, offsetSDFObject3d(object, this.distance)];
	}
}
