import type { CategoryItem } from "@/lib/types";

export type CategoryNode = CategoryItem & { children: CategoryNode[] };

export function buildTree(items: CategoryItem[]): CategoryNode[] {
  const nodes = new Map<string, CategoryNode>(
    items.map((c) => [c.id, { ...c, children: [] }]),
  );
  const roots: CategoryNode[] = [];
  for (const node of nodes.values()) {
    const parent = node.parentId ? nodes.get(node.parentId) : undefined;
    (parent ? parent.children : roots).push(node);
  }
  return roots;
}

/** Seçili kategorinin kendisi ve ataları (slug kümesi): ağaçta açık gösterilecek dallar. */
export function activePath(
  items: CategoryItem[],
  slug: string | undefined,
): Set<string> {
  const path = new Set<string>();
  let current = items.find((c) => c.slug === slug);
  while (current) {
    path.add(current.slug);
    current = items.find((c) => c.id === current?.parentId);
  }
  return path;
}
