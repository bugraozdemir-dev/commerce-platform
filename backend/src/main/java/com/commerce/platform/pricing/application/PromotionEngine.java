package com.commerce.platform.pricing.application;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.IntStream;
import java.util.stream.LongStream;

/**
 * Kampanya seçimi ve indirim hesabı (ADR-0020). Saf fonksiyondur: veritabanı, saat ve rastgelelik yok.
 * Tutarlar KDV dahil, kuruş cinsindendir.
 */
public final class PromotionEngine {

    public enum EffectType { PERCENT, AMOUNT }

    public enum TargetType { BRAND, CATEGORY, PRODUCT, VARIANT }

    public enum Outcome { APPLIED, SUPERSEDED, NO_ELIGIBLE_LINES, MINIMUM_NOT_MET, CAP_REACHED }

    public record Target(TargetType type, UUID id) {}

    /** totalMinor: kalemin indirim öncesi tutarı (birim fiyat x adet). categoryIds ATALARI da içermeli. */
    public record Line(UUID variantId, UUID productId, UUID brandId, Set<UUID> categoryIds, long totalMinor) {}

    /** targets boşsa tüm kalemler hedeftir. percentBps: yüzde x 100 (PERCENT için), amountMinor: AMOUNT için. */
    public record Rule(UUID id, String name, String couponCode, boolean stackable, int priority, EffectType effect,
                       int percentBps, long amountMinor, Long maxDiscountMinor, Long minSubtotalMinor, Set<Target> targets) {}

    public record Applied(UUID promotionId, String name, String couponCode, long discountMinor) {}

    /** lineDiscounts: girdi kalemleriyle aynı sırada. outcomes: değerlendirilen her kampanyanın sonucu. */
    public record Result(long[] lineDiscounts, List<Applied> applied, Map<UUID, Outcome> outcomes) {}

    private record Candidate(Rule rule, long standaloneTotal) {}

    private PromotionEngine() {}

    public static Result evaluate(List<Line> lines, List<Rule> rules, int maxTotalBps) {
        int n = lines.size();
        long[] full = lines.stream().mapToLong(Line::totalMinor).toArray();
        long[] discounts = new long[n];
        Map<UUID, Outcome> outcomes = new LinkedHashMap<>();
        if (n == 0 || rules.isEmpty()) {
            return new Result(discounts, List.of(), outcomes);
        }

        // 1) Her kampanya tam fiyat üzerinden tek başına
        List<Candidate> candidates = new ArrayList<>();
        for (Rule r : rules) {
            boolean[] eligible = eligible(r, lines);
            long eligibleSubtotal = sumEligible(full, eligible);
            if (eligibleSubtotal == 0) {
                outcomes.put(r.id(), Outcome.NO_ELIGIBLE_LINES);
                continue;
            }
            if (r.minSubtotalMinor() != null && eligibleSubtotal < r.minSubtotalMinor()) {
                outcomes.put(r.id(), Outcome.MINIMUM_NOT_MET);
                continue;
            }
            long total = LongStream.of(compute(r, full, eligible)).sum();
            if (total <= 0) {
                outcomes.put(r.id(), Outcome.NO_ELIGIBLE_LINES);
                continue;
            }
            candidates.add(new Candidate(r, total));
        }

        // 2) Birleşemeyenler arasında en iyisi (beraberlik: yüksek öncelik, sonra küçük kimlik)
        Candidate best = candidates.stream().filter(c -> !c.rule().stackable())
            .max(Comparator.comparingLong(Candidate::standaloneTotal)
                .thenComparingInt((Candidate c) -> c.rule().priority())
                .thenComparing((Candidate c) -> c.rule().id(), Comparator.reverseOrder()))
            .orElse(null);
        for (Candidate c : candidates) {
            if (!c.rule().stackable() && c != best) {
                outcomes.put(c.rule().id(), Outcome.SUPERSEDED);
            }
        }

        // 3) Uygulama sırası: en iyi birleşemeyen, sonra birleşebilirler
        List<Rule> order = new ArrayList<>();
        if (best != null) {
            order.add(best.rule());
        }
        candidates.stream().filter(c -> c.rule().stackable()).map(Candidate::rule)
            .sorted(Comparator.comparingInt((Rule r) -> r.priority()).reversed().thenComparing(Rule::id))
            .forEach(order::add);

        // 4) Sırayla, KALAN tutar üzerinde; toplam üst sınıra kadar
        long grand = LongStream.of(full).sum();
        long cap = Math.multiplyExact(grand, (long) maxTotalBps) / 10_000L;
        long[] remaining = full.clone();
        long soFar = 0;
        List<Applied> applied = new ArrayList<>();
        for (Rule r : order) {
            long headroom = cap - soFar;
            if (headroom <= 0) {
                outcomes.put(r.id(), Outcome.CAP_REACHED);
                continue;
            }
            long[] per = compute(r, remaining, eligible(r, lines));
            long total = LongStream.of(per).sum();
            if (total <= 0) {
                outcomes.put(r.id(), Outcome.NO_ELIGIBLE_LINES);
                continue;
            }
            if (total > headroom) {
                per = allocate(headroom, per);
                total = headroom;
            }
            for (int i = 0; i < n; i++) {
                remaining[i] -= per[i];
                discounts[i] += per[i];
            }
            soFar += total;
            applied.add(new Applied(r.id(), r.name(), r.couponCode(), total));
            outcomes.put(r.id(), Outcome.APPLIED);
        }
        return new Result(discounts, applied, outcomes);
    }

