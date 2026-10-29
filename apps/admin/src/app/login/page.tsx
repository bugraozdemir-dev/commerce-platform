"use client";

import { useState } from "react";
import { useRouter } from "next/navigation";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { z } from "zod";
import { api, ApiError } from "@/lib/api";
import { Button } from "@/components/ui/button";
import {
   Card,
   CardContent,
   CardDescription,
   CardHeader,
   CardTitle,
} from "@/components/ui/card";
import { Input } from "@/components/ui/input";
import { Label } from "@/components/ui/label";

const schema = z.object({
   email: z.string().email("Geçerli bir e-posta girin"),
   password: z.string().min(1, "Şifre gerekli"),
});
type FormValues = z.infer<typeof schema>;

export default function LoginPage() {
   const router = useRouter();
   const [serverError, setServerError] = useState<string | null>(null);
   const {
      register,
      handleSubmit,
      formState: { errors, isSubmitting },
   } = useForm<FormValues>({ resolver: zodResolver(schema) });

   async function onSubmit(values: FormValues) {
      setServerError(null);
      try {
         await api("/auth/login", { method: "POST", body: values });
         router.replace("/");
         router.refresh();
      } catch (e) {
         setServerError(
            e instanceof ApiError
               ? e.message
               : "Bağlantı hatası. Lütfen tekrar deneyin.",
         );
      }
   }

   return (
      <main className="flex min-h-screen items-center justify-center p-4">
         <Card className="w-full max-w-sm">
            <CardHeader>
               <CardTitle>Yönetim paneli</CardTitle>
               <CardDescription>Devam etmek için giriş yapın.</CardDescription>
            </CardHeader>
            <CardContent>
               <form
                  onSubmit={handleSubmit(onSubmit)}
                  noValidate
                  className="space-y-4"
               >
                  <div className="space-y-2">
                     <Label htmlFor="email">E-posta</Label>
                     <Input
                        id="email"
                        type="email"
                        autoComplete="username"
                        aria-invalid={!!errors.email}
                        {...register("email")}
                     />
                     {errors.email && (
                        <p className="text-sm text-destructive">
                           {errors.email.message}
                        </p>
                     )}
                  </div>
                  <div className="space-y-2">
                     <Label htmlFor="password">Şifre</Label>
                     <Input
                        id="password"
                        type="password"
                        autoComplete="current-password"
                        aria-invalid={!!errors.password}
                        {...register("password")}
                     />
                     {errors.password && (
                        <p className="text-sm text-destructive">
                           {errors.password.message}
                        </p>
                     )}
                  </div>
                  {serverError && (
                     <p role="alert" className="text-sm text-destructive">
                        {serverError}
                     </p>
                  )}
                  <Button
                     type="submit"
                     className="w-full"
                     disabled={isSubmitting}
                  >
                     {isSubmitting ? "Giriş yapılıyor..." : "Giriş yap"}
                  </Button>
               </form>
            </CardContent>
         </Card>
      </main>
   );
}
