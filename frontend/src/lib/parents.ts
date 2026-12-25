import type { Person, Relation, Tree } from "../api/types";

export const parentIds = (tree: Tree, id: number) =>
  tree.relationships.filter((r) => r.type === "PARENT" && r.toId === id).map((r) => r.fromId);

export const spouseIds = (tree: Tree, id: number) =>
  tree.relationships.filter((r) => r.type === "SPOUSE" && (r.fromId === id || r.toId === id)).map((r) => (r.fromId === id ? r.toId : r.fromId));

/**
 * Children who have one recorded parent and may share the person about to be added as `relation` of `person`.
 * Without a second parent they hang from a line of their own instead of from the couple.
 */
export function childrenToShare(tree: Tree, person: Person, relation: Relation): Person[] {
  const parents = parentIds(tree, person.id);
  const partner = relation === "SPOUSE" ? person.id : relation === "PARENT" && parents.length === 1 ? parents[0] : null;
  if (partner == null) return [];
  return tree.persons.filter((p) => {
    const ps = parentIds(tree, p.id);
    return p.id !== person.id && p.canEdit && ps.length === 1 && ps[0] === partner;
  });
}

/** Partners of someone's only recorded parent: likely the missing second parent. */
export function missingParents(tree: Tree, person: Person): Person[] {
  const parents = parentIds(tree, person.id);
  if (parents.length !== 1) return [];
  const ids = spouseIds(tree, parents[0]);
  return tree.persons.filter((p) => ids.includes(p.id));
}