    // ---------- hesap
    private static long[] compute(Rule r, long[] amounts, boolean[] eligible) {
        long[] per = new long[amounts.length];
        if (r.effect() == EffectType.PERCENT) {
            for (int i = 0; i < per.length; i++) {
                if (eligible[i] && amounts[i] > 0) {
                    per[i] = Math.multiplyExact(amounts[i], (long) r.percentBps()) / 10_000L; // tabana yuvarlar
                }
            }
        } else {
            long[] weights = new long[amounts.length];
            for (int i = 0; i < weights.length; i++) {
                weights[i] = eligible[i] ? Math.max(amounts[i], 0) : 0;
            }
            long eligibleSum = LongStream.of(weights).sum();
            per = allocate(Math.min(r.amountMinor(), eligibleSum), weights);
        }
        if (r.maxDiscountMinor() != null && LongStream.of(per).sum() > r.maxDiscountMinor()) {
            per = allocate(r.maxDiscountMinor(), per);
        }
        return per;
    }

    /** total tutarını ağırlıklarla orantılı dağıtır; kuruş farkı en büyük kalan paya göre (eşitlikte küçük sıra) verilir. Toplam her zaman total'dir (ağırlık toplamını aşmazsa). */
    public static long[] allocate(long total, long[] weights) {
        int n = weights.length;
        long[] out = new long[n];
        long weightSum = LongStream.of(weights).sum();
        if (total <= 0 || weightSum <= 0) {
            return out;
        }
        long target = Math.min(total, weightSum);
        BigInteger sum = BigInteger.valueOf(weightSum);
        BigInteger d = BigInteger.valueOf(target);
        long[] remainder = new long[n];
        long assigned = 0;
        for (int i = 0; i < n; i++) {
            BigInteger[] qr = d.multiply(BigInteger.valueOf(weights[i])).divideAndRemainder(sum);
            out[i] = qr[0].longValueExact();
            remainder[i] = qr[1].longValueExact();
            assigned += out[i];
        }
        long left = target - assigned;
        List<Integer> byRemainder = IntStream.range(0, n).boxed()
            .sorted((a, b) -> remainder[b] != remainder[a] ? Long.compare(remainder[b], remainder[a]) : Integer.compare(a, b))
            .toList();
        for (int i : byRemainder) {
            if (left == 0 || remainder[i] == 0) {
                break;
            }
            out[i]++;
            left--;
        }
        if (left != 0) {
            throw new IllegalStateException("Dağıtım tutarsız (kalan " + left + ")");
        }
        return out;
    }

    // ---------- hedefleme
    private static boolean[] eligible(Rule rule, List<Line> lines) {
        boolean[] out = new boolean[lines.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = rule.targets().isEmpty() || matches(rule.targets(), lines.get(i));
        }
        return out;
    }

    private static boolean matches(Set<Target> targets, Line line) {
        for (Target t : targets) {
            boolean hit = switch (t.type()) {
                case BRAND -> t.id().equals(line.brandId());
                case CATEGORY -> line.categoryIds() != null && line.categoryIds().contains(t.id());
                case PRODUCT -> t.id().equals(line.productId());
                case VARIANT -> t.id().equals(line.variantId());
            };
            if (hit) {
                return true;
            }
        }
        return false;
    }

    private static long sumEligible(long[] amounts, boolean[] eligible) {
        long sum = 0;
        for (int i = 0; i < amounts.length; i++) {
            if (eligible[i]) {
                sum += Math.max(amounts[i], 0);
            }
        }
        return sum;
    }
}
