package com.commerce.platform;

import com.commerce.platform.pricing.application.PromotionEngine;
import com.commerce.platform.pricing.application.PromotionEngine.*;
import org.junit.jupiter.api.Test;

import java.util.*;
import java.util.stream.LongStream;

import static org.assertj.core.api.Assertions.assertThat;

class PromotionEngineTest {

    private static final int CAP = 7000; // %70

    private static Line line(long total) {
        return new Line(UUID.randomUUID(), UUID.randomUUID(), null, Set.of(), total);
    }

    private static UUID id(String name) {
        return UUID.nameUUIDFromBytes(name.getBytes());
    }

    private static Rule percent(String name, int percent, boolean stackable, int priority) {
        return new Rule(id(name), name, null, stackable, priority, EffectType.PERCENT, percent * 100, 0, null, null, Set.of());
    }

    private static Rule amount(String name, long amountMinor) {
        return new Rule(id(name), name, null, false, 0, EffectType.AMOUNT, 0, amountMinor, null, null, Set.of());
    }

    private static Rule withTargets(Rule r, Set<Target> targets) {
        return new Rule(r.id(), r.name(), r.couponCode(), r.stackable(), r.priority(), r.effect(), r.percentBps(),
            r.amountMinor(), r.maxDiscountMinor(), r.minSubtotalMinor(), targets);
    }

    @Test
    void percentIsFlooredPerLine() {
        Result r = PromotionEngine.evaluate(List.of(line(10000), line(3333)), List.of(percent("p15", 15, false, 0)), CAP);
        assertThat(r.lineDiscounts()).containsExactly(1500, 499); // 499.95 -> 499
        assertThat(r.applied().get(0).discountMinor()).isEqualTo(1999);
    }

    @Test
    void amountIsSplitProportionallyAndClampedToTheEligibleSubtotal() {
        assertThat(PromotionEngine.evaluate(List.of(line(3000), line(7000)), List.of(amount("a", 1000)), CAP).lineDiscounts())
            .containsExactly(300, 700);
        assertThat(PromotionEngine.evaluate(List.of(line(500), line(500)), List.of(amount("big", 5000)), 10000).lineDiscounts())
            .containsExactly(500, 500);
    }

    @Test
    void amountRemainderGoesToTheLargestRemaindersThenTheEarliestLines() {
        assertThat(PromotionEngine.allocate(2, new long[] {1, 1, 1})).containsExactly(1, 1, 0);
        // Eşit ağırlıklarda 10 kuruş: her satıra 3, kalan 1 kuruş en erken satıra gider.
        assertThat(PromotionEngine.allocate(10, new long[] {10, 10, 10})).containsExactly(4, 3, 3);
        // Kalan farkı en büyük olan satıra gider: 7 / 3 oranında 1 kuruş.
        assertThat(PromotionEngine.allocate(1, new long[] {7, 3})).containsExactly(1, 0);
        assertThat(PromotionEngine.allocate(0, new long[] {5, 5})).containsExactly(0, 0);
        assertThat(PromotionEngine.allocate(5, new long[] {0, 0})).containsExactly(0, 0);
    }

    @Test
    void allocationNeverExceedsTheWeights() {
        // Dağıtılacak tutar, ağırlık (kalem tutarı) toplamından büyükse her satır en fazla kendi ağırlığı kadar alır.
        assertThat(PromotionEngine.allocate(10, new long[] {1, 1, 1})).containsExactly(1, 1, 1);
        assertThat(PromotionEngine.allocate(100, new long[] {30, 70})).containsExactly(30, 70);
    }

    @Test
    void theBetterNonStackablePromotionWinsAndTheOtherIsSuperseded() {
        Result r = PromotionEngine.evaluate(List.of(line(10000)),
            List.of(percent("p10", 10, false, 0), percent("p25", 25, false, 0)), CAP);
        assertThat(r.lineDiscounts()).containsExactly(2500);
        assertThat(r.applied()).hasSize(1);
        assertThat(r.outcomes().get(id("p25"))).isEqualTo(Outcome.APPLIED);
        assertThat(r.outcomes().get(id("p10"))).isEqualTo(Outcome.SUPERSEDED);
    }

