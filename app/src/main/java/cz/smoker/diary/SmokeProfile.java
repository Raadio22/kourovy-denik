package cz.smoker.diary;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Machine-measured smoke yields for the exact presentation reported for the Czech market. */
public record SmokeProfile(
        String id, String label, int packSize, String euCegId, SmokeProfile.Yield emissions) {
    public static final String SOURCE_LABEL = "SZPI · český registr EU-CEG, říjen 2026";
    public static final String SOURCE_URL =
            "https://www.szpi.gov.cz/soubor/tv-verejnost-10-2026-cz.aspx";

    /** Values in whole micrograms, per cigarette for a product profile. */
    public record Yield(long nicotineUg, long tarUg, long carbonMonoxideUg) {}

    private static final Yield AMBER = new Yield(500, 6000, 6000);
    private static final Yield AMBER_ROUNDED = new Yield(500, 6000, 7000);
    private static final List<SmokeProfile> CATALOG =
            Collections.unmodifiableList(
                    Arrays.asList(
                            new SmokeProfile(
                                    "cz_lucky_strike_amber_box",
                                    "Lucky Strike Amber · tvrdá hranatá",
                                    20,
                                    "00002-23-00654",
                                    AMBER),
                            new SmokeProfile(
                                    "cz_lucky_strike_amber_soft",
                                    "Lucky Strike Amber · měkká",
                                    20,
                                    "00002-23-00642",
                                    AMBER),
                            new SmokeProfile(
                                    "cz_lucky_strike_smooth_amber_box",
                                    "Lucky Strike Smooth Series Amber · tvrdá hranatá",
                                    20,
                                    "00002-23-00654",
                                    AMBER),
                            new SmokeProfile(
                                    "cz_lucky_strike_smooth_amber_soft",
                                    "Lucky Strike Smooth Series Amber · měkká",
                                    20,
                                    "00002-23-00642",
                                    AMBER),
                            new SmokeProfile(
                                    "cz_lucky_strike_smooth_amber_rounded",
                                    "Lucky Strike Smooth Series Amber · tvrdá zaoblená",
                                    20,
                                    "00002-24-00566",
                                    AMBER_ROUNDED),
                            new SmokeProfile(
                                    "cz_davidoff_evolved_blue_ks",
                                    "Davidoff Evolved Blue · KS (83 mm)",
                                    20,
                                    "00010-21-00106",
                                    new Yield(500, 7000, 10000))));

    public static List<SmokeProfile> catalog() {
        return CATALOG;
    }

    public static SmokeProfile find(String id) {
        if (id == null) return null;
        for (SmokeProfile profile : CATALOG) {
            if (profile.id().equals(id)) return profile;
        }
        return null;
    }
}
