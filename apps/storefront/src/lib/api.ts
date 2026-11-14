// Tarayıcıda backend ile konuşan tek nokta (same-origin /api yönlendirmesi). Müşteri CSRF çerezi: CUSTOMER-XSRF-TOKEN.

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

async function csrfToken(): Promise<string> {
  let token = readCookie("CUSTOMER-XSRF-TOKEN");
  if (!token) {
    await fetch("/api/v1/auth/csrf", { credentials: "same-origin" });
    token = readCookie("CUSTOMER-XSRF-TOKEN");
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

  const res = await fetch(`/api/v1${path}`, {
    method,
    headers,
    credentials: "same-origin",
    body: options.body !== undefined ? JSON.stringify(options.body) : undefined,
  });
  if (res.status === 204) return undefined as T;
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

// Giriş/çıkıştan sonra oturum değişir; CSRF çerezini yeniden alır.
export async function refreshCsrf(): Promise<void> {
  await fetch("/api/v1/auth/csrf", { credentials: "same-origin" });
}

export async function apiUpload<T>(path: string, form: FormData): Promise<T> {
  const res = await fetch(`/api/v1${path}`, {
    method: "POST",
    headers: { "X-XSRF-TOKEN": await csrfToken() },
    credentials: "same-origin",
    body: form,
  });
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
