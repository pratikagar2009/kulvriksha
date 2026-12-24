import { describe, expect, it } from "vitest";
import { computeKinship } from "./kinship";
import type { Person, Tree } from "../api/types";

const p = (id: number, firstName: string, gender: Person["gender"]): Person => ({
  id, firstName, lastName: "Agarwal", gender, living: true, birthDate: null, deathDate: null, phone: null, email: null, phoneLocked: false, emailLocked: false,
  profession: null, education: null, hobbies: null, city: null, bio: null, details: {}, placeholder: false,
  claimed: false, canEdit: false, canDelete: false,
});

// 1 Dadaji, 2 Dadiji, 3 Manoj, 4 Santosh, 5 Pratik, 6 Priya, 7 Vishnu, 8 Kanupriya, 9 Siddhartha
const tree: Tree = {
  rootId: 5, meId: 5,
  persons: [p(1, "Dadaji", "MALE"), p(2, "Dadiji", "FEMALE"), p(3, "Manoj", "MALE"), p(4, "Santosh", "FEMALE"),
    p(5, "Pratik", "MALE"), p(6, "Priya", "FEMALE"), p(7, "Vishnu", "MALE"), p(8, "Kanupriya", "FEMALE"), p(9, "Siddhartha", "MALE")],
  relationships: [
    { id: 1, type: "SPOUSE", fromId: 1, toId: 2 },
    { id: 2, type: "PARENT", fromId: 1, toId: 3 }, { id: 3, type: "PARENT", fromId: 2, toId: 3 },
    { id: 4, type: "PARENT", fromId: 1, toId: 7 }, { id: 5, type: "PARENT", fromId: 2, toId: 7 },
    { id: 6, type: "SPOUSE", fromId: 3, toId: 4 }, { id: 7, type: "SPOUSE", fromId: 7, toId: 8 },
    { id: 8, type: "PARENT", fromId: 3, toId: 5 }, { id: 9, type: "PARENT", fromId: 4, toId: 5 },
    { id: 10, type: "PARENT", fromId: 3, toId: 6 }, { id: 11, type: "PARENT", fromId: 4, toId: 6 },
    { id: 12, type: "PARENT", fromId: 7, toId: 9 }, { id: 13, type: "PARENT", fromId: 8, toId: 9 },
  ],
};

describe("kinship", () => {
  const k = computeKinship(tree, 5);
  it("labels close family", () => {
    expect(k.get(5)!.hi).toBe("You");
    expect(k.get(3)!.hi).toBe("Papa");
    expect(k.get(4)!.hi).toBe("Maa");
    expect(k.get(6)!.hi).toBe("Behen");
    expect(k.get(1)!.hi).toBe("Dada");
  });
  it("labels extended family", () => {
    expect(k.get(7)!.hi).toBe("Chacha / Tau");
    expect(k.get(8)!.hi).toBe("Chachi / Tai");
    expect(k.get(9)!.hi).toBe("Cousin Bhai");
  });
  it("re-centres on another person", () => {
    const s = computeKinship(tree, 9);
    expect(s.get(3)!.hi).toBe("Chacha / Tau");
    expect(s.get(6)!.hi).toBe("Cousin Behen");
  });
});
