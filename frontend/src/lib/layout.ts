import dagre from "@dagrejs/dagre";
import type { Person, Tree } from "../api/types";

export const NODE_W = 210;
export const NODE_H = 80;
export const UNION_SIZE = 16;
const COUPLE_GAP = 48;
const BLOCK_GAP = 36;
const ROW_GAP = 84;
const LANE = 16;

export interface LaidPerson { kind: "person"; id: string; person: Person; x: number; y: number }
export interface LaidUnion { kind: "union"; id: string; x: number; y: number; married: boolean }
/** `path` is a ready-made SVG path of horizontal and vertical lines only. */
export interface LaidEdge { id: string; source: string; target: string; kind: "couple" | "child"; path: string }

/** People joined by marriage or shared children, side by side in one row. */
interface Block { id: string; members: number[]; width: number; x: number; row: number }
/** One set of parents (or a single parent) and their children. */
interface Family { id: string; a: number; b?: number; married: boolean; children: number[] }

/**
 * Genealogy layout. Each couple is one block, so spouses always sit side by side with a straight line between them.
 * dagre picks the generations and the left-to-right order; we then line parents up over their children ourselves,
 * so that connectors are straight wherever there is room.
 */
export function layoutTree(tree: Tree): { nodes: Array<LaidPerson | LaidUnion>; edges: LaidEdge[] } {
  const persons = [...tree.persons].sort((a, b) =>
    (a.birthDate ?? "9999").localeCompare(b.birthDate ?? "9999") || a.id - b.id);
  const byId = new Map(persons.map((p) => [p.id, p]));

  const families = buildFamilies(tree, persons, byId);
  const blocks = buildBlocks(persons, families, byId);
  const blockOf = new Map<number, Block>();
  for (const b of blocks) for (const m of b.members) blockOf.set(m, b);
  const parentFamily = new Map<number, Family>();
  for (const f of families) for (const c of f.children) parentFamily.set(c, f);

  orderWithDagre(blocks, families, blockOf);
  const rows: Block[][] = [];
  for (const b of blocks) (rows[b.row] ??= []).push(b);
  rows.forEach((r) => r.sort((a, b) => a.x - b.x));

  const slot = (id: number) => blockOf.get(id)!.members.indexOf(id);
  const cx = (id: number) => blockOf.get(id)!.x + slot(id) * (NODE_W + COUPLE_GAP) + NODE_W / 2;
  const adjacent = (f: Family) => f.b != null && Math.abs(slot(f.a) - slot(f.b)) === 1;
  const middle = (f: Family) => (f.b == null ? cx(f.a) : (cx(f.a) + cx(f.b)) / 2);
  /** Where the parents' line should come down: over the middle child if there is one, else halfway along. */
  const target = (f: Family) => {
    const xs = f.children.map(cx);
    const mid = (Math.min(...xs) + Math.max(...xs)) / 2;
    const near = xs.reduce((best, x) => (Math.abs(x - mid) < Math.abs(best - mid) ? x : best), xs[0]);
    return Math.abs(near - mid) <= NODE_W / 2 ? near : mid;
  };

  // In a couple, the one with parents in the tree goes on the side their parents are on.
  for (const row of rows) for (const b of row) {
    let pull = 0;
    b.members.forEach((m, i) => {
      const f = parentFamily.get(m);
      if (f) pull += (i - (b.members.length - 1) / 2) * (middle(f) - (b.x + b.width / 2));
    });
    if (pull < -NODE_W / 4) b.members.reverse();
  }

  // From here only dagre's order matters: pack each row evenly, then widen it only where the lines need it.
  for (const row of rows) {
    let x = -(row.reduce((t, b) => t + b.width + BLOCK_GAP, -BLOCK_GAP)) / 2;
    for (const b of row) { b.x = x; x += b.width + BLOCK_GAP; }
  }

  const settle = (row: Block[], shifts: Map<Block, number[]>) => {
    const wanted = row.map((b) => {
      const s = shifts.get(b);
      return { x: b.x + (s ? s.reduce((t, v) => t + v, 0) / s.length : 0), weight: s ? 1 : 0.01 };
    });
    spread(row.map((b) => b.width), wanted).forEach((x, i) => { row[i].x = x; });
  };
  const add = (m: Map<Block, number[]>, b: Block, v: number) => m.set(b, [...(m.get(b) ?? []), v]);
  for (let pass = 0; pass < 24; pass++) {
    for (const row of rows) {
      const shifts = new Map<Block, number[]>();
      for (const b of row) for (const m of b.members) {
        const f = parentFamily.get(m);
        if (f) add(shifts, b, middle(f) - target(f));
      }
      settle(row, shifts);
    }
    // Last word goes to this sweep: parents directly over their children.
    for (const row of [...rows].reverse()) {
      const shifts = new Map<Block, number[]>();
      for (const f of families) {
        const b = blockOf.get(f.a)!;
        if (f.children.length && row.includes(b)) add(shifts, b, target(f) - middle(f));
      }
      settle(row, shifts);
    }
  }
  for (const b of blocks) b.x = Math.round(b.x);

  // The heart may slide a little along the couple's line if that makes the line below it straight.
  const drop = new Map<Family, number>();
  for (const f of families) {
    const m = middle(f);
    const room = adjacent(f) ? (COUPLE_GAP - UNION_SIZE) / 2 : f.b == null ? NODE_W / 4 : 0;
    const want = f.children.length ? target(f) : m;
    drop.set(f, Math.abs(want - m) <= room ? want : m);
  }

  // Sibling bars that would overlap get their own height, so two families never look joined.
  const bars = new Map<string, number>();
  const lanes = rows.map(() => [] as number[]);
  const spans = families.flatMap((f) => [...new Set(f.children.map((c) => blockOf.get(c)!.row))].map((row) => {
    const xs = [drop.get(f)!, ...f.children.filter((c) => blockOf.get(c)!.row === row).map(cx)];
    return { key: `${f.id}@${row}`, row, from: Math.min(...xs), to: Math.max(...xs) };
  })).filter((s) => s.to > s.from).sort((a, b) => a.from - b.from);
  for (const s of spans) {
    const ends = lanes[s.row];
    let i = ends.findIndex((end) => end + LANE < s.from);
    if (i < 0) i = ends.length;
    ends[i] = s.to;
    bars.set(s.key, i);
  }

  const rowY: number[] = [];
  rows.forEach((_, i) => { rowY[i] = i === 0 ? 0 : rowY[i - 1] + NODE_H + ROW_GAP + Math.max(0, lanes[i].length - 1) * LANE; });
  const top = (id: number) => rowY[blockOf.get(id)!.row];

  const nodes: Array<LaidPerson | LaidUnion> = persons.map((p) =>
    ({ kind: "person", id: `p${p.id}`, person: p, x: cx(p.id) - NODE_W / 2, y: top(p.id) }));
  const edges: LaidEdge[] = [];
  for (const f of families) {
    const x = drop.get(f)!;
    let y = top(f.a) + NODE_H;
    let source = `p${f.a}`;
    if (f.b != null) {
      const [l, r] = cx(f.a) < cx(f.b) ? [f.a, f.b] : [f.b, f.a];
      const beside = adjacent(f);
      y = top(f.a) + (beside ? NODE_H / 2 : NODE_H + 18);
      edges.push({ id: `e-${f.id}`, source: `p${l}`, target: `p${r}`, kind: "couple",
        path: beside
          ? `M${cx(l) + NODE_W / 2} ${y}H${cx(r) - NODE_W / 2}`
          : `M${cx(l)} ${y - 18}V${y}H${cx(r)}V${y - 18}` });
      nodes.push({ kind: "union", id: f.id, x: x - UNION_SIZE / 2, y: y - UNION_SIZE / 2, married: f.married });
      source = f.id;
    }
    for (const c of f.children) {
      const row = blockOf.get(c)!.row;
      const bar = rowY[row] - ROW_GAP / 2 - (bars.get(`${f.id}@${row}`) ?? 0) * LANE;
      edges.push({ id: `e-${f.id}-${c}`, source, target: `p${c}`, kind: "child",
        path: cx(c) === x ? `M${x} ${y}V${top(c)}` : `M${x} ${y}V${bar}H${cx(c)}V${top(c)}` });
    }
  }
  return { nodes, edges };
}

