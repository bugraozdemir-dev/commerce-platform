export const formatDate = (iso: string | null) =>
   iso ? new Date(iso).toLocaleDateString("tr-TR") : "—";

export const formatDateTime = (iso: string | null) =>
   iso
      ? new Date(iso).toLocaleString("tr-TR", {
           dateStyle: "short",
           timeStyle: "short",
        })
      : "—";
