package ol1v3.skirmish.fighter;

/** Counts of what fighters did, for the playtests and the debug overlay. */
public final class FighterStats {
    public static int attacks, guards, parries, feints, morphs, dodges, combos, ripostes, holds, kicks, chambers, throwsStarted;

    private FighterStats() {
    }

    public static void reset() {
        attacks = guards = parries = feints = morphs = dodges = combos = ripostes = holds = kicks = chambers = throwsStarted = 0;
    }

    public static int get(String name) {
        return switch (name) {
            case "attacks" -> attacks;
            case "guards" -> guards;
            case "parries" -> parries;
            case "feints" -> feints;
            case "morphs" -> morphs;
            case "dodges" -> dodges;
            case "combos" -> combos;
            case "ripostes" -> ripostes;
            case "holds" -> holds;
            case "kicks" -> kicks;
            case "chambers" -> chambers;
            case "throws" -> throwsStarted;
            default -> -1;
        };
    }

    public static String describe() {
        return "attacks " + attacks + " guards " + guards + " parries " + parries + " feints " + feints + " morphs " + morphs
            + " dodges " + dodges + " combos " + combos + " ripostes " + ripostes + " holds " + holds + " kicks " + kicks + " chambers " + chambers + " throws " + throwsStarted;
    }
}
