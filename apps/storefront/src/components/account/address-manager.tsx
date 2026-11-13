"use client";

import { useState } from "react";
import { useForm } from "react-hook-form";
import { zodResolver } from "@hookform/resolvers/zod";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { z } from "zod";
import { api, ApiError } from "@/lib/api";
import type { SavedAddress } from "@/lib/types";
import { Field, inputClass } from "@/components/form-field";
import { Button } from "@/components/ui/button";

const schema = z.object({
  label: z.string().trim().min(1, "Adres adı gerekli (örn. Ev)").max(50),
  recipientName: z.string().trim().min(2, "Ad soyad gerekli").max(200),
  phone: z
    .string()
    .refine(
      (v) => v.replace(/\D/g, "").length >= 10,
      "Geçerli bir cep telefonu girin (örn. 0532 123 45 67)",
    ),
  province: z.string().trim().min(1, "İl gerekli").max(100),
  district: z.string().trim().min(1, "İlçe gerekli").max(100),
  neighborhood: z.string().max(150),
  addressLine: z.string().trim().min(5, "Açık adres gerekli").max(500),
  postalCode: z
    .string()
    .refine(
      (v) => v === "" || /^[0-9]{5}$/.test(v),
      "Posta kodu 5 haneli olmalı",
    ),
  makeDefault: z.boolean(),
});
type FormValues = z.infer<typeof schema>;

const errorText = (e: unknown) =>
  e instanceof ApiError ? e.message : "Bağlantı hatası. Lütfen tekrar deneyin.";

function AddressForm({
  address,
  onDone,
}: {
  address?: SavedAddress;
  onDone: () => void;
}) {
  const queryClient = useQueryClient();
  const [formError, setFormError] = useState<string | null>(null);
  const {
    register,
    handleSubmit,
    formState: { errors },
  } = useForm<FormValues>({
    resolver: zodResolver(schema),
    defaultValues: {
      label: address?.label ?? "",
      recipientName: address?.recipientName ?? "",
      phone: address?.phone ?? "",
      province: address?.province ?? "",
      district: address?.district ?? "",
      neighborhood: address?.neighborhood ?? "",
      addressLine: address?.addressLine ?? "",
      postalCode: address?.postalCode ?? "",
      makeDefault: address?.defaultAddress ?? false,
    },
  });
  const save = useMutation({
    mutationFn: (v: FormValues) => {
      const body = {
        ...v,
        label: v.label.trim(),
        neighborhood: v.neighborhood.trim() || null,
        postalCode: v.postalCode || null,
      };
      return address
        ? api<SavedAddress>(`/me/addresses/${address.id}`, {
            method: "PUT",
            body,
          })
        : api<SavedAddress>("/me/addresses", { method: "POST", body });
    },
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ["addresses"] });
      onDone();
    },
    onError: (e) => setFormError(errorText(e)),
  });

  return (
    <form
      noValidate
      className="space-y-4 rounded-xl border p-4"
      onSubmit={handleSubmit((v) => {
        setFormError(null);
        save.mutate(v);
      })}
    >
      <div className="grid gap-4 sm:grid-cols-2">
        <Field id="a-label" label="Adres adı" error={errors.label?.message}>
          <input
            id="a-label"
            aria-invalid={!!errors.label}
            className={inputClass}
            {...register("label")}
          />
        </Field>
        <Field
          id="a-name"
          label="Ad soyad"
          error={errors.recipientName?.message}
        >
          <input
            id="a-name"
            aria-invalid={!!errors.recipientName}
            className={inputClass}
            {...register("recipientName")}
          />
        </Field>
        <Field id="a-phone" label="Cep telefonu" error={errors.phone?.message}>
          <input
            id="a-phone"
            type="tel"
            aria-invalid={!!errors.phone}
            className={inputClass}
            {...register("phone")}
          />
        </Field>
        <Field id="a-province" label="İl" error={errors.province?.message}>
          <input
            id="a-province"
            aria-invalid={!!errors.province}
            className={inputClass}
            {...register("province")}
          />
        </Field>
        <Field id="a-district" label="İlçe" error={errors.district?.message}>
          <input
            id="a-district"
            aria-invalid={!!errors.district}
            className={inputClass}
            {...register("district")}
          />
        </Field>
        <Field
          id="a-hood"
          label="Mahalle (isteğe bağlı)"
          error={errors.neighborhood?.message}
        >
          <input
            id="a-hood"
            className={inputClass}
            {...register("neighborhood")}
          />
        </Field>
        <Field
          id="a-postal"
          label="Posta kodu (isteğe bağlı)"
          error={errors.postalCode?.message}
        >
          <input
            id="a-postal"
            inputMode="numeric"
            aria-invalid={!!errors.postalCode}
            className={inputClass}
            {...register("postalCode")}
          />
        </Field>
      </div>
      <Field id="a-line" label="Açık adres" error={errors.addressLine?.message}>
        <input
          id="a-line"
          aria-invalid={!!errors.addressLine}
          className={inputClass}
          {...register("addressLine")}
        />
      </Field>
      <label className="flex items-center gap-2 text-sm">
        <input
          type="checkbox"
          className="size-4"
          {...register("makeDefault")}
        />{" "}
        Varsayılan adres yap
      </label>
      {formError && (
        <p role="alert" className="text-sm text-destructive">
          {formError}
        </p>
      )}
      <div className="flex gap-2">
        <Button type="submit" disabled={save.isPending}>
          {save.isPending ? "Kaydediliyor..." : "Kaydet"}
        </Button>
        <Button type="button" variant="outline" onClick={onDone}>
          Vazgeç
        </Button>
      </div>
    </form>
  );
}

