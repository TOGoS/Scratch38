import type Operator from "./Operator.ts";
import ToPolyhedron from "../operation/ToPolyhedron.ts";
import { requiredNumberParam } from "./checks.ts";

const MODIFIERS = ["exact", "marching-cubes", "exact-or-marching-cubes"];

export default {
	name: "to-polyhedron",
	params: ["resolution"],
	defaultParam: "resolution",
	instantiate({ modifiers, namedParams }) {
		const algorithm = modifiers.join("/");
		if (!MODIFIERS.includes(algorithm)) {
			throw new Error(
				`to-polyhedron needs an exact, marching-cubes, or exact-or-marching-cubes modifier, got ${
					algorithm === "" ? "none" : algorithm
				}`,
			);
		}
		if (algorithm === "exact") {
			if (namedParams.size > 0) {
				throw new Error("to-polyhedron/exact takes no resolution");
			}
			return new ToPolyhedron({ kind: "exact" });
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
		return new ToPolyhedron({
			kind: algorithm === "marching-cubes"
				? "marching-cubes"
				: "exact-or-marching-cubes",
			resolution,
		});
	},
} satisfies Operator;
