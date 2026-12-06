import type Operator from "./Operator.ts";
import Shrink from "../operation/Shrink.ts";
import { noModifiers, requiredNumberParam } from "./checks.ts";

export default {
	name: "shrink",
	params: ["distance"],
	defaultParam: "distance",
	instantiate({ modifiers, namedParams }) {
		noModifiers("shrink", modifiers);
		const distance = requiredNumberParam(
			"shrink",
			namedParams,
			"distance",
			{ positive: true },
		);
		return new Shrink(distance);
	},
} satisfies Operator;
