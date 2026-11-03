import { MembershipList } from "@/components/memberships/membership-list";

export const metadata = { title: "Üyelik başvuruları" };

export default function MembershipsPage() {
   return (
      <div className="space-y-4">
         <h1 className="text-2xl font-semibold">Üyelik başvuruları</h1>
         <p className="text-sm text-muted-foreground">
            Öğrencilik gibi grup üyeliği başvurularını inceleyin. Belge karar
            anında silinir.
         </p>
         <MembershipList />
      </div>
   );
}
