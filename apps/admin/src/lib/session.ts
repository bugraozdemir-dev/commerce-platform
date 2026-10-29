import { cache } from "react";
import { cookies } from "next/headers";

export type Me = { id: string; email: string; role: string };

const backend = process.env.BACKEND_URL ?? "http://localhost:8080";

// Sunucuda çalışır: gelen isteğin cookie'sini backend'e iletip "ben kimim?" diye sorar.
// cache(): aynı istek içinde layout ve sayfa ikisi de çağırsa backend'e tek istek gider.
export const getMe = cache(async (): Promise<Me | null> => {
   const jar = await cookies();
   if (!jar.has("ADMIN_SESSION")) return null;
   const cookieHeader = jar
      .getAll()
      .map((c) => `${c.name}=${c.value}`)
      .join("; ");
   try {
      const res = await fetch(`${backend}/api/v1/admin/auth/me`, {
         headers: { cookie: cookieHeader },
         cache: "no-store",
      });
      return res.ok ? ((await res.json()) as Me) : null;
   } catch {
      return null; // backend'e ulaşılamıyorsa oturumsuz say
   }
});
