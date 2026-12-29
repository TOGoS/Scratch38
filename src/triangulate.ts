import type { Vertex } from "./stl.ts";

type Point2 = [number, number];

const EPSILON = 1e-9;

/** Half the sum of cross products around each loop: the vector area of a face's loops together. */
export function vectorAreaOfLoops(
	loops: readonly (readonly Vertex[])[],
): Vertex {
	const sum: Vertex = [0, 0, 0];
	for (const loop of loops) {
		loop.forEach((a, i) => {
			const b = loop[(i + 1) % loop.length];
			sum[0] += a[1] * b[2] - a[2] * b[1];
			sum[1] += a[2] * b[0] - a[0] * b[2];
			sum[2] += a[0] * b[1] - a[1] * b[0];
		});
	}
	return [sum[0] / 2, sum[1] / 2, sum[2] / 2];
}

/** Projects onto the plane perpendicular to `axis`, keeping the orientation that matches the normal's sign on that axis. */
function project(v: Vertex, axis: number): Point2 {
	if (axis === 0) return [v[1], v[2]];
	if (axis === 1) return [v[2], v[0]];
	return [v[0], v[1]];
}

function cross2(o: Point2, a: Point2, b: Point2): number {
	return (a[0] - o[0]) * (b[1] - o[1]) - (a[1] - o[1]) * (b[0] - o[0]);
}

function signedArea2(loop: number[], pts: Point2[]): number {
	let sum = 0;
	loop.forEach((i, k) => {
		const a = pts[i];
		const b = pts[loop[(k + 1) % loop.length]];
		sum += a[0] * b[1] - a[1] * b[0];
	});
	return sum / 2;
}

/** Whether segments p1-p2 and q1-q2 cross at a point interior to both. */
function properlyCrosses(
	p1: Point2,
	p2: Point2,
	q1: Point2,
	q2: Point2,
): boolean {
	const d1 = cross2(p1, p2, q1);
	const d2 = cross2(p1, p2, q2);
	const d3 = cross2(q1, q2, p1);
	const d4 = cross2(q1, q2, p2);
	return d1 * d2 < 0 && d3 * d4 < 0;
}

function samePoint2(a: Point2, b: Point2): boolean {
	return a[0] === b[0] && a[1] === b[1];
}

/**
 * Whether ray `b -> p` points strictly into the polygon interior at directed boundary corner
 * `a -> b -> c` (where the polygon's interior lies to the left of `a -> b` and `b -> c`).
 */
function inCone(a: Point2, b: Point2, c: Point2, p: Point2): boolean {
	const turn = cross2(a, b, c);
	const convexOrStraight = turn > 0 ||
		(turn === 0 &&
			(a[0] - b[0]) * (c[0] - b[0]) + (a[1] - b[1]) * (c[1] - b[1]) <=
				0);
	if (convexOrStraight) {
		return cross2(a, b, p) > 0 && cross2(b, c, p) > 0;
	}
	return cross2(a, b, p) > 0 || cross2(b, c, p) > 0;
}

function pointOnClosedSegment(
	a: Point2,
	b: Point2,
	p: Point2,
	epsilon: number,
): boolean {
	if (Math.abs(cross2(a, b, p)) > epsilon) return false;
	return (p[0] - a[0]) * (p[0] - b[0]) + (p[1] - a[1]) * (p[1] - b[1]) <= 0;
}

/** Whether obstacle edge `c-d` crosses, touches, or overlaps bridge `a-b` apart from a shared endpoint. */
function blocksBridge(
	a: Point2,
	b: Point2,
	c: Point2,
	d: Point2,
	epsilon: number,
): boolean {
	if (
		(samePoint2(a, c) && samePoint2(b, d)) ||
		(samePoint2(a, d) && samePoint2(b, c))
	) {
		return true;
	}
	if (samePoint2(a, c)) {
		return pointOnClosedSegment(a, b, d, epsilon) ||
			pointOnClosedSegment(a, d, b, epsilon);
	}
	if (samePoint2(a, d)) {
		return pointOnClosedSegment(a, b, c, epsilon) ||
			pointOnClosedSegment(a, c, b, epsilon);
	}
	if (samePoint2(b, c)) {
		return pointOnClosedSegment(a, b, d, epsilon) ||
			pointOnClosedSegment(b, d, a, epsilon);
	}
	if (samePoint2(b, d)) {
		return pointOnClosedSegment(a, b, c, epsilon) ||
			pointOnClosedSegment(b, c, a, epsilon);
	}
	return properlyCrosses(a, b, c, d) ||
		pointOnClosedSegment(a, b, c, epsilon) ||
		pointOnClosedSegment(a, b, d, epsilon) ||
		pointOnClosedSegment(c, d, a, epsilon) ||
		pointOnClosedSegment(c, d, b, epsilon);
}

/**
 * Splits the region bounded by a face's loops into triangles. The loops are an outer boundary
 * and any holes, with the face's outward normal given by the loops' vector area. Holes are joined to the
 * outer boundary with bridges, and the result is ear-clipped. Triangles come out counter-clockwise
 * when viewed from outside, like the loops they came from.
 */
