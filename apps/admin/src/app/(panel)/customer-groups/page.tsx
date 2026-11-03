import { GroupManager } from "@/components/groups/group-manager";

export const metadata = { title: "Müşteri grupları" };

export default function CustomerGroupsPage() {
   return (
      <div className="space-y-4">
         <h1 className="text-2xl font-semibold">Müşteri grupları</h1>
         <GroupManager />
      </div>
   );
}
