export const formatDate = (iso: string | null) =>
   iso ? new Date(iso).toLocaleDateString("tr-TR") : "—";

export const formatDateTime = (iso: string | null) =>
   iso
      ? new Date(iso).toLocaleString("tr-TR", {
           dateStyle: "short",
           timeStyle: "short",
        })
      : "—";

// <input type="datetime-local"> değeri ("2026-11-05T14:30", yerel saat) ile ISO zamanı arasında çeviri.
export function toLocalInput(iso: string | null): string {
   if (!iso) return "";
   const d = new Date(iso);
   const pad = (n: number) => String(n).padStart(2, "0");
   return `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())}T${pad(d.getHours())}:${pad(d.getMinutes())}`;
}

export function fromLocalInput(value: string): string | null {
   return value.trim() === "" ? null : new Date(value).toISOString();
}