    @Test
    void ties_goToThePriorityThenTheSmallerId() {
        Result byPriority = PromotionEngine.evaluate(List.of(line(10000)),
            List.of(percent("low", 10, false, 1), percent("high", 10, false, 5)), CAP);
        assertThat(byPriority.applied().get(0).promotionId()).isEqualTo(id("high"));

        UUID smaller = id("x").compareTo(id("y")) < 0 ? id("x") : id("y");
        Result byId = PromotionEngine.evaluate(List.of(line(10000)),
            List.of(percent("x", 10, false, 0), percent("y", 10, false, 0)), CAP);
        assertThat(byId.applied().get(0).promotionId()).isEqualTo(smaller);
    }

    @Test
    void stackablePromotionsCompoundOnTheRemainingAmount() {
        Result r = PromotionEngine.evaluate(List.of(line(10000)),
            List.of(percent("base", 10, false, 0), percent("extra", 10, true, 0)), CAP);
        assertThat(r.lineDiscounts()).containsExactly(1900); // 1000 + 10% of 9000
        assertThat(r.applied()).extracting(PromotionEngine.Applied::discountMinor).containsExactly(1000L, 900L);
    }

    @Test
    void theTotalDiscountIsCappedAndTheLastPromotionIsTrimmed() {
        Result r = PromotionEngine.evaluate(List.of(line(10000)),
            List.of(percent("a60", 60, false, 0), percent("s50", 50, true, 0)), CAP);
        assertThat(r.lineDiscounts()).containsExactly(7000);
        assertThat(r.applied()).extracting(PromotionEngine.Applied::discountMinor).containsExactly(6000L, 1000L);
    }

    @Test
    void promotionsAfterTheCapIsReachedAreReported() {
        Result r = PromotionEngine.evaluate(List.of(line(10000)),
            List.of(percent("a70", 70, false, 0), percent("s10", 10, true, 0)), CAP);
        assertThat(r.lineDiscounts()).containsExactly(7000);
        assertThat(r.outcomes().get(id("s10"))).isEqualTo(Outcome.CAP_REACHED);
        assertThat(r.applied()).hasSize(1);
    }

    @Test
    void minimumSubtotalIsCheckedAgainstTheEligibleLines() {
        Rule min = new Rule(id("min"), "min", null, false, 0, EffectType.PERCENT, 1000, 0, null, 5000L, Set.of());
        assertThat(PromotionEngine.evaluate(List.of(line(3000)), List.of(min), CAP).outcomes().get(id("min")))
            .isEqualTo(Outcome.MINIMUM_NOT_MET);
        assertThat(PromotionEngine.evaluate(List.of(line(6000)), List.of(min), CAP).lineDiscounts()).containsExactly(600);
    }

    @Test
    void targetsRestrictTheDiscountToMatchingLines() {
        Line a = new Line(id("v1"), id("p1"), id("brand"), Set.of(id("cat")), 10000);
        Line b = new Line(id("v2"), id("p2"), null, Set.of(), 10000);

        assertThat(PromotionEngine.evaluate(List.of(a, b), List.of(withTargets(percent("v", 10, false, 0),
            Set.of(new Target(TargetType.VARIANT, id("v1"))))), CAP).lineDiscounts()).containsExactly(1000, 0);
        assertThat(PromotionEngine.evaluate(List.of(a, b), List.of(withTargets(percent("b", 10, false, 0),
            Set.of(new Target(TargetType.BRAND, id("brand"))))), CAP).lineDiscounts()).containsExactly(1000, 0);
        assertThat(PromotionEngine.evaluate(List.of(a, b), List.of(withTargets(percent("c", 10, false, 0),
            Set.of(new Target(TargetType.CATEGORY, id("cat"))))), CAP).lineDiscounts()).containsExactly(1000, 0);
        assertThat(PromotionEngine.evaluate(List.of(a, b), List.of(withTargets(percent("p", 10, false, 0),
            Set.of(new Target(TargetType.PRODUCT, id("p2"))))), CAP).lineDiscounts()).containsExactly(0, 1000);
    }

