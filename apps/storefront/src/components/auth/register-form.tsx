"use client";

import { useState } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { z } from "zod";
import { api, ApiError } from "@/lib/api";
import { safeNext } from "@/lib/safe-next";
import { site } from "@/lib/site";
import { onAuthChanged } from "@/hooks/use-me";
import type { Customer } from "@/lib/types";
import { Field, inputClass } from "@/components/form-field";
import { Button } from "@/components/ui/button";

const schema = z.object({
  firstName: z.string().trim().min(1, "Ad gerekli").max(100),
  lastName: z.string().trim().min(1, "Soyad gerekli").max(100),
  email: z
    .string()
    .trim()
    .regex(/^[^\s@]+@[^\s@]+\.[^\s@]+$/, "Geçerli bir e-posta girin")
    .regex(/^[!-~]+$/, "E-posta yalnızca ASCII karakter içermeli"),
  password: z
    .string()
    .min(10, "Şifre en az 10 karakter olmalı")
    .refine(
      (v) => new TextEncoder().encode(v).length <= 72,
      "Şifre en fazla 72 bayt olabilir",
    ),
  terms: z.boolean().refine((v) => v, "Üyelik sözleşmesini kabul etmelisiniz"),
  marketing: z.boolean(),
});
type FormValues = z.infer<typeof schema>;

export function RegisterForm({ next }: { next?: string }) {
  const router = useRouter();
  const queryClient = useQueryClient();
  const [formError, setFormError] = useState<string | null>(null);
  const {
    register,
    handleSubmit,
    setError,
    formState: { errors },
  } = useForm<FormValues>({
    resolver: zodResolver(schema),
    defaultValues: {
      firstName: "",
      lastName: "",
      email: "",
      password: "",
      terms: false,
      marketing: false,
    },
  });

  const create = useMutation({
    mutationFn: (v: FormValues) =>
      api<Customer>("/auth/register", {
        method: "POST",
        body: {
          email: v.email.trim().toLowerCase(),
          password: v.password,
          firstName: v.firstName.trim(),
          lastName: v.lastName.trim(),
          termsAccepted: true,
          termsVersion: site.termsVersion,
          marketingConsent: v.marketing,
        },
      }),
    onSuccess: async (me) => {
      await onAuthChanged(queryClient, me);
      router.push(safeNext(next));
    },
    onError: (e) => {
      if (!(e instanceof ApiError))
        return setFormError("Bağlantı hatası. Lütfen tekrar deneyin.");
      if (e.code === "EMAIL_TAKEN")
        return setError("email", { message: e.message });
      if (e.code === "TERMS_VERSION_MISMATCH")
        return setFormError(
          "Üyelik sözleşmesi güncellendi. Lütfen sayfayı yenileyip tekrar deneyin (yapılandırma: NEXT_PUBLIC_TERMS_VERSION).",
        );
      setFormError(
        e.message +
          (e.fieldErrors ? " " + Object.values(e.fieldErrors).join(" ") : ""),
      );
    },
  });

  return (
    <form
      noValidate
      className="mx-auto max-w-sm space-y-4"
      onSubmit={handleSubmit((v) => {
        setFormError(null);
        create.mutate(v);
      })}
    >
      <div className="grid grid-cols-2 gap-3">
        <Field id="firstName" label="Ad" error={errors.firstName?.message}>
          <input
            id="firstName"
            autoComplete="given-name"
            aria-invalid={!!errors.firstName}
            className={inputClass}
            {...register("firstName")}
          />
        </Field>
        <Field id="lastName" label="Soyad" error={errors.lastName?.message}>
          <input
            id="lastName"
            autoComplete="family-name"
            aria-invalid={!!errors.lastName}
            className={inputClass}
            {...register("lastName")}
          />
        </Field>
      </div>
      <Field id="email" label="E-posta" error={errors.email?.message}>
        <input
          id="email"
          type="email"
          autoComplete="email"
          aria-invalid={!!errors.email}
          className={inputClass}
          {...register("email")}
        />
      </Field>
      <Field
        id="password"
        label="Şifre"
        error={errors.password?.message}
        hint="En az 10 karakter."
      >
        <input
          id="password"
          type="password"
          autoComplete="new-password"
          aria-invalid={!!errors.password}
          className={inputClass}
          {...register("password")}
        />
      </Field>
      <label className="flex items-start gap-2 text-sm">
        <input
          type="checkbox"
          className="mt-0.5 size-4"
          {...register("terms")}
        />
        <span>
          <Link href="/yasal/uyelik" target="_blank" className="underline">
            Üyelik sözleşmesini
          </Link>{" "}
          okudum, kabul ediyorum.
        </span>
      </label>
      {errors.terms && (
        <p className="text-sm text-destructive">{errors.terms.message}</p>
      )}
      <label className="flex items-start gap-2 text-sm">
        <input
          type="checkbox"
          className="mt-0.5 size-4"
          {...register("marketing")}
        />
        <span>
          Kampanya ve duyuru e-postaları almak istiyorum (isteğe bağlı,
          istediğiniz zaman vazgeçebilirsiniz).
        </span>
      </label>
      {formError && (
        <p role="alert" className="text-sm text-destructive">
          {formError}
        </p>
      )}
      <Button type="submit" className="h-11 w-full" disabled={create.isPending}>
        {create.isPending ? "Oluşturuluyor..." : "Hesap oluştur"}
      </Button>
      <p className="text-sm">
        Zaten hesabınız var mı?{" "}
        <Link
          href={next ? `/giris?devam=${encodeURIComponent(next)}` : "/giris"}
          className="underline"
        >
          Giriş yapın
        </Link>
      </p>
    </form>
  );
}
