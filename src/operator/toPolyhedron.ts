import type Operator from "./Operator.ts";
import ToPolyhedron from "../operation/ToPolyhedron.ts";
import { requiredNumberParam } from "./checks.ts";

export default {
	name: "to-polyhedron",
	params: ["resolution"],
	defaultParam: "resolution",
	instantiate({ modifiers, namedParams }) {
		const algorithm = modifiers.join("/");
		if (algorithm !== "marching-cubes") {
			throw new Error(
				`to-polyhedron needs the marching-cubes modifier, got ${
					algorithm === "" ? "none" : algorithm
				}`,
			);
		}
		const resolution = requiredNumberParam(
			"to-polyhedron",
			namedParams,
			"resolution",
			{ integer: true, positive: true },
		);
		if (resolution < 2) {
			throw new Error(
				`to-polyhedron resolution must be at least 2, got ${resolution}`,
			);
		}
		return new ToPolyhedron(resolution);
	},
} satisfies Operator;
