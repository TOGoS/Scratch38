import { type Bounds, isEmptyBounds } from "./object3d.ts";
import type { Triangle, Vertex } from "./stl.ts";

/**
 * The standard marching-cubes triangle table (Paul Bourke's, via Cory Gene Bloyd).
 * Case `n` is the 15 characters at offset `15 * n`; each character is a cube edge as a
 * hexadecimal digit, and `F` means "no more triangles". Every three edges make one triangle.
 *
 * Corner order, and therefore the edge numbering, matches `CORNERS` and `EDGES` below:
 * 0: 0-1, 1: 1-2, 2: 2-3, 3: 3-0, 4: 4-5, 5: 5-6, 6: 6-7, 7: 7-4,
 * 8: 0-4, 9: 1-5, 10: 2-6, 11: 3-7.
 */
const TRIANGLE_CASES =
	"FFFFFFFFFFFFFFF083FFFFFFFFFFFF019FFFFFFFFFFFF183981FFFFFFFFF12AF" +
	"FFFFFFFFFFF08312AFFFFFFFFF92A029FFFFFFFFF2832A8A98FFFFFF3B2FFFFF" +
	"FFFFFFF0B28B0FFFFFFFFF19023BFFFFFFFFF1B219B98BFFFFFF3A1BA3FFFFFF" +
	"FFF0A108A8BAFFFFFF3903B9BA9FFFFFF98AA8BFFFFFFFFF478FFFFFFFFFFFF4" +
	"30734FFFFFFFFF019847FFFFFFFFF419471731FFFFFF12A847FFFFFFFFF34730" +
	"412AFFFFFF92A902847FFFFFF2A9297273794FFF8473B2FFFFFFFFFB47B24204" +
	"FFFFFF90184723BFFFFFF47B94B9B2921FFF3A13BA784FFFFFF1BA14B1047B4F" +
	"FF47890B9BAB03FFF47B4B99BAFFFFFF954FFFFFFFFFFFF954083FFFFFFFFF05" +
	"4150FFFFFFFFF854835315FFFFFF12A954FFFFFFFFF30812A495FFFFFF52A542" +
	"402FFFFFF2A5325354348FFF95423BFFFFFFFFF0B208B495FFFFFF05401523BF" +
	"FFFFF21525828B485FFFA3BA13954FFFFFF4950818A18BAFFF54050B5BAB03FF" +
	"F54858AA8BFFFFFF978579FFFFFFFFF930953573FFFFFF078017157FFFFFF153" +
	"357FFFFFFFFF978957A12FFFFFFA12950530573FFF802825857A52FFF2A52533" +
	"57FFFFFF7957893B2FFFFFF95797292027BFFF23B018178157FFFB21B17715FF" +
	"FFFF958857A13A3BFFF5705097B010ABA0BA0B03A50807570BA57B5FFFFFFFFF" +
	"A65FFFFFFFFFFFF0835A6FFFFFFFFF9015A6FFFFFFFFF1831985A6FFFFFF1652" +
	"61FFFFFFFFF165126308FFFFFF965906026FFFFFF598582526328FFF23BA65FF" +
	"FFFFFFFB08B20A65FFFFFF01923B5A6FFFFFF5A61929B298BFFF63B653513FFF" +
	"FFF08B0B50515B6FFF3B6036065059FFF65969BB98FFFFFF5A6478FFFFFFFFF4" +
	"3047365AFFFFFF1905A6847FFFFFFA65197173794FFF612651478FFFFFF12552" +
	"6304347FFF847905065026FFF7397943295962693B2784A65FFFFFF5A6472420" +
	"27BFFF01947823B5A6FFF9219B294B7B45A68473B53515B6FFF51B5B610B7B40" +
	"4B059065036B6384765969B4797B9FFFA4964AFFFFFFFFF4A649A083FFFFFFA0" +
	"1A60640FFFFFF83181686461AFFF149124264FFFFFF308129249264FFF024426" +
	"FFFFFFFFF832824426FFFFFFA49A64B23FFFFFF08228B49A4A6FFF3B20160646" +
	"1AFFF64161A48121B8B1964936913B63FFF8B1810B619146413B6360064FFFFF" +
	"F648B68FFFFFFFFF7A678A89AFFFFFF0730A709A67AFFFA671A7178180FFFA67" +
	"A71173FFFFFF126168189867FFF269291679093739780706602FFFFFF732672F" +
	"FFFFFFFF23BA68A89867FFF20727B09767A9A71801781A767A23BB21B17A6167" +
	"1FFF896867916B63136091B67FFFFFFFFF7807063B0B60FFF7B6FFFFFFFFFFFF" +
	"76BFFFFFFFFFFFF308B76FFFFFFFFF019B76FFFFFFFFF819831B76FFFFFFA126" +
	"B7FFFFFFFFF12A3086B7FFFFFF2902A96B7FFFFFF6B72A3A83A98FFF723627FF" +
	"FFFFFFF708760620FFFFFF276237019FFFFFF162186198876FFFA76A17137FFF" +
	"FFFA7617A187108FFF03707A0A96A7FFF76A7A88A9FFFFFF684B86FFFFFFFFF3" +
	"6B306046FFFFFF86B846901FFFFFF946963931B36FFF6846B82A1FFFFFF12A30" +
	"B06B046FFF4B846B0292A9FFFA93A32943B36463823842462FFFFFF042462FFF" +
	"FFFFFF190234246438FFF194142246FFFFFF8138618466A1FFFA10A06604FFFF" +
	"FF4634386A3039A93A946A4FFFFFFFFF49576BFFFFFFFFF083495B76FFFFFF50" +
	"154076BFFFFFFB76834354315FFF954A1276BFFFFFF6B712A083495FFF76B54A" +
	"42A402FFF348354325A52B76723762549FFFFFF954086062687FFF3623761505" +
	"40FFF628687218485158954A16176137FFF16A17610787095440A4A503A6A737" +
	"A76A7A854A48AFFF6956B9B89FFFFFF36B063056095FFF0B805B01556BFFF6B3" +
	"635531FFFFFF12A95B9B8B56FFF0B306B09656912AB85B56805A520256B36352" +
	"A3A53FFF589528562382FFF956960062FFFFFF158180568382628156216FFFFF" +
	"FFFF13616A386569896A10A06950560FFF03856AFFFFFFFFFA56FFFFFFFFFFFF" +
	"B5A75BFFFFFFFFFB5AB75830FFFFFF5B75AB190FFFFFFA75AB7981831FFFB12B" +
	"71751FFFFFF08312717572BFFF9759279022B7FFF75272B59232898225A23537" +
	"5FFFFFF820852875A25FFF9015A35373A2FFF982921872A25752135375FFFFFF" +
	"FFF087071175FFFFFF903935537FFFFFF987597FFFFFFFFF5845A8AB8FFFFFF5" +
	"045B05ABB30FFF01984A8ABA45FFFAB4A45B349413142512852B8458FFF04B0B" +
	"345B2B151B0250592B5458B859452B3FFFFFFFFF25A352345384FFF5A2524420" +
	"FFFFFF3A235A3854580195A2524192942FFF845853351FFFFFF045105FFFFFFF" +
	"FF845853905035FFF945FFFFFFFFFFFF4B749B9ABFFFFFF0834979B79ABFFF1A" +
	"B1B414074BFFF3143481A474BAB44B79B492B912FFF9749B791B2B1083B74B42" +
	"240FFFFFFB74B42834324FFF29A279237749FFF9A7974A2787020737A3A274A1" +
	"A040A1A2874FFFFFFFFF491417713FFFFFF491417081871FFF403743FFFFFFFF" +
	"F487FFFFFFFFFFFF9A8AB8FFFFFFFFF30939BB9AFFFFFF01A0A88ABFFFFFF31A" +
	"B3AFFFFFFFFF12B1B99B8FFFFFF30939B1292B9FFF02B80BFFFFFFFFF32BFFFF" +
	"FFFFFFFF23828AA89FFFFFF9A2092FFFFFFFFF23828A0181A8FFF1A2FFFFFFFF" +
	"FFFF138918FFFFFFFFF091FFFFFFFFFFFF038FFFFFFFFFFFFFFFFFFFFFFFFFFF";
	
