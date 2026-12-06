import java.util.Locale;

/** Classifies scanned waits into RANDOM-TICK, AI/COMBAT, TIMING, or DETERMINISTIC. */
final class WaitClassifier {
    private static final String LOCKSTEP_FIX = RandomTickClassifier.LOCKSTEP_FIX;

    private WaitClassifier() { }

    static WaitRecord classify(WaitScanner.RawWait raw) {
        WaitRecord randomTick = RandomTickClassifier.classify(raw);
        if (randomTick != null) return randomTick;
        WaitRecord aiCombat = classifyAiCombat(raw);
        if (aiCombat != null) return aiCombat;
        WaitRecord timing = classifyTiming(raw);
        if (timing != null) return timing;
        return deterministic(raw);
    }

    private static WaitRecord classifyAiCombat(WaitScanner.RawWait w) {
        String s = w.scenario(), ev = w.event().toLowerCase(Locale.ROOT);
        if (s.equals("m360-fishing-catch-set") && w.kind().equals("POLL_LOOP") && w.numericBound() == 120) {
            double p = RandomTickMath.fishingCatchFail(35, 120);
            return ai(w, "120x40", "casts/ticks", "blind fishing reel-and-recast (nextInt(500))", p,
                    "detect bobber dip/velocity instead of blind 40-tick recasts, or " + LOCKSTEP_FIX);
        }
        if (w.kind().equals("KILL_LOOP")) {
            int kills = (int) w.numericBound();
            if (s.equals("m408-squid-ink-set")) {
                return ai(w, String.valueOf(kills), "kills", w.event() + " (squid always drops 1-3 ink)",
                        Double.NaN, "squid drop RNG is 0%; flakiness is swim/melee AI; " + LOCKSTEP_FIX);
            }
            if (s.equals("m423-slimeball-set")) {
                return ai(w, String.valueOf(kills), "kills",
                        w.event() + " (size 1/2/4 split queue + 1/3 zero-drop)", Double.NaN,
                        "filter for size-1 slimes + raise bound to >=19, or " + LOCKSTEP_FIX);
            }
            if (s.equals("m389-animal-drops-set")) {
                double p1 = Math.pow(1.0D / 3.0D, kills);
                double p2 = -Math.expm1(2.0D * Math.log1p(-p1));
                return ai(w, kills + "x2", "kills", "cow leather + chicken feather drops (2x nextInt(3))",
                        p2, "raise kill bound to >=20 per species (for <1e-9) or " + LOCKSTEP_FIX);
            }
            double p = Math.pow(1.0D / 3.0D, kills);
            long k9 = (long) Math.ceil(Math.log(RandomTickMath.TARGET_FAILURE) / Math.log(1.0D / 3.0D));
            return ai(w, String.valueOf(kills), "kills", w.event(), p,
                    "raise kill bound to >=" + k9 + " (for <1e-9) or " + LOCKSTEP_FIX);
        }
        if (s.equals("m304-farmland-set") && w.kind().equals("WSA") && ev.contains("trampled")) {
            double p = Math.pow(0.75D, Math.max(1, w.numericBound()));
            return ai(w, String.valueOf(w.numericBound()), "polls", "farmland trample (nextInt(4)==0)", p,
                    "bound=80 gives 1.01e-10 (safe); or " + LOCKSTEP_FIX);
        }
        if ((w.site().contains("B173WolfAccess.java") || w.site().contains("B173WolfAssistAccess.java"))
                && w.kind().equals("POLL_LOOP") && w.numericBound() == 32 && w.context().contains("tame")) {
            double p = Math.pow(2.0D / 3.0D, 32);
            return ai(w, "32", "bones", "wolf taming (nextInt(3)==0)", p,
                    "raise bone bound to >=52 (for <1e-9) or " + LOCKSTEP_FIX);
        }
        if (w.kind().equals("BOUNDED") && s.equals("m618-wolf-tame-set")) {
            double p = Math.pow(2.0D / 3.0D, 64);
            return ai(w, "64", "bones", "wolf bounded taming (nextInt(3)==0)", p,
                    "bound=64 gives 5.37e-12 (<1e-9); keep or " + LOCKSTEP_FIX);
        }
        if (w.kind().equals("SLIME_AWAIT")) {
            return ai(w, String.valueOf(w.numericBound()), "client-ticks", "natural slime spawn (y<16)",
                    Double.NaN, LOCKSTEP_FIX);
        }
        if (w.kind().equals("SPAWN_LOOP")) {
            return ai(w, w.rawBound(), w.unit(), "natural hostile mob spawning", Double.NaN, LOCKSTEP_FIX);
        }
        if ((s.equals("m275-cactus-damage") || s.equals("m276-fire-damage") || s.equals("m307-env-damage"))
                && (w.method().equals("awaitIncomingHit")
                || (w.method().equals("moveAndObserve") && w.numericBound() >= 5)
                || (w.kind().equals("WSA") && ev.contains("fire damage")))) {
            return ai(w, w.rawBound(), w.unit(),
                    "hurt immunity / 60-tick spawn invuln / keepalive race: " + w.event(), Double.NaN,
                    "wait >60t spawn invuln + keepalive during awaitIncomingHit, or " + LOCKSTEP_FIX);
        }
        if (w.kind().equals("PROTO_AWAIT") && isAiMethod(w.method(), s)) {
            return ai(w, w.rawBound(), w.unit(), w.event(), Double.NaN,
                    "use explicit tick-bounded poll or " + LOCKSTEP_FIX);
        }
        if (w.kind().equals("POLL_LOOP") && isAiLoop(w)) {
            return ai(w, w.rawBound(), w.unit(), w.event(), Double.NaN, LOCKSTEP_FIX);
        }
        if (w.kind().equals("WSA") && !w.method().equals("observe") && isMobDropOrCombatEvent(ev)) {
            return ai(w, boundText(w), w.unit(), w.event(), Double.NaN, LOCKSTEP_FIX);
        }
        return null;
    }

