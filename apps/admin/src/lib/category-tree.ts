import type { Category } from "@/lib/types";

export type CategoryNode = Category & { depth: number };

const byOrder = (a: Category, b: Category) =>
   a.sortOrder - b.sortOrder || a.name.localeCompare(b.name, "tr");

// Backend düz liste döner; burada ebeveyn-çocuk sırasına dizip girinti derinliğini hesaplıyoruz.
export function flattenTree(categories: Category[]): CategoryNode[] {
   const ids = new Set(categories.map((c) => c.id));
   const children = new Map<string | null, Category[]>();
   for (const c of categories) {
      const key = c.parentId && ids.has(c.parentId) ? c.parentId : null;
      children.set(key, [...(children.get(key) ?? []), c]);
   }
   const out: CategoryNode[] = [];
   const walk = (parent: string | null, depth: number) => {
      if (depth > 20) return; // koruma: bozuk veri sonsuz döngüye sokmasın
      for (const c of [...(children.get(parent) ?? [])].sort(byOrder)) {
         out.push({ ...c, depth });
         walk(c.id, depth + 1);
      }
   };
   walk(null, 0);
   return out;
}

// Bir kategorinin tüm alt dalı. Üst kategori seçerken kendisini ve alt dallarını dışarıda bırakmak için.
export function descendantIds(categories: Category[], id: string): Set<string> {
   const result = new Set<string>();
   const stack = [id];
   while (stack.length > 0) {
      const current = stack.pop()!;
      for (const c of categories) {
         if (c.parentId === current && !result.has(c.id)) {
            result.add(c.id);
            stack.push(c.id);
         }
      }
   }
   return result;
}
