import type Operator from "./Operator.ts";
import ToSdf from "../operation/ToSdf.ts";
import { noModifiers } from "./checks.ts";

export default {
	name: "to-sdf",
	params: [],
	instantiate({ modifiers }) {
		noModifiers("to-sdf", modifiers);
		return new ToSdf();
	},
} satisfies Operator;
