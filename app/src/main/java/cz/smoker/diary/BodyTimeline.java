package cz.smoker.diary;

import java.time.Duration;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public final class BodyTimeline {
    public record Source(String name, String url) {}

    public record Stage(
            long minutes, String interval, String title, String description, Source source) {}

    private static final long MINUTES_PER_HOUR = 60;
    private static final long MINUTES_PER_DAY = 24 * MINUTES_PER_HOUR;
    private static final long MINUTES_PER_YEAR = 365 * MINUTES_PER_DAY;

    private static final Source CDC =
            new Source(
                    "CDC – přínosy odvykání",
                    "https://www.cdc.gov/tobacco/about/benefits-of-quitting.html");
    private static final Source NHS =
            new Source(
                    "NHS – co se děje po skončení kouření",
                    "https://www.nhs.uk/better-health/quit-smoking/");
    private static final Source NCI =
            new Source(
                    "NCI – abstinenční příznaky",
                    "https://www.cancer.gov/about-cancer/causes-prevention/risk/tobacco/withdrawal-fact-sheet");
    private static final Source NATIONAL_ACADEMIES =
            new Source(
                    "National Academies – nikotin",
                    "https://www.nationalacademies.org/read/24952/chapter/8");

    private static final List<Stage> STAGES =
            Collections.unmodifiableList(
                    Arrays.asList(
                            new Stage(
                                    0,
                                    "První minuty",
                                    "Po poslední cigaretě",
                                    "Při kouření se nikotin rychle vstřebává z plic do krve. Jeho"
                                        + " hladina v krvi obvykle vrcholí kolem konce cigarety.",
                                    NATIONAL_ACADEMIES),
                            new Stage(
                                    10,
                                    "Asi po 10 minutách",
                                    "Nikotin v prvních minutách",
                                    "Pokud mezitím nepřijímáš nikotin z jiného zdroje, jeho hladina"
                                        + " v krvi v prvních minutách po dokouření postupně klesá."
                                        + " Část nikotinu se přitom přesouvá z krve do tkání.",
                                    NATIONAL_ACADEMIES),
                            new Stage(
                                    20,
                                    "Asi po 20 minutách",
                                    "Tep se začíná zklidňovat",
                                    "Pokud se ti při kouření zrychlil tep, může se v prvních"
                                        + " desítkách minut po dokouření začít vracet k obvyklé"
                                        + " hodnotě.",
                                    NHS),
                            new Stage(
                                    MINUTES_PER_HOUR,
                                    "Za 1 až 2 hodiny",
                                    "Může se ozvat chuť na cigaretu",
                                    "Když nikotin nepřijímáš ani z jiného zdroje, může se chuť na"
                                        + " cigaretu ozvat už po hodině či dvou. Může přicházet ve"
                                        + " vlnách. V dalších hodinách a dnech se může přidat"
                                        + " neklid, podrážděnost nebo horší soustředění.",
                                    NCI),
                            new Stage(
                                    8 * MINUTES_PER_HOUR,
                                    "Asi po 8 hodinách",
                                    "Méně oxidu uhelnatého v krvi",
                                    "Během prvních hodin klesá hladina oxidu uhelnatého z kouře."
                                        + " Krev pak může lépe přenášet kyslík.",
                                    NHS),
                            new Stage(
                                    MINUTES_PER_DAY,
                                    "Asi po 24 hodinách",
                                    "Nikotin po jednom dni",
                                    "Pokud od poslední cigarety nepřijímáš další nikotin, třeba z"
                                        + " náplastí, e-cigaret nebo nikotinových sáčků, jeho"
                                        + " hladina v krvi bývá po dni velmi nízká.",
                                    CDC),
                            new Stage(
                                    2 * MINUTES_PER_DAY,
                                    "Kolem 2. až 3. dne",
                                    "Abstinenční příznaky mohou vrcholit",
                                    "Pokud jsi vysadil i ostatní zdroje nikotinu, můžeš teď"
                                        + " pociťovat silnější chuť na cigaretu, podrážděnost nebo"
                                        + " neklid. Tyto potíže bývají nejvýraznější v prvních"
                                        + " třech dnech.",
                                    NCI),
                            new Stage(
                                    3 * MINUTES_PER_DAY,
                                    "Asi po 3 dnech",
                                    "Dýchání může být snazší",
                                    "Průdušky se mohou začít uvolňovat a dýchání může být snazší."
                                        + " Někteří lidé už po dvou až třech dnech také lépe"
                                        + " vnímají chutě a vůně.",
                                    NHS),
                            new Stage(
                                    4 * MINUTES_PER_DAY,
                                    "Po několika dnech",
                                    "Oxid uhelnatý se z krve vytrácí",
                                    "Pokud dál nekouříš a nejsi vystavený jinému zdroji oxidu"
                                        + " uhelnatého, jeho hladina v krvi se během několika dnů"
                                        + " obvykle přiblíží hodnotám lidí, kteří nekouří.",
                                    CDC),
                            new Stage(
                                    7 * MINUTES_PER_DAY,
                                    "Kolem prvního týdne",
                                    "Abstinenční potíže mohou slábnout",
                                    "Při vysazení nikotinu bývají potíže nejsilnější v prvních"
                                        + " třech dnech. V dalších týdnech často polevují. Chuť na"
                                        + " cigaretu se ale může občas ozvat i později.",
                                    NCI),
                            new Stage(
                                    14 * MINUTES_PER_DAY,
                                    "Za 2 až 12 týdnů",
                                    "Zlepšuje se krevní oběh",
                                    "V prvních týdnech až měsících se krevní oběh postupně"
                                        + " zlepšuje. Krev se snáze dostává k srdci a ke svalům.",
                                    NHS),
                            new Stage(
                                    90 * MINUTES_PER_DAY,
                                    "Za 3 až 9 měsíců",
                                    "Kašel může ustupovat",
                                    "V průběhu měsíců se může zlepšovat funkce plic a postupně"
                                        + " ustupovat kašel, sípání i potíže s dýcháním.",
                                    NHS),
                            new Stage(
                                    MINUTES_PER_YEAR,
                                    "Za 1 až 2 roky",
                                    "Klesá riziko infarktu",
                                    "Během jednoho až dvou let bez kouření bývá riziko infarktu"
                                        + " výrazně nižší než při pokračujícím kouření.",
                                    CDC),
                            new Stage(
                                    5 * MINUTES_PER_YEAR,
                                    "Za 5 až 10 let",
                                    "Klesá riziko mrtvice",
                                    "Po několika letech bez kouření klesá oproti pokračujícímu"
                                        + " kouření riziko mrtvice i některých druhů rakoviny,"
                                        + " například úst, hltanu a hrtanu.",
                                    CDC),
                            new Stage(
                                    10 * MINUTES_PER_YEAR,
                                    "Asi po 10 letech",
                                    "Klesá riziko úmrtí na rakovinu plic",
                                    "Přibližně po deseti letech bývá riziko úmrtí na rakovinu plic"
                                        + " asi poloviční oproti lidem, kteří dál kouří.",
                                    NHS),
                            new Stage(
                                    15 * MINUTES_PER_YEAR,
                                    "Asi po 15 letech",
                                    "Klesá riziko onemocnění srdce",
                                    "Riziko onemocnění cév, které zásobují srdce krví, se může"
                                        + " přiblížit riziku u lidí, kteří nekouří.",
                                    CDC)));

    private BodyTimeline() {}

    public static List<Stage> stages() {
        return STAGES;
    }

    public static int indexAt(Duration elapsed) {
        long minutes = elapsed.toMinutes();
        for (int i = STAGES.size() - 1; i > 0; i--) {
            if (minutes >= STAGES.get(i).minutes()) {
                return i;
            }
        }
        return 0;
    }
}
