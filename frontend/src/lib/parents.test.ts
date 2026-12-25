import { describe, expect, it } from "vitest";
import { childrenToShare, missingParents } from "./parents";
import type { Person, Tree } from "../api/types";

// 1 father, 2 his wife, 3 and 4 sons; 3 has both parents, 4 only the father. 5 is a son the user may not edit.
const person = (id: number) => ({ id, canEdit: id !== 5 }) as Person;
const rel = (type: "PARENT" | "SPOUSE", fromId: number, toId: number) => ({ id: fromId * 10 + toId, type, fromId, toId });
const tree = {
  rootId: 3, meId: 3, persons: [1, 2, 3, 4, 5].map(person),
  relationships: [rel("SPOUSE", 1, 2), rel("PARENT", 1, 3), rel("PARENT", 2, 3), rel("PARENT", 1, 4), rel("PARENT", 1, 5)],
} as Tree;
const ids = (ps: Person[]) => ps.map((p) => p.id);

describe("second parents", () => {
  it("suggests the parent's partner when only one parent is recorded", () => {
    expect(ids(missingParents(tree, person(4)))).toEqual([2]);
    expect(missingParents(tree, person(3))).toEqual([]);
    expect(missingParents(tree, person(1))).toEqual([]);
  });

  it("offers a new parent or spouse to children with one parent that the user can edit", () => {
    const before = { ...tree, relationships: [rel("PARENT", 1, 3), rel("PARENT", 1, 4), rel("PARENT", 1, 5)] } as Tree;
    expect(ids(childrenToShare(before, person(3), "PARENT"))).toEqual([4]);
    expect(ids(childrenToShare(before, person(1), "SPOUSE"))).toEqual([3, 4]);
    expect(childrenToShare(before, person(1), "CHILD")).toEqual([]);
  });
});
