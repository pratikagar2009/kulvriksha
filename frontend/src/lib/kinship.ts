import type { Gender, Tree } from "../api/types";

/**
 * Computes how every person relates to `egoId`, in Hindi kinship terms (with English fallback).
 * Steps: F/M parent, B/Z sibling, H/W spouse, S/D child (P, X, E, C when gender is unknown).
 */
export interface Kin {
  hi: string;
  en: string;
  path: string;
}

const TABLE: Record<string, [string, string]> = {
  "": ["You", "You"],
  F: ["Papa", "Father"], M: ["Maa", "Mother"], B: ["Bhai", "Brother"], Z: ["Behen", "Sister"],
  S: ["Beta", "Son"], D: ["Beti", "Daughter"], H: ["Pati", "Husband"], W: ["Patni", "Wife"],
  FF: ["Dada", "Grandfather (paternal)"], FM: ["Dadi", "Grandmother (paternal)"],
  MF: ["Nana", "Grandfather (maternal)"], MM: ["Nani", "Grandmother (maternal)"],
  FFF: ["Pardada", "Great-grandfather"], FFM: ["Pardadi", "Great-grandmother"],
  MMF: ["Parnana", "Great-grandfather"], MFF: ["Parnana", "Great-grandfather"],
  MFM: ["Parnani", "Great-grandmother"], MMM: ["Parnani", "Great-grandmother"],
  FB: ["Chacha / Tau", "Uncle (father's brother)"], FBW: ["Chachi / Tai", "Aunt (father's brother's wife)"],
  FZ: ["Bua", "Aunt (father's sister)"], FZH: ["Fufa", "Uncle (father's sister's husband)"],
  MB: ["Mama", "Uncle (mother's brother)"], MBW: ["Mami", "Aunt (mother's brother's wife)"],
  MZ: ["Mausi", "Aunt (mother's sister)"], MZH: ["Mausa", "Uncle (mother's sister's husband)"],
  FW: ["Sauteli Maa", "Step-mother"], MH: ["Sautele Pita", "Step-father"],
  BW: ["Bhabhi", "Sister-in-law (brother's wife)"], ZH: ["Jija", "Brother-in-law (sister's husband)"],
  BS: ["Bhatija", "Nephew"], BD: ["Bhatiji", "Niece"], ZS: ["Bhanja", "Nephew"], ZD: ["Bhanji", "Niece"],
  SW: ["Bahu", "Daughter-in-law"], DH: ["Damad", "Son-in-law"],
  SS: ["Pota", "Grandson"], SD: ["Poti", "Granddaughter"], DS: ["Nati", "Grandson"], DD: ["Natin", "Granddaughter"],
  HF: ["Sasur", "Father-in-law"], WF: ["Sasur", "Father-in-law"], HM: ["Saas", "Mother-in-law"], WM: ["Saas", "Mother-in-law"],
  WB: ["Saala", "Brother-in-law"], WZ: ["Saali", "Sister-in-law"], HB: ["Devar / Jeth", "Brother-in-law"],
  HZ: ["Nanad", "Sister-in-law"], HBW: ["Devrani / Jethani", "Sister-in-law"], WZH: ["Saadhu", "Brother-in-law"],
  WBW: ["Salhaj", "Sister-in-law"], ZHB: ["Jija ke Bhai", "Sister's brother-in-law"],
  FBS: ["Cousin Bhai", "Cousin (Chachera Bhai)"], FBD: ["Cousin Behen", "Cousin (Chacheri Behen)"],
  FZS: ["Cousin Bhai", "Cousin (Fuphera Bhai)"], FZD: ["Cousin Behen", "Cousin (Fupheri Behen)"],
  MBS: ["Cousin Bhai", "Cousin (Mamera Bhai)"], MBD: ["Cousin Behen", "Cousin (Mameri Behen)"],
  MZS: ["Cousin Bhai", "Cousin (Mausera Bhai)"], MZD: ["Cousin Behen", "Cousin (Mauseri Behen)"],
  FFB: ["Dada (Chacha Dada)", "Grand-uncle"], FFZ: ["Bua Dadi", "Grand-aunt"],
  BWF: ["Bhabhi ke Papa", "Brother's father-in-law"],
};

const EN: Record<string, string> = {
  F: "Father", M: "Mother", P: "Parent", B: "Brother", Z: "Sister", X: "Sibling",
  H: "Husband", W: "Wife", E: "Spouse", S: "Son", D: "Daughter", C: "Child",
};

const step = (kind: "parent" | "sibling" | "spouse" | "child", g: Gender): string => {
  const i = g === "MALE" ? 0 : g === "FEMALE" ? 1 : 2;
  return { parent: "FMP", sibling: "BZX", spouse: "HWE", child: "SDC" }[kind][i];
};

export function labelFor(path: string): { hi: string; en: string } {
  const hit = TABLE[path];
  if (hit) return { hi: hit[0], en: hit[1] };
  const en = path.split("").map((c) => EN[c] ?? "?").join("'s ");
  return { hi: "", en };
}

export function computeKinship(tree: Tree, egoId: number | null): Map<number, Kin> {
  const out = new Map<number, Kin>();
  if (egoId == null) return out;
  const gender = new Map(tree.persons.map((p) => [p.id, p.gender] as const));
  const parents = new Map<number, number[]>();
  const children = new Map<number, number[]>();
  const spouses = new Map<number, number[]>();
  const push = (m: Map<number, number[]>, k: number, v: number) => m.set(k, [...(m.get(k) ?? []), v]);
  for (const r of tree.relationships) {
    if (r.type === "PARENT") {
      push(parents, r.toId, r.fromId);
      push(children, r.fromId, r.toId);
    } else {
      push(spouses, r.fromId, r.toId);
      push(spouses, r.toId, r.fromId);
    }
  }
  const siblings = (id: number) => {
    const s = new Set<number>();
    for (const p of parents.get(id) ?? []) for (const c of children.get(p) ?? []) if (c !== id) s.add(c);
    return [...s];
  };

  const queue: Array<[number, string]> = [[egoId, ""]];
  const seen = new Set([egoId]);
  while (queue.length) {
    const [id, path] = queue.shift()!;
    const l = labelFor(path);
    out.set(id, { ...l, path });
    if (path.length >= 6) continue;
    const visit = (next: number, kind: "parent" | "sibling" | "spouse" | "child") => {
      if (seen.has(next)) return;
      seen.add(next);
      queue.push([next, path + step(kind, gender.get(next) ?? "OTHER")]);
    };
    (parents.get(id) ?? []).forEach((n) => visit(n, "parent"));
    siblings(id).forEach((n) => visit(n, "sibling"));
    (spouses.get(id) ?? []).forEach((n) => visit(n, "spouse"));
    (children.get(id) ?? []).forEach((n) => visit(n, "child"));
  }
  return out;
}