const CORNERS: readonly Vertex[] = [
	[0, 0, 0],
	[1, 0, 0],
	[1, 1, 0],
	[0, 1, 0],
	[0, 0, 1],
	[1, 0, 1],
	[1, 1, 1],
	[0, 1, 1],
];

const EDGES: readonly (readonly [number, number])[] = [
	[0, 1],
	[1, 2],
	[2, 3],
	[3, 0],
	[4, 5],
	[5, 6],
	[6, 7],
	[7, 4],
	[0, 4],
	[1, 5],
	[2, 6],
	[3, 7],
];

// Bitmask of the cube faces each edge lies on: axis * 2 + side (0 = min, 1 = max).
const EDGE_FACE_MASKS: readonly number[] = EDGES.map(([a, b]) => {
	let mask = 0;
	for (let axis = 0; axis < 3; axis++) {
		for (const side of [0, 1]) {
			if (CORNERS[a][axis] === side && CORNERS[b][axis] === side) {
				mask |= 1 << (axis * 2 + side);
			}
		}
	}
	return mask;
});

const CASE_SIZE = 15;

/**
 * Samples a signed distance function on a cubic grid and returns the surface as triangles,
 * with vertexes counter-clockwise when viewed from outside, as this project requires.
 *
 * `resolution` is the number of cells along the longest axis of the bounds. The grid is
 * padded by one cell on every side so that the surface does not touch its edge.
 */