    @Test
    void aPromotionWithNoMatchingLinesIsReportedNotApplied() {
        Rule r = withTargets(percent("none", 10, false, 0), Set.of(new Target(TargetType.BRAND, id("yok"))));
        Result result = PromotionEngine.evaluate(List.of(line(10000)), List.of(r), CAP);
        assertThat(result.outcomes().get(id("none"))).isEqualTo(Outcome.NO_ELIGIBLE_LINES);
        assertThat(result.applied()).isEmpty();
    }

    @Test
    void theMaximumDiscountPerPromotionTrimsProportionally() {
        Rule r = new Rule(id("m"), "m", null, false, 0, EffectType.PERCENT, 5000, 0, 3000L, null, Set.of());
        assertThat(PromotionEngine.evaluate(List.of(line(6000), line(4000)), List.of(r), CAP).lineDiscounts())
            .containsExactly(1800, 1200);
    }

    @Test
    void theResultDoesNotDependOnTheOrderOfTheRules() {
        List<Rule> rules = new ArrayList<>(List.of(percent("a", 10, false, 0), percent("b", 25, false, 0),
            percent("c", 5, true, 2), percent("d", 8, true, 1)));
        long[] expected = PromotionEngine.evaluate(List.of(line(10000), line(2500)), rules, CAP).lineDiscounts();
        for (int i = 0; i < 20; i++) {
            Collections.shuffle(rules, new Random(i));
            assertThat(PromotionEngine.evaluate(List.of(line(10000), line(2500)), rules, CAP).lineDiscounts()).containsExactly(expected);
        }
    }

    @Test
    void emptyInputsAreHarmless() {
        assertThat(PromotionEngine.evaluate(List.of(), List.of(percent("a", 10, false, 0)), CAP).applied()).isEmpty();
        assertThat(PromotionEngine.evaluate(List.of(line(1000)), List.of(), CAP).lineDiscounts()).containsExactly(0);
    }

    @Test
    void discountsNeverExceedLineTotalsOrTheCapForRandomCarts() {
        Random random = new Random(42);
        for (int round = 0; round < 500; round++) {
            List<Line> lines = new ArrayList<>();
            int lineCount = 1 + random.nextInt(5);
            for (int i = 0; i < lineCount; i++) {
                lines.add(line(random.nextInt(100_000)));
            }
            List<Rule> rules = new ArrayList<>();
            int ruleCount = random.nextInt(6);
            for (int i = 0; i < ruleCount; i++) {
                boolean pct = random.nextBoolean();
                rules.add(new Rule(UUID.randomUUID(), "r" + i, null, random.nextBoolean(), random.nextInt(5),
                    pct ? EffectType.PERCENT : EffectType.AMOUNT, pct ? 1 + random.nextInt(10000) : 0,
                    pct ? 0 : 1 + random.nextInt(200_000), random.nextBoolean() ? null : (long) (1 + random.nextInt(50_000)),
                    random.nextBoolean() ? null : (long) random.nextInt(30_000), Set.of()));
            }
            Result result = PromotionEngine.evaluate(lines, rules, CAP);
            long grand = lines.stream().mapToLong(Line::totalMinor).sum();
            for (int i = 0; i < lineCount; i++) {
                assertThat(result.lineDiscounts()[i]).isBetween(0L, lines.get(i).totalMinor());
            }
            long total = LongStream.of(result.lineDiscounts()).sum();
            assertThat(total).isLessThanOrEqualTo(grand * CAP / 10_000);
            assertThat(result.applied().stream().mapToLong(PromotionEngine.Applied::discountMinor).sum()).isEqualTo(total);
        }
    }
}