function buildFamilies(tree: Tree, persons: Person[], byId: Map<number, Person>): Family[] {
  const out = new Map<string, Family>();
  const ensure = (a: number, b: number | undefined, married: boolean) => {
    const id = b == null ? `u${a}` : `u${Math.min(a, b)}-${Math.max(a, b)}`;
    let f = out.get(id);
    if (!f) out.set(id, (f = { id, a, b, married, children: [] }));
    f.married ||= married;
    return f;
  };
  const known = tree.relationships.filter((r) => byId.has(r.fromId) && byId.has(r.toId));
  for (const r of known) if (r.type === "SPOUSE") ensure(r.fromId, r.toId, true);
  const parentsOf = new Map<number, number[]>();
  for (const r of known) if (r.type === "PARENT") parentsOf.set(r.toId, [...(parentsOf.get(r.toId) ?? []), r.fromId]);
  for (const p of persons) {
    const ps = parentsOf.get(p.id);
    if (ps?.length) ensure(ps[0], ps[1], false).children.push(p.id);
  }
  return [...out.values()];
}

function buildBlocks(persons: Person[], families: Family[], byId: Map<number, Person>): Block[] {
  const partners = new Map<number, number[]>();
  for (const f of families) if (f.b != null) {
    partners.set(f.a, [...(partners.get(f.a) ?? []), f.b]);
    partners.set(f.b, [...(partners.get(f.b) ?? []), f.a]);
  }
  const blocks: Block[] = [];
  const seen = new Set<number>();
  const collect = (id: number, into: number[]) => {
    if (into.includes(id)) return into;
    into.push(id);
    for (const n of partners.get(id) ?? []) collect(n, into);
    return into;
  };
  for (const p of persons) {
    if (seen.has(p.id)) continue;
    const group = collect(p.id, []);
    // Start from someone with a single partner, so a remarried person sits between their spouses. Husband on the left.
    const ends = group.filter((id) => (partners.get(id) ?? []).length <= 1);
    const start = ends.find((id) => byId.get(id)!.gender === "MALE") ?? ends[0] ?? p.id;
    const members = collect(start, []);
    members.forEach((m) => seen.add(m));
    blocks.push({ id: `b${start}`, members, width: members.length * (NODE_W + COUPLE_GAP) - COUPLE_GAP, x: 0, row: 0 });
  }
  return blocks;
}

