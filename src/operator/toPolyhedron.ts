import type Operator from "./Operator.ts";
import ToPolyhedron, {
	type ToPolyhedronStrategy,
} from "../operation/ToPolyhedron.ts";
import { requiredNumberParam } from "./checks.ts";

const KINDS: Record<string, ToPolyhedronStrategy["kind"]> = {
	exact: "exact",
	"marching-cubes": "marching-cubes",
	"exact-or-marching-cubes": "exact-or-marching-cubes",
	"marching-tetrahedrons": "marching-tetrahedrons",
	"exact-or-marching-tetrahedrons": "exact-or-marching-tetrahedrons",
};

export default {
	name: "to-polyhedron",
	params: ["resolution"],
	defaultParam: "resolution",
	instantiate({ modifiers, namedParams }) {
		const algorithm = modifiers.join("/");
		const kind = KINDS[algorithm];
		if (kind === undefined) {
			throw new Error(
				`to-polyhedron modifier must be one of ${
					Object.keys(KINDS).join(", ")
				}, got ${algorithm === "" ? "none" : algorithm}`,
			);
		}
		if (kind === "exact") {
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
		return new ToPolyhedron({ kind, resolution });
	},
} satisfies Operator;
