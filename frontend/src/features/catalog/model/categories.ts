import type { CategoryTreeNode } from './types';

export interface FlatCategory {
  id: number;
  name: string;
  slug: string;
  depth: number;
}

/** Depth-first flat view of the category tree for selects and filter lists. */
export function flattenCategoryTree(
  nodes: CategoryTreeNode[],
  depth = 0,
): FlatCategory[] {
  const rows: FlatCategory[] = [];
  for (const node of nodes) {
    rows.push({ id: node.id, name: node.name, slug: node.slug, depth });
    rows.push(...flattenCategoryTree(node.children, depth + 1));
  }
  return rows;
}
