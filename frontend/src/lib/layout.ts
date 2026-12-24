import dagre from "@dagrejs/dagre";
import type { Person, Tree } from "../api/types";

export const NODE_W = 210;
export const NODE_H = 80;
export const UNION_SIZE = 16;

export interface LaidPerson { kind: "person"; id: string; person: Person; x: number; y: number }
export interface LaidUnion { kind: "union"; id: string; x: number; y: number; married: boolean }
export interface LaidEdge { id: string; source: string; target: string; kind: "toUnion" | "toChild" }

/**
 * Genealogy layout: each couple gets a small "union" node; their children hang from it.
 * dagre then places generations in rows (ancestors above, descendants below).
 */
export function layoutTree(tree: Tree): { nodes: Array<LaidPerson | LaidUnion>; edges: LaidEdge[] } {
  const g = new dagre.graphlib.Graph();
  g.setGraph({ rankdir: "TB", nodesep: 34, ranksep: 42, marginx: 40, marginy: 40 });
  g.setDefaultEdgeLabel(() => ({}));

  const persons = [...tree.persons].sort((a, b) =>
    (a.birthDate ?? "9999").localeCompare(b.birthDate ?? "9999") || a.id - b.id);
  persons.forEach((p) => g.setNode(`p${p.id}`, { width: NODE_W, height: NODE_H }));

  const unions = new Map<string, { a: number; b?: number; married: boolean }>();
  const unionKey = (a: number, b?: number) => (b == null ? `u${a}` : `u${Math.min(a, b)}-${Math.max(a, b)}`);
  const ensureUnion = (a: number, b: number | undefined, married: boolean) => {
    const k = unionKey(a, b);
    const u = unions.get(k);
    if (u) { u.married ||= married; return k; }
    unions.set(k, { a, b, married });
    return k;
  };

  for (const r of tree.relationships) if (r.type === "SPOUSE") ensureUnion(r.fromId, r.toId, true);

  const parentsOf = new Map<number, number[]>();
  for (const r of tree.relationships) if (r.type === "PARENT") parentsOf.set(r.toId, [...(parentsOf.get(r.toId) ?? []), r.fromId]);

  const edges: LaidEdge[] = [];
  const childEdges: Array<[string, number]> = [];
  for (const p of persons) {
    const ps = parentsOf.get(p.id);
    if (!ps?.length) continue;
    const k = ps.length >= 2 ? ensureUnion(ps[0], ps[1], false) : ensureUnion(ps[0], undefined, false);
    childEdges.push([k, p.id]);
  }

  for (const [k, u] of unions) {
    g.setNode(k, { width: UNION_SIZE, height: UNION_SIZE });
    g.setEdge(`p${u.a}`, k, { weight: 6, minlen: 1 });
    edges.push({ id: `e-${u.a}-${k}`, source: `p${u.a}`, target: k, kind: "toUnion" });
    if (u.b != null) {
      g.setEdge(`p${u.b}`, k, { weight: 6, minlen: 1 });
      edges.push({ id: `e-${u.b}-${k}`, source: `p${u.b}`, target: k, kind: "toUnion" });
    }
  }
  for (const [k, child] of childEdges) {
    g.setEdge(k, `p${child}`, { weight: 2, minlen: 1 });
    edges.push({ id: `e-${k}-${child}`, source: k, target: `p${child}`, kind: "toChild" });
  }

  dagre.layout(g);

  const nodes: Array<LaidPerson | LaidUnion> = [];
  for (const p of persons) {
    const n = g.node(`p${p.id}`);
    nodes.push({ kind: "person", id: `p${p.id}`, person: p, x: n.x - NODE_W / 2, y: n.y - NODE_H / 2 });
  }
  for (const [k, u] of unions) {
    const n = g.node(k);
    nodes.push({ kind: "union", id: k, x: n.x - UNION_SIZE / 2, y: n.y - UNION_SIZE / 2, married: u.married });
  }
  return { nodes, edges };
}

export const fullName = (p: { firstName: string; lastName: string | null }) =>
  [p.firstName, p.lastName].filter(Boolean).join(" ");

export const years = (p: Person) => {
  const b = p.birthDate?.slice(0, 4);
  const d = p.deathDate?.slice(0, 4);
  if (b && d) return `${b} – ${d}`;
  if (b) return p.living === false ? `${b} – ?` : `b. ${b}`;
  if (d) return `d. ${d}`;
  return "";
};

export const initials = (p: { firstName: string; lastName: string | null }) =>
  ((p.firstName?.[0] ?? "") + (p.lastName?.[0] ?? "")).toUpperCase();
