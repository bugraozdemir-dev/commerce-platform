// Backend ile konuşan tek nokta. Yalnızca tarayıcıda (client component'lerde) kullanılır.

export class ApiError extends Error {
   constructor(
      public status: number,
      public code: string,
      message: string,
      public fieldErrors?: Record<string, string>,
   ) {
      super(message);
   }
}

function readCookie(name: string): string | undefined {
   return document.cookie
      .split("; ")
      .find((c) => c.startsWith(name + "="))
      ?.split("=")[1];
}

// Yazma isteklerinde (POST/PUT/...) CSRF token şart. Cookie yoksa backend'den bir tane ister.
async function csrfToken(): Promise<string> {
   let token = readCookie("XSRF-TOKEN");
   if (!token) {
      await fetch("/api/v1/admin/auth/csrf", { credentials: "same-origin" });
      token = readCookie("XSRF-TOKEN");
   }
   if (!token)
      throw new ApiError(0, "CSRF_UNAVAILABLE", "Güvenlik anahtarı alınamadı.");
   return decodeURIComponent(token);
}

export async function api<T>(
   path: string,
   options: {
      method?: "GET" | "POST" | "PUT" | "DELETE";
      body?: unknown;
      headers?: Record<string, string>;
   } = {},
): Promise<T> {
   const method = options.method ?? "GET";
   const headers: Record<string, string> = { ...(options.headers ?? {}) };
   if (options.body !== undefined) headers["Content-Type"] = "application/json";
   if (method !== "GET") headers["X-XSRF-TOKEN"] = await csrfToken();

   const res = await fetch(`/api/v1/admin${path}`, {
      method,
      headers,
      credentials: "same-origin",
      body:
         options.body !== undefined ? JSON.stringify(options.body) : undefined,
   });

   if (res.status === 204) return undefined as T;
   if (res.status === 401 && path !== "/auth/login") {
      // Bilinçli tam sayfa yönlendirmesi: oturum bitince istemci durumu da sıfırlansın.
      // eslint-disable-next-line @next/next/no-location-assign-relative-destination
      window.location.href = "/login";
   }

   const data = await res.json().catch(() => null);
   if (!res.ok) {
      throw new ApiError(
         res.status,
         data?.code ?? "ERROR",
         data?.message ?? "Beklenmeyen bir hata oluştu.",
         data?.fieldErrors,
      );
   }
   return data as T;
}

// Belge gibi ikili yanıtlar için. Hata gövdesi yine standart ApiError'a çevrilir.
export async function apiBlob(
   path: string,
): Promise<{ blob: Blob; contentType: string }> {
   const res = await fetch(`/api/v1/admin${path}`, {
      credentials: "same-origin",
   });
   if (res.status === 401) {
      // Bilinçli tam sayfa yönlendirmesi: oturum bitince istemci durumu da sıfırlansın.
      // eslint-disable-next-line @next/next/no-location-assign-relative-destination
      window.location.href = "/login";
   }
   if (!res.ok) {
      const data = await res.json().catch(() => null);
      throw new ApiError(
         res.status,
         data?.code ?? "ERROR",
         data?.message ?? "Beklenmeyen bir hata oluştu.",
         data?.fieldErrors,
      );
   }
   const blob = await res.blob();
   return { blob, contentType: blob.type };
}