// IMPLIED WINDING ORDER APPLIES HERE
export function triangulateLoops(loops: Vertex[][]): Vertex[][] {
	const normal = vectorAreaOfLoops(loops);
	const axis = normal.reduce(
		(best, c, k) => (Math.abs(c) > Math.abs(normal[best]) ? k : best),
		0,
	);
	if (!(Math.abs(normal[axis]) > 0)) {
		throw new Error("cannot triangulate a polygon with no area");
	}
	const epsilon = Math.abs(normal[axis]) * EPSILON;
	// Projecting along an axis keeps orientation when the normal points along that axis, and reverses it otherwise.
	const sign = normal[axis] < 0 ? -1 : 1;
	
	const points: Vertex[] = [];
	const pts: Point2[] = [];
	const indexed = loops.map((loop) => {
		const indexes = loop.map((v) => {
			points.push(v);
			pts.push(project(v, axis));
			return points.length - 1;
		});
		return sign < 0 ? indexes.reverse() : indexes;
	});
	
	const outers = indexed.filter((loop) => signedArea2(loop, pts) > 0);
	if (outers.length !== 1) {
		throw new Error(
			"cannot triangulate a polygon made of several separate regions",
		);
	}
	const [outer] = outers;
	const holes = indexed.filter((loop) => loop !== outer);
	
	const edgesOf = (loop: number[]): [number, number][] =>
		loop.map((a, i) => [a, loop[(i + 1) % loop.length]]);
	const holeEdges = holes.flatMap(edgesOf);
	
	let ring = outer.slice();
	const byMaxX = [...holes].sort((a, b) =>
		Math.max(...b.map((i) => pts[i][0])) -
		Math.max(...a.map((i) => pts[i][0]))
	);
	for (const hole of byMaxX) {
		const m = hole.reduce(
			(best, i, k) =>
				pts[i][0] > pts[hole[best]][0] ||
					(pts[i][0] === pts[hole[best]][0] &&
						pts[i][1] < pts[hole[best]][1])
					? k
					: best,
			0,
		);
		const from = hole[m];
		const holePrev = pts[hole[(m - 1 + hole.length) % hole.length]];
		const holeCurr = pts[from];
		const holeNext = pts[hole[(m + 1) % hole.length]];
		const obstacles = [...edgesOf(ring), ...holeEdges];
		const distance = (i: number) =>
			(pts[ring[i]][0] - holeCurr[0]) ** 2 +
			(pts[ring[i]][1] - holeCurr[1]) ** 2;
		const candidates = ring.map((_, pos) => pos).sort((p, q) =>
			distance(p) - distance(q)
		);
		const pos = candidates.find((p) => {
			const to = ring[p];
			const ringPrev = pts[ring[(p - 1 + ring.length) % ring.length]];
			const ringCurr = pts[to];
			const ringNext = pts[ring[(p + 1) % ring.length]];
			if (samePoint2(holeCurr, ringCurr)) return false;
			if (!inCone(holePrev, holeCurr, holeNext, ringCurr)) return false;
			if (!inCone(ringPrev, ringCurr, ringNext, holeCurr)) return false;
			return obstacles.every(([c, d]) =>
				!blocksBridge(holeCurr, ringCurr, pts[c], pts[d], epsilon)
			);
		});
		if (pos === undefined) {
			throw new Error("cannot join a hole to the outline of its polygon");
		}
		const to = ring[pos];
		const holeFromM = [...hole.slice(m), ...hole.slice(0, m)];
		ring = [
			...ring.slice(0, pos + 1),
			...holeFromM,
			from,
			to,
			...ring.slice(pos + 1),
		];
	}
	
	const triangles: Vertex[][] = [];
	const emit = (a: number, b: number, c: number) => {
		triangles.push(
			sign < 0
				? [points[c], points[b], points[a]]
				: [points[a], points[b], points[c]],
		);
	};
	const containsOtherPoint = (a: number, b: number, c: number): boolean =>
		ring.some((r) => {
			if (r === a || r === b || r === c) return false;
			const p = pts[r];
			if (
				samePoint2(p, pts[a]) ||
				samePoint2(p, pts[b]) ||
				samePoint2(p, pts[c])
			) {
				return false;
			}
			return cross2(pts[a], pts[b], p) >= -epsilon &&
				cross2(pts[b], pts[c], p) >= -epsilon &&
				cross2(pts[c], pts[a], p) >= -epsilon;
		});
		
	while (ring.length > 3) {
		const n = ring.length;
		const spur = ring.findIndex((_, i) =>
			samePoint2(pts[ring[(i + n - 1) % n]], pts[ring[(i + 1) % n]])
		);
		if (spur >= 0) {
			const drop = new Set([spur, (spur + 1) % n]);
			ring = ring.filter((_, k) => !drop.has(k));
			continue;
		}
		const findEar = (minTurn: number, strict: boolean): number => {
			for (let i = 0; i < n; i++) {
				const a = ring[(i + n - 1) % n];
				const b = ring[i];
				const c = ring[(i + 1) % n];
				const turn = cross2(pts[a], pts[b], pts[c]);
				const ok = strict ? turn > minTurn : turn >= minTurn;
				if (ok && !containsOtherPoint(a, b, c)) return i;
			}
			return -1;
		};
		let index = findEar(epsilon, true);
		if (index < 0) index = findEar(0, true);
		if (index < 0) index = findEar(0, false);
		if (index < 0) {
			throw new Error(
				"cannot triangulate: the outline appears to cross itself",
			);
		}
		const a = ring[(index + n - 1) % n];
		const b = ring[index];
		const c = ring[(index + 1) % n];
		if (
			!samePoint2(pts[a], pts[b]) &&
			!samePoint2(pts[b], pts[c]) &&
			!samePoint2(pts[a], pts[c])
		) {
			emit(a, b, c);
		}
		ring.splice(index, 1);
	}
	if (
		ring.length === 3 &&
		!samePoint2(pts[ring[0]], pts[ring[1]]) &&
		!samePoint2(pts[ring[1]], pts[ring[2]]) &&
		!samePoint2(pts[ring[0]], pts[ring[2]])
	) {
		emit(ring[0], ring[1], ring[2]);
	}
	return triangles;
}
