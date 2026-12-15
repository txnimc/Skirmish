package ol1v3.skirmish;


/** Client-only setup, called by each loader's client entry after {@link Skirmish#init}. Never runs on a dedicated server. */
public final class SkirmishClient {
    private SkirmishClient() {
    }

    public static void init() {
        Skirmish.LOG.info("{} client ready", Skirmish.NAME);
    }
}