export function AddressManager() {
  const queryClient = useQueryClient();
  const [editing, setEditing] = useState<SavedAddress | "new" | null>(null);
  const [confirming, setConfirming] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const addresses = useQuery({
    queryKey: ["addresses"],
    queryFn: () => api<SavedAddress[]>("/me/addresses"),
  });

  const refresh = () =>
    queryClient.invalidateQueries({ queryKey: ["addresses"] });
  const remove = useMutation({
    mutationFn: (id: string) =>
      api(`/me/addresses/${id}`, { method: "DELETE" }),
    onSuccess: () => {
      setConfirming(null);
      refresh();
    },
    onError: (e) => setError(errorText(e)),
  });
  const makeDefault = useMutation({
    mutationFn: (id: string) =>
      api(`/me/addresses/${id}/default`, { method: "POST" }),
    onSuccess: refresh,
    onError: (e) => setError(errorText(e)),
  });

  if (addresses.isPending)
    return (
      <div className="h-32 animate-pulse rounded-xl bg-muted" aria-hidden />
    );
  if (addresses.error)
    return <p role="alert">Adresler yüklenemedi. Lütfen sayfayı yenileyin.</p>;

  return (
    <div className="max-w-3xl space-y-4">
      {error && (
        <p role="alert" className="text-sm text-destructive">
          {error}
        </p>
      )}
      {addresses.data.length === 0 && editing === null && (
        <p className="text-muted-foreground">Kayıtlı adresiniz yok.</p>
      )}
      <ul className="space-y-3">
        {addresses.data.map((a) => (
          <li key={a.id}>
            {editing !== "new" && editing?.id === a.id ? (
              <AddressForm address={a} onDone={() => setEditing(null)} />
            ) : (
              <div className="flex flex-wrap items-start justify-between gap-3 rounded-xl border p-4 text-sm">
                <div>
                  <p className="font-medium">
                    {a.label}{" "}
                    {a.defaultAddress && (
                      <span className="ml-1 rounded-full bg-secondary px-2 py-0.5 text-xs">
                        Varsayılan
                      </span>
                    )}
                  </p>
                  <p>
                    {a.recipientName} · {a.phone}
                  </p>
                  <p className="text-muted-foreground">
                    {a.addressLine}
                    {a.neighborhood ? `, ${a.neighborhood}` : ""}, {a.district}{" "}
                    / {a.province} {a.postalCode ?? ""}
                  </p>
                </div>
                <div className="flex flex-wrap gap-2">
                  {!a.defaultAddress && (
                    <Button
                      size="sm"
                      variant="outline"
                      disabled={makeDefault.isPending}
                      onClick={() => {
                        setError(null);
                        makeDefault.mutate(a.id);
                      }}
                    >
                      Varsayılan yap
                    </Button>
                  )}
                  <Button
                    size="sm"
                    variant="outline"
                    onClick={() => setEditing(a)}
                  >
                    Düzenle
                  </Button>
                  {confirming === a.id ? (
                    <>
                      <Button
                        size="sm"
                        variant="destructive"
                        disabled={remove.isPending}
                        onClick={() => {
                          setError(null);
                          remove.mutate(a.id);
                        }}
                      >
                        Evet, sil
                      </Button>
                      <Button
                        size="sm"
                        variant="outline"
                        onClick={() => setConfirming(null)}
                      >
                        Vazgeç
                      </Button>
                    </>
                  ) : (
                    <Button
                      size="sm"
                      variant="ghost"
                      onClick={() => setConfirming(a.id)}
                    >
                      Sil
                    </Button>
                  )}
                </div>
              </div>
            )}
          </li>
        ))}
      </ul>
      {editing === "new" ? (
        <AddressForm onDone={() => setEditing(null)} />
      ) : (
        <Button onClick={() => setEditing("new")}>Yeni adres ekle</Button>
      )}
    </div>
  );
}
