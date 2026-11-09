import { UserManager } from "@/components/users/user-manager";

export const metadata = { title: "Yönetici hesapları" };

export default function UsersPage() {
  return (
    <div className="space-y-4">
      <h1 className="text-2xl font-semibold">Yönetici hesapları</h1>
      <UserManager />
    </div>
  );
}
