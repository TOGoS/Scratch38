import type Operation from "./Operation.ts";
import type { StackValue } from "./Operation.ts";
import { makeSdfObject3d } from "../sdf.ts";
import { popObject } from "./stack.ts";

export default class ToSdf implements Operation {
	async apply(stack: readonly StackValue[]): Promise<StackValue[]> {
		const { rest, object } = popObject("to-sdf", stack);
		return [...rest, makeSdfObject3d(object)];
	}
}