    private static WaitRecord classifyTiming(WaitScanner.RawWait w) {
        if (w.kind().equals("SLEEP")) {
            return timing(w, boundText(w), "ms", "fixed wall-clock sleep",
                    "replace wall-clock sleep(" + w.rawBound() + ") with bounded state/tick poll", false);
        }
        if (w.kind().equals("CLOCK")) {
            return timing(w, boundText(w), w.unit(), "wall-clock deadline poll",
                    "replace wall-clock deadline with tick-counted poll or lockstep", false);
        }
        if (w.kind().equals("AWAIT_PLAYERS")) {
            return timing(w, "5000", "ms", "player disconnect wall-clock poll",
                    "use tick/event disconnect acknowledgement with explicit retry margin", true);
        }
        if ((w.kind().equals("SUSTAIN") || (w.kind().equals("WSA") && w.method().equals("observe")))
                && w.numericBound() >= 10) {
            boolean asserted = w.event().contains("assertion") || w.context().contains("require(");
            String fix = asserted
                    ? "replace fixed " + w.method() + "(" + boundText(w) + ") before assertion with predicate poll"
                    : "verify fixed " + w.method() + "(" + boundText(w) + ") covers server TPS jitter";
            return timing(w, boundText(w), "client-ticks", w.event(), fix, !asserted && w.numericBound() < 40);
        }
        if (w.kind().equals("PROTO_AWAIT") && isTimingProtoMethod(w.method())) {
            return timing(w, w.rawBound(), w.unit(), w.event(),
                    "replace 8192-packet inbound bound with explicit tick-counted await", false);
        }
        return null;
    }

    private static WaitRecord deterministic(WaitScanner.RawWait w) {
        boolean plumbing = w.kind().equals("MOVE_OBSERVE")
                || (w.kind().equals("PROTO_AWAIT") && isPlumbingProto(w.method()))
                || (w.kind().equals("WSA") && w.method().equals("observe") && w.numericBound() < 10)
                || (w.kind().equals("SUSTAIN") && w.numericBound() < 10);
        return new WaitRecord(w.scenario(), w.site(), boundText(w), w.unit(), w.event(),
                WaitRecord.WaitClass.DETERMINISTIC, 0.0D, "0", 0L, "none (deterministic)", plumbing);
    }

    private static WaitRecord ai(WaitScanner.RawWait w, String bound, String unit, String event,
                                 double failProb, String fix) {
        return new WaitRecord(w.scenario(), w.site(), bound, unit, event,
                WaitRecord.WaitClass.AI_COMBAT, failProb, WaitRecord.formatProbability(failProb),
                0L, fix, false);
    }

    private static WaitRecord timing(WaitScanner.RawWait w, String bound, String unit, String event,
                                     String fix, boolean plumbing) {
        return new WaitRecord(w.scenario(), w.site(), bound, unit, event,
                WaitRecord.WaitClass.TIMING, Double.NaN, "timing-dependent", 0L, fix, plumbing);
    }

    private static boolean isAiMethod(String m, String scenario) {
        if (m.equals("awaitExplosion")) {
            return scenario.contains("creeper") || scenario.contains("ghast")
                    || scenario.contains("explosion-player-hurt");
        }
        return m.startsWith("awaitMob") || m.startsWith("awaitObservedMob")
                || m.equals("awaitIncomingHit") || m.equals("awaitCombatStrike")
                || m.equals("awaitCreeperFuse") || m.equals("awaitThrownObject");
    }

    private static boolean isAiLoop(WaitScanner.RawWait w) {
        String c = w.context();
        return c.contains("Mob") || c.contains("Wolf") || c.contains("Slime") || c.contains("Spider")
                || c.contains("Ghast") || c.contains("Bow") || c.contains("Melee") || c.contains("Difficulty")
                || c.contains("Creeper") || c.contains("Pigman") || c.contains("Zombie") || c.contains("Skeleton")
                || c.contains("B173PigBehavior");
    }

    private static boolean isMobDropOrCombatEvent(String ev) {
        return ev.contains("pork drop") || ev.contains("feather drop") || ev.contains("arrow drop")
                || ev.contains("mob drop") || ev.contains("bone drop") || ev.contains("gunpowder drop")
                || ev.contains("string drop") || ev.contains("ink drop") || ev.contains("slimeball")
                || ev.contains("tame") || ev.contains("wolf") || ev.contains("fire damage")
                || ev.contains("hurt");
    }

    private static boolean isTimingProtoMethod(String m) {
        return m.equals("awaitRainStart") || m.equals("awaitRainStop") || m.equals("awaitBedUse")
                || m.equals("awaitFurnaceSmelt") || m.equals("awaitDimension")
                || m.equals("awaitRemoteChunkUnload") || m.equals("awaitVelocity");
    }

    private static boolean isPlumbingProto(String m) {
        return m.equals("awaitRemoteChunk") || m.equals("awaitInventory") || m.equals("awaitBlock")
                || m.equals("awaitHealth") || m.equals("awaitChunk") || m.equals("awaitChunkSnapshot")
                || m.equals("awaitRemoteWorld") || m.equals("awaitChat") || m.equals("awaitExplosion");
    }

    private static String boundText(WaitScanner.RawWait w) {
        return w.numericBound() >= 0 ? Long.toString(w.numericBound()) : w.rawBound();
    }
}
