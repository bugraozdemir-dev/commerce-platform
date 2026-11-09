import { NextResponse, type NextRequest } from "next/server";

// Hızlı ön kontrol: oturum cookie'si hiç yoksa giriş sayfasına gönder.
// Cookie'nin geçerli olup olmadığına panel düzeni (layout) bakar.
export function proxy(request: NextRequest) {
  if (!request.cookies.has("ADMIN_SESSION")) {
    const url = request.nextUrl.clone();
    url.pathname = "/login";
    url.search = "";
    return NextResponse.redirect(url);
  }
  return NextResponse.next();
}

// /api, Next.js iç dosyaları, /login ve uzantılı dosyalar (ikon, görsel) hariç her yolda çalış.
export const config = {
  matcher: ["/((?!api|_next|login|set-password|.*\\..*).*)"],
};