export function marchingCubes(
	distance: (point: Vertex) => number,
	bounds: Bounds,
	resolution: number,
): Triangle[] {
	if (isEmptyBounds(bounds)) return [];
	const extent: Vertex = [
		bounds.max[0] - bounds.min[0],
		bounds.max[1] - bounds.min[1],
		bounds.max[2] - bounds.min[2],
	];
	const longest = Math.max(extent[0], extent[1], extent[2]);
	if (!(longest > 0)) return [];
	const step = longest / resolution;
	const start: Vertex = [
		bounds.min[0] - step,
		bounds.min[1] - step,
		bounds.min[2] - step,
	];
	const counts: [number, number, number] = [
		Math.ceil(extent[0] / step) + 3,
		Math.ceil(extent[1] / step) + 3,
		Math.ceil(extent[2] / step) + 3,
	];
	
	const values = new Float64Array(counts[0] * counts[1] * counts[2]);
	const valueIndex = (i: number, j: number, k: number): number =>
		(i * counts[1] + j) * counts[2] + k;
	// Snap distances within floating-point noise of the surface to 0, so a grid plane landing on a
	// flat face (such as bounds.min) collapses to the corner rather than emitting 1-ULP slivers.
	const zeroTolerance = 1e-9 * step;
	for (let i = 0; i < counts[0]; i++) {
		for (let j = 0; j < counts[1]; j++) {
			for (let k = 0; k < counts[2]; k++) {
				const d = distance(gridPoint(start, step, [i, j, k]));
				values[valueIndex(i, j, k)] = Math.abs(d) <= zeroTolerance
					? 0
					: d;
			}
		}
	}
	
	const positions: Vertex[] = [];
	const vertexIndexes = new Map<string, number>();
	const vertexOnEdge = (
		corners: readonly Vertex[],
		from: number,
		to: number,
		cell: readonly [number, number, number],
	): number => {
		const a = cellCorner(cell, corners[from]);
		const b = cellCorner(cell, corners[to]);
		// The same grid edge is reached from several cells. Order its endpoints
		// canonically so that every cell interpolates to exactly the same point.
		const [first, second] = comparePoints(a, b) < 0 ? [a, b] : [b, a];
		const key = `${first.join(",")}|${second.join(",")}`;
		const cached = vertexIndexes.get(key);
		if (cached !== undefined) return cached;
		const firstValue = values[valueIndex(first[0], first[1], first[2])];
		const secondValue = values[valueIndex(second[0], second[1], second[2])];
		let position: Vertex;
		if (firstValue === 0) {
			position = gridPoint(start, step, first);
		} else if (secondValue === 0) {
			position = gridPoint(start, step, second);
		} else {
			let t = firstValue / (firstValue - secondValue);
			// Linear interpolation of corner distances misses the true zero on a curved surface
			// by O(step^2). One secant step along the SDF on this grid edge reduces that error
			// without changing which grid edges are crossed.
			const pointAt = (u: number): Vertex => [
				start[0] + (first[0] + u * (second[0] - first[0])) * step,
				start[1] + (first[1] + u * (second[1] - first[1])) * step,
				start[2] + (first[2] + u * (second[2] - first[2])) * step,
			];
			const lo = Math.max(0, t - 0.25);
			const hi = Math.min(1, t + 0.25);
			const dLo = distance(pointAt(lo));
			const dHi = distance(pointAt(hi));
			if (dLo === 0) {
				t = lo;
			} else if (dHi === 0) {
				t = hi;
			} else if (dLo * dHi < 0) {
				const refined = lo + (hi - lo) * dLo / (dLo - dHi);
				if (Number.isFinite(refined)) {
					t = Math.max(0, Math.min(1, refined));
				}
			}
			// Keep crossings a fixed binary fraction of a cell away from grid corners. A crossing
			// that lands within float32 precision of a corner can round onto it in binary STL,
			// collapsing distinct edges and producing non-manifold / self-crossing simplified faces.
			const EDGE_MARGIN = 1 / 256;
			if (t < EDGE_MARGIN) t = EDGE_MARGIN;
			if (t > 1 - EDGE_MARGIN) t = 1 - EDGE_MARGIN;
			position = pointAt(t);
		}
		const index = positions.length;
		positions.push(position);
		vertexIndexes.set(key, index);
		return index;
	};
	
	const triangles: Triangle[] = [];
	
	for (let i = 0; i < counts[0] - 1; i++) {
		for (let j = 0; j < counts[1] - 1; j++) {
			for (let k = 0; k < counts[2] - 1; k++) {
				let caseIndex = 0;
				for (let corner = 0; corner < CORNERS.length; corner++) {
					const [dx, dy, dz] = CORNERS[corner];
					if (values[valueIndex(i + dx, j + dy, k + dz)] < 0) {
						caseIndex |= 1 << corner;
					}
				}
				const offset = caseIndex * CASE_SIZE;
				const localPositions: Vertex[] = [];
				const localFaceMasks: number[] = [];
				const localEdges: number[] = [];
				const localTriangles: LocalTriangle[] = [];
				const localVertex = (edgeNumber: number): number => {
					const existing = localEdges.indexOf(edgeNumber);
					if (existing >= 0) return existing;
					const edge = EDGES[edgeNumber];
					const positionIndex = vertexOnEdge(
						CORNERS,
						edge[0],
						edge[1],
						[i, j, k],
					);
					const id = localEdges.length;
					localEdges.push(edgeNumber);
					localPositions.push(positions[positionIndex]);
					localFaceMasks.push(EDGE_FACE_MASKS[edgeNumber]);
					return id;
				};
				for (
					let entry = offset;
					entry < offset + CASE_SIZE;
					entry += 3
				) {
					if (TRIANGLE_CASES[entry] === "F") break;
					const a = localVertex(
						parseInt(TRIANGLE_CASES[entry], 16),
					);
					const b = localVertex(
						parseInt(TRIANGLE_CASES[entry + 1], 16),
					);
					const c = localVertex(
						parseInt(TRIANGLE_CASES[entry + 2], 16),
					);
					// IMPLIED WINDING ORDER APPLIES HERE
					// Bourke's table lists vertexes clockwise from outside; reverse to CCW.
					localTriangles.push([a, c, b]);
				}
				for (
					const [a, b, c] of orientCubeTriangles(
						localTriangles,
						localPositions,
						localFaceMasks,
						distance,
					)
				) {
					const pA = localPositions[a];
					const pB = localPositions[b];
					const pC = localPositions[c];
					if (
						sameVertex(pA, pB) ||
						sameVertex(pB, pC) ||
						sameVertex(pA, pC)
					) {
						continue;
					}
					// IMPLIED WINDING ORDER APPLIES HERE
					triangles.push([pA, pB, pC]);
				}
			}
		}
	}
	return triangles;
}

