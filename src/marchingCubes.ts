import type { Bounds } from "./object3d.ts";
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
	const extent: Vertex = [
		bounds.max[0] - bounds.min[0],
		bounds.max[1] - bounds.min[1],
		bounds.max[2] - bounds.min[2],
	];
	if (extent[0] < 0 || extent[1] < 0 || extent[2] < 0) return [];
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
	for (let i = 0; i < counts[0]; i++) {
		for (let j = 0; j < counts[1]; j++) {
			for (let k = 0; k < counts[2]; k++) {
				values[valueIndex(i, j, k)] = distance([
					start[0] + i * step,
					start[1] + j * step,
					start[2] + k * step,
				]);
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
		const t = firstValue / (firstValue - secondValue);
		const position: Vertex = [
			start[0] + (first[0] + t * (second[0] - first[0])) * step,
			start[1] + (first[1] + t * (second[1] - first[1])) * step,
			start[2] + (first[2] + t * (second[2] - first[2])) * step,
		];
		const index = positions.length;
		positions.push(position);
		vertexIndexes.set(key, index);
		return index;
	};
	
	const triangles: Triangle[] = [];
	const addTriangle = (a: Vertex, b: Vertex, c: Vertex): void => {
		const normal = cross(subtract(b, a), subtract(c, a));
		if (dot(normal, normal) === 0) return;
		const centroid: Vertex = [
			(a[0] + b[0] + c[0]) / 3,
			(a[1] + b[1] + c[1]) / 3,
			(a[2] + b[2] + c[2]) / 3,
		];
		const gradient = gradientAt(distance, centroid, step);
		const triangle: Triangle = dot(normal, gradient) < 0
			? [a, c, b]
			: [a, b, c];
		triangles.push(triangle);
	};
	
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
				for (
					let entry = offset;
					entry < offset + CASE_SIZE;
					entry += 3
				) {
					if (TRIANGLE_CASES[entry] === "F") break;
					const indexes: Vertex[] = [];
					for (
						const edgeIndex of TRIANGLE_CASES.slice(
							entry,
							entry + 3,
						)
					) {
						const edge = EDGES[parseInt(edgeIndex, 16)];
						indexes.push(
							positions[
								vertexOnEdge(
									CORNERS,
									edge[0],
									edge[1],
									[i, j, k],
								)
							],
						);
					}
					addTriangle(indexes[0], indexes[1], indexes[2]);
				}
			}
		}
	}
	return triangles;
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

function gradientAt(
	distance: (point: Vertex) => number,
	point: Vertex,
	step: number,
): Vertex {
	const h = step / 2;
	return [
		distance([point[0] + h, point[1], point[2]]) -
		distance([point[0] - h, point[1], point[2]]),
		distance([point[0], point[1] + h, point[2]]) -
		distance([point[0], point[1] - h, point[2]]),
		distance([point[0], point[1], point[2] + h]) -
		distance([point[0], point[1], point[2] - h]),
	];
}

function subtract(a: Vertex, b: Vertex): Vertex {
	return [a[0] - b[0], a[1] - b[1], a[2] - b[2]];
}

function dot(a: Vertex, b: Vertex): number {
	return a[0] * b[0] + a[1] * b[1] + a[2] * b[2];
}

function cross(a: Vertex, b: Vertex): Vertex {
	return [
		a[1] * b[2] - a[2] * b[1],
		a[2] * b[0] - a[0] * b[2],
		a[0] * b[1] - a[1] * b[0],
	];
}
