// Marka bilgisi TEK yerde. Gerçek ad/slogan belli olunca yalnızca burayı değiştirin.
export const site = {
  name: "Mağazam",
  tagline: "İhtiyacınız olan her şey, güvenle kapınızda.",
  description:
    "Geniş ürün yelpazesi, KDV dahil net fiyatlar ve hızlı teslimat.",
  url: process.env.NEXT_PUBLIC_SITE_URL ?? "http://localhost:3000",
  termsVersion: process.env.NEXT_PUBLIC_TERMS_VERSION ?? "draft-1", // backend app.legal.terms-version ile aynı olmalıxs
};