type LocalTriangle = readonly [number, number, number];

/**
 * Re-splits a cube's cross-section by flipping diagonals that are strictly interior to the
 * cube, favoring triangles whose normals agree best with the SDF gradient. Edges lying on a
 * cube face are never flipped, so neighboring cubes still agree on their shared boundary
 * segments and the resulting surface stays manifold.
 */
function orientCubeTriangles(
	input: readonly LocalTriangle[],
	positions: readonly Vertex[],
	faceMasks: readonly number[],
	distance: (point: Vertex) => number,
): LocalTriangle[] {
	if (input.length < 2) return [...input];
	const cofacial = (a: number, b: number): boolean =>
		(faceMasks[a] & faceMasks[b]) !== 0;
	const subVectors = (a: Vertex, b: Vertex): Vertex => [
		a[0] - b[0],
		a[1] - b[1],
		a[2] - b[2],
	];
	const dotVectors = (a: Vertex, b: Vertex): number =>
		a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
	const crossVectors = (a: Vertex, b: Vertex): Vertex => [
		a[1] * b[2] - a[2] * b[1],
		a[2] * b[0] - a[0] * b[2],
		a[0] * b[1] - a[1] * b[0],
	];
	const normalizeVector = (v: Vertex): Vertex => {
		const length = Math.hypot(v[0], v[1], v[2]);
		return length > 0
			? [v[0] / length, v[1] / length, v[2] / length]
			: [0, 0, 0];
	};
	const angleBetween = (a: Vertex, b: Vertex): number =>
		Math.acos(Math.max(-1, Math.min(1, dotVectors(a, b))));
	const normalOf = (t: LocalTriangle): Vertex =>
		normalizeVector(
			crossVectors(
				subVectors(positions[t[1]], positions[t[0]]),
				subVectors(positions[t[2]], positions[t[0]]),
			),
		);
	const centroidOf = (t: LocalTriangle): Vertex => [
		(positions[t[0]][0] + positions[t[1]][0] + positions[t[2]][0]) / 3,
		(positions[t[0]][1] + positions[t[1]][1] + positions[t[2]][1]) / 3,
		(positions[t[0]][2] + positions[t[1]][2] + positions[t[2]][2]) / 3,
	];
	const gradientOf = (p: Vertex): Vertex => {
		const h = 1e-3;
		return normalizeVector([
			distance([p[0] + h, p[1], p[2]]) -
			distance([p[0] - h, p[1], p[2]]),
			distance([p[0], p[1] + h, p[2]]) -
			distance([p[0], p[1] - h, p[2]]),
			distance([p[0], p[1], p[2] + h]) -
			distance([p[0], p[1], p[2] - h]),
		]);
	};
	const pairCost = (t1: LocalTriangle, t2: LocalTriangle): number => {
		const n1 = normalOf(t1);
		const n2 = normalOf(t2);
		const dihedral = angleBetween(n1, n2);
		const e1 = angleBetween(n1, gradientOf(centroidOf(t1)));
		const e2 = angleBetween(n2, gradientOf(centroidOf(t2)));
		return e1 * e1 + e2 * e2 + 0.5 * dihedral * dihedral;
	};
	
	const current: LocalTriangle[] = input.map((t) => [t[0], t[1], t[2]]);
	for (let pass = 0; pass < 3; pass++) {
		const snapshot: LocalTriangle[] = current.map((t) => [
			t[0],
			t[1],
			t[2],
		]);
		const edgeUses = new Map<
			string,
			{ triangle: number; increasing: boolean }[]
		>();
		for (let ti = 0; ti < snapshot.length; ti++) {
			const t = snapshot[ti];
			for (let e = 0; e < 3; e++) {
				const u = t[e];
				const v = t[(e + 1) % 3];
				const key = u < v ? `${u},${v}` : `${v},${u}`;
				const uses = edgeUses.get(key) ?? [];
				uses.push({ triangle: ti, increasing: u < v });
				edgeUses.set(key, uses);
			}
		}
		const flippedTriangles = new Set<number>();
		let flippedAny = false;
		for (const [key, uses] of edgeUses) {
			if (uses.length !== 2) continue;
			if (
				flippedTriangles.has(uses[0].triangle) ||
				flippedTriangles.has(uses[1].triangle)
			) {
				continue;
			}
			// Interior edges have opposite winding in their two adjacent triangles.
			if (uses[0].increasing === uses[1].increasing) continue;
			const [uStr, vStr] = key.split(",");
			const u = parseInt(uStr, 10);
			const v = parseInt(vStr, 10);
			if (cofacial(u, v)) continue;
			const first = uses[0].increasing
				? snapshot[uses[0].triangle]
				: snapshot[uses[1].triangle];
			const second = uses[0].increasing
				? snapshot[uses[1].triangle]
				: snapshot[uses[0].triangle];
			const rotate = (t: LocalTriangle, start: number): LocalTriangle => [
				t[start],
				t[(start + 1) % 3],
				t[(start + 2) % 3],
			];
			const r1 = rotate(first, first.indexOf(u));
			const r2 = rotate(second, second.indexOf(v));
			const w = r1[2];
			const z = r2[2];
			if (cofacial(w, z)) continue;
			// IMPLIED WINDING ORDER APPLIES HERE
			// The quad around the shared edge is CCW (v, w, u, z); split along w-z instead of v-u.
			const new1: LocalTriangle = [w, u, z];
			const new2: LocalTriangle = [z, v, w];
			// Only flip when both diagonals lie inside the projected quad.
			const planeNormal = normalizeVector([
				normalOf(r1)[0] + normalOf(r2)[0],
				normalOf(r1)[1] + normalOf(r2)[1],
				normalOf(r1)[2] + normalOf(r2)[2],
			]);
			const signedArea = (a: Vertex, b: Vertex): number =>
				dotVectors(crossVectors(a, b), planeNormal);
			const pU = positions[u];
			const pV = positions[v];
			const pW = positions[w];
			const pZ = positions[z];
			const wSide = signedArea(
				subVectors(pW, pV),
				subVectors(pU, pV),
			);
			const zSide = signedArea(
				subVectors(pZ, pV),
				subVectors(pU, pV),
			);
			const vSide = signedArea(
				subVectors(pV, pW),
				subVectors(pZ, pW),
			);
			const uSide = signedArea(
				subVectors(pU, pW),
				subVectors(pZ, pW),
			);
			if (!(wSide * zSide < 0 && vSide * uSide < 0)) continue;
			if (pairCost(new1, new2) < pairCost(r1, r2) - 1e-9) {
				current[
					uses[0].increasing ? uses[0].triangle : uses[1].triangle
				] = new1;
				current[
					uses[0].increasing ? uses[1].triangle : uses[0].triangle
				] = new2;
				flippedTriangles.add(uses[0].triangle);
				flippedTriangles.add(uses[1].triangle);
				flippedAny = true;
			}
		}
		if (!flippedAny) break;
	}
	return current;
}

function cellCorner(
	cell: readonly [number, number, number],
	corner: Vertex,
): [number, number, number] {
	return [cell[0] + corner[0], cell[1] + corner[1], cell[2] + corner[2]];
}

function comparePoints(
	a: readonly [number, number, number],
	b: readonly [number, number, number],
): number {
	for (let i = 0; i < 3; i++) {
		if (a[i] !== b[i]) return a[i] - b[i];
	}
	return 0;
}

function sameVertex(a: Vertex, b: Vertex): boolean {
	return a[0] === b[0] && a[1] === b[1] && a[2] === b[2];
}

function gridPoint(
	start: Vertex,
	step: number,
	point: readonly [number, number, number],
): Vertex {
	return [
		start[0] + point[0] * step,
		start[1] + point[1] * step,
		start[2] + point[2] * step,
	];
}
