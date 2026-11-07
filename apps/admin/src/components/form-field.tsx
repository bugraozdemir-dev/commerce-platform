import { Label } from "@/components/ui/label";

export function FormField({
   id,
   label,
   error,
   hint,
   children,
}: {
   id: string;
   label: string;
   error?: string;
   hint?: string;
   children: React.ReactNode;
}) {
   return (
      <div className="space-y-2">
         <Label htmlFor={id}>{label}</Label>
         {children}
         {hint && <p className="text-xs text-muted-foreground">{hint}</p>}
         {error && <p className="text-sm text-destructive">{error}</p>}
      </div>
   );
}
