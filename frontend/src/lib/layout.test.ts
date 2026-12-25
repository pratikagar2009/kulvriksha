import { describe, expect, it } from "vitest";
import { fullName, layoutTree, NODE_H, NODE_W, type LaidPerson } from "./layout";
import type { Person, Tree } from "../api/types";

type Couple = [number, number | null, number[], boolean?];

/** Odd ids are men, even ids women. Each entry: parent, other parent, children, married (default true). */
function build(...couples: Couple[]): Tree {
  const ids = new Set<number>();
  const relationships: Tree["relationships"] = [];
  const rel = (type: "SPOUSE" | "PARENT", fromId: number, toId: number) =>
    relationships.push({ id: relationships.length + 1, type, fromId, toId });
  for (const [a, b, children, married = true] of couples) {
    [a, b, ...children].forEach((i) => i != null && ids.add(i));
    if (b != null && married) rel("SPOUSE", a, b);
    for (const c of children) { rel("PARENT", a, c); if (b != null) rel("PARENT", b, c); }
  }
  const persons = [...ids].sort((a, b) => a - b).map((id): Person => ({
    id, firstName: `P${id}`, lastName: null, gender: id % 2 ? "MALE" : "FEMALE", living: true, birthDate: null, deathDate: null,
    phone: null, email: null, phoneLocked: false, emailLocked: false, avatarUrl: null, profession: null, education: null, hobbies: null, city: null,
    bio: null, details: {}, placeholder: false, claimed: false, canEdit: false, canDelete: false,
  }));
  return { rootId: 1, meId: 1, persons, relationships };
}

function lay(tree: Tree) {
  const out = layoutTree(tree);
  const people = out.nodes.filter((n): n is LaidPerson => n.kind === "person");
  const at = (id: number) => people.find((n) => n.person.id === id)!;
  const path = (id: string) => out.edges.find((e) => e.id === id)!.path;
  return { ...out, people, at, path };
}

const trees: Record<string, Tree> = {
  "three generations": build([1, 2, [3, 5, 7]], [3, 4, [9, 10, 11]], [5, 6, []], [7, 8, [13]]),
  "both spouses' parents": build([1, 2, [5, 7]], [3, 4, [6, 9]], [5, 6, [11, 12]]),
  "remarriage": build([1, 2, [5]], [1, 4, [7, 9]]),
  "three spouses": build([1, 2, [5]], [1, 4, [7]], [1, 6, [9]]),
  "single parent": build([1, null, [3, 4]], [3, null, [5]]),
  "unmarried parents": build([1, 2, [3], false]),
  "cousins marry": build([1, 2, [3, 5]], [3, 4, [7]], [5, 6, [8]], [7, 8, [9]]),
  "just one person": build([1, null, []]),
};

describe.each(Object.entries(trees))("layout: %s", (_, tree) => {
  const l = lay(tree);

  it("shows everyone, without overlaps", () => {
    expect(l.people).toHaveLength(tree.persons.length);
    for (const a of l.people) for (const b of l.people) {
      if (a.id < b.id) expect(Math.abs(a.x - b.x) >= NODE_W || Math.abs(a.y - b.y) >= NODE_H, `${a.id} and ${b.id}`).toBe(true);
    }
  });

  it("uses only horizontal and vertical lines with no small kinks", () => {
    for (const e of l.edges) {
      expect(e.path).toMatch(/^M-?[\d.]+ -?[\d.]+([HV]-?[\d.]+)+$/);
      const start = Number(e.path.slice(1).split(" ")[0]);
      for (const h of e.path.matchAll(/H(-?[\d.]+)/g)) expect(Math.abs(Number(h[1]) - start), e.path).toBeGreaterThan(20);
    }
  });

  it("never runs two families' lines on top of each other", () => {
    const segments = l.edges.flatMap((e) => {
      const family = e.id.split("-").slice(1, e.kind === "child" ? -1 : undefined).join("-");
      let [x, y] = e.path.slice(1).split(/[HV]/)[0].split(" ").map(Number);
      return [...e.path.matchAll(/([HV])(-?[\d.]+)/g)].map(([, dir, v]) => {
        const flat = dir === "H", to = Number(v), from = flat ? x : y, line = flat ? y : x;
        if (flat) x = to; else y = to;
        return { family, flat, line, lo: Math.min(from, to), hi: Math.max(from, to) };
      });
    });
    for (const a of segments) for (const b of segments) {
      if (a.family >= b.family || a.flat !== b.flat || Math.abs(a.line - b.line) > 3) continue;
      expect(Math.min(a.hi, b.hi) - Math.max(a.lo, b.lo), `${a.family} and ${b.family}`).toBeLessThanOrEqual(0);
    }
  });

  it("puts parents above their children", () => {
    for (const r of tree.relationships) if (r.type === "PARENT") expect(l.at(r.fromId).y).toBeLessThan(l.at(r.toId).y);
  });
});

describe("straight lines", () => {
  it("joins spouses side by side with one straight line", () => {
    const l = lay(trees["three generations"]);
    for (const [a, b] of [[1, 2], [3, 4], [5, 6], [7, 8]]) {
      expect(l.at(a).y).toBe(l.at(b).y);
      expect(l.path(`e-u${a}-${b}`)).toMatch(/^M\S+ \S+H\S+$/);
    }
  });

  it("drops straight down to an only child and to the middle of three", () => {
    const l = lay(trees["three generations"]);
    expect(l.path("e-u7-8-13")).toMatch(/^M\S+ \S+V\S+$/);
    const middle = [9, 10, 11].sort((a, b) => l.at(a).x - l.at(b).x)[1];
    expect(l.path(`e-u3-4-${middle}`)).toMatch(/^M\S+ \S+V\S+$/);
  });

  it("spaces brothers and sisters evenly", () => {
    const l = lay(trees["three generations"]);
    const [a, b, c] = [9, 10, 11].map((id) => l.at(id).x).sort((x, y) => x - y);
    expect(b - a).toBe(c - b);
  });

  it("puts a remarried person between their spouses", () => {
    const l = lay(trees.remarriage);
    const [a, b] = [l.at(2).x, l.at(4).x].sort((x, y) => x - y);
    expect(l.at(1).x).toBeGreaterThan(a);
    expect(l.at(1).x).toBeLessThan(b);
  });
});

it("marks someone who has passed away only by the prefix on their name", () => {
  const name = { firstName: "Manoj", lastName: "Agarwal" };
  expect(fullName({ ...name, living: false })).toBe("स्व. Manoj Agarwal");
  expect(fullName({ ...name, living: true })).toBe("Manoj Agarwal");
  expect(fullName({ ...name, living: null })).toBe("Manoj Agarwal");
});