function orderWithDagre(blocks: Block[], families: Family[], blockOf: Map<number, Block>) {
  const g = new dagre.graphlib.Graph();
  g.setGraph({ rankdir: "TB", nodesep: BLOCK_GAP, ranksep: ROW_GAP });
  g.setDefaultEdgeLabel(() => ({}));
  for (const b of blocks) g.setNode(b.id, { width: b.width, height: NODE_H });
  for (const f of families) for (const c of f.children) {
    const from = blockOf.get(f.a)!.id, to = blockOf.get(c)!.id;
    if (from !== to) g.setEdge(from, to);
  }
  dagre.layout(g);
  const ys = [...new Set(blocks.map((b) => Math.round(g.node(b.id).y)))].sort((a, b) => a - b);
  for (const b of blocks) {
    const n = g.node(b.id);
    b.x = n.x - b.width / 2;
    b.row = ys.indexOf(Math.round(n.y));
  }
}

/** Closest positions to the wanted ones that keep the order and never overlap (weighted isotonic regression). */
function spread(widths: number[], wanted: Array<{ x: number; weight: number }>): number[] {
  const offsets: number[] = [];
  widths.forEach((_, i) => { offsets[i] = i === 0 ? 0 : offsets[i - 1] + widths[i - 1] + BLOCK_GAP; });
  const pools: Array<{ sum: number; weight: number; count: number }> = [];
  wanted.forEach((w, i) => {
    pools.push({ sum: (w.x - offsets[i]) * w.weight, weight: w.weight, count: 1 });
    while (pools.length > 1) {
      const b = pools[pools.length - 1], a = pools[pools.length - 2];
      if (a.sum / a.weight <= b.sum / b.weight) break;
      pools.splice(-2, 2, { sum: a.sum + b.sum, weight: a.weight + b.weight, count: a.count + b.count });
    }
  });
  return pools.flatMap((p) => Array<number>(p.count).fill(p.sum / p.weight)).map((x, i) => x + offsets[i]);
}

/** The स्व. prefix is the only sign that someone has passed away. */
export const fullName = (p: { firstName: string; lastName: string | null; living?: boolean | null }) =>
  [p.living === false && "स्व.", p.firstName, p.lastName].filter(Boolean).join(" ");

export const years = (p: Person) => {
  const b = p.birthDate?.slice(0, 4);
  const d = p.deathDate?.slice(0, 4);
  if (b && d) return `${b} – ${d}`;
  if (b) return `b. ${b}`;
  if (d) return `d. ${d}`;
  return "";
};

export const initials = (p: { firstName: string; lastName: string | null }) =>
  ((p.firstName?.[0] ?? "") + (p.lastName?.[0] ?? "")).toUpperCase();
