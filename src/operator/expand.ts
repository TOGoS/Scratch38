import type Operator from "./Operator.ts";
import Expand from "../operation/Expand.ts";
import { noModifiers, requiredNumberParam } from "./checks.ts";

export default {
	name: "expand",
	params: ["distance"],
	defaultParam: "distance",
	instantiate({ modifiers, namedParams }) {
		noModifiers("expand", modifiers);
		const distance = requiredNumberParam(
			"expand",
			namedParams,
			"distance",
			{ positive: true },
		);
		return new Expand(distance);
	},
} satisfies Operator;
