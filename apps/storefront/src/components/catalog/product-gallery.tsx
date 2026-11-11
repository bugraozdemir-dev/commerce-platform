"use client";

import { useState } from "react";
import { ImageOff } from "lucide-react";
import type { ProductDetailData } from "@/lib/types";

export function ProductGallery({
  images,
  name,
}: {
  images: ProductDetailData["images"];
  name: string;
}) {
  const [index, setIndex] = useState(0);
  if (images.length === 0) {
    return (
      <div className="flex aspect-square items-center justify-center rounded-xl bg-muted text-muted-foreground">
        <ImageOff className="size-10" aria-label="Görsel yok" />
      </div>
    );
  }
  const current = images[Math.min(index, images.length - 1)];
  return (
    <div className="space-y-3">
      <div className="aspect-square overflow-hidden rounded-xl bg-muted">
        {/* eslint-disable-next-line @next/next/no-img-element */}
        <img
          src={current.url}
          alt={current.alt ?? name}
          className="size-full object-cover"
        />
      </div>
      {images.length > 1 && (
        <ul className="flex gap-2 overflow-x-auto">
          {images.map((img, i) => (
            <li key={img.id}>
              <button
                type="button"
                onClick={() => setIndex(i)}
                aria-label={`${i + 1}. görseli göster`}
                aria-current={i === index}
                className={`size-16 shrink-0 overflow-hidden rounded-lg border-2 ${i === index ? "border-primary" : "border-transparent"}`}
              >
                {/* eslint-disable-next-line @next/next/no-img-element */}
                <img src={img.url} alt="" className="size-full object-cover" />
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  );
}
