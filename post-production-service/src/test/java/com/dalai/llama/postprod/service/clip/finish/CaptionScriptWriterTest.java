package com.dalai.llama.postprod.service.clip.finish;

import com.dalai.llama.postprod.domain.CaptionFont;
import com.dalai.llama.postprod.domain.CaptionMotion;
import com.dalai.llama.postprod.domain.CaptionStyle;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Every look, through the one writer the film uses. */
class CaptionScriptWriterTest {

    private final CaptionScriptWriter writer = new CaptionScriptWriter(List.of(new ReelCaptionLook(),
            new KaraokeCaptionLook(), new BoxedCaptionLook(), new ClassicCaptionLook(), new ElegantCaptionLook(),
            new TypewriterCaptionLook(), new NeonCaptionLook(), new HighlightCaptionLook()));

    private String write(CaptionStyle style, CaptionFont font, TimedCaption... captions) {
        return writer.write(List.of(captions), style, font, 1080, 1920).orElseThrow();
    }

    private static List<String> events(String ass) {
        return ass.lines().filter(line -> line.startsWith("Dialogue:")).toList();
    }

    /** What is on screen in an event, markup stripped. */
    private static String shown(String event) {
        return event.substring(event.indexOf(",,0,0,0,,") + 9).replaceAll("\\{[^}]*}", "").trim();
    }

    @Test
    void reelPopsOneWordAtATimeNeverMoreThanThreeOnScreen() {
        String ass = write(CaptionStyle.REEL, null, new TimedCaption("haldi ki khushboo hamesha", 1.0, 3.0));

        List<String> events = events(ass);
        assertThat(events).hasSize(4);
        assertThat(events.get(0)).startsWith("Dialogue: 0,0:00:01.00,0:00:01.50,C0")
                .contains("{\\c&H00D7FF&\\fscx112\\fscy112}HALDI{\\c\\fscx100\\fscy100} KI KHUSHBOO");
        assertThat(events.stream().map(CaptionScriptWriterTest::shown).distinct())
                .containsExactly("HALDI KI KHUSHBOO", "HAMESHA");
        assertThat(ass).contains("Style: C0,Poppins,78,").contains("PlayResX: 1080");
    }

    @Test
    void karaokeShowsTheRunAndSweepsEachWordForItsShare() {
        String ass = write(CaptionStyle.KARAOKE, null, new TimedCaption("saat phere saath", 0, 1.5));

        assertThat(events(ass)).singleElement().asString()
                .startsWith("Dialogue: 0,0:00:00.00,0:00:01.50,C0")
                .endsWith("{\\kf50}saat {\\kf50}phere {\\kf50}saath");
    }

    @Test
    void boxedDrawsABoxBehindTheWords() {
        String ass = write(CaptionStyle.BOXED, null, new TimedCaption("one two three four five six", 0, 6));

        assertThat(ass).containsPattern("Style: C0,Poppins,\\d+,&H00FFFFFF,&H00FFFFFF,&H40000000,&H00000000,-1,0,0,0,100,100,0,0,3,");
        assertThat(events(ass).stream().map(CaptionScriptWriterTest::shown))
                .containsExactly("one two three four five", "six");
    }

    @Test
    void elegantIsGoldCalligraphyThatKeepsTheCreatorsCase() {
        String ass = write(CaptionStyle.ELEGANT, null, new TimedCaption("Forever Yours", 2, 4));

        assertThat(ass).contains("Style: C0,Great Vibes,").contains("&H00A0E6FF");
        assertThat(events(ass)).singleElement().asString().contains("{\\fad(400,300)}{\\blur0.8}Forever Yours");
    }

    @Test
    void typewriterAddsAWordAtATimeAndHoldsTheFullRun() {
        String ass = write(CaptionStyle.TYPEWRITER, null, new TimedCaption("we said yes", 0, 3));

        List<String> events = events(ass);
        assertThat(events.stream().map(CaptionScriptWriterTest::shown)).containsExactly("we", "we said", "we said yes");
        assertThat(events.get(2)).startsWith("Dialogue: 0,0:00:02.00,0:00:03.00");
    }

    @Test
    void classicIsASentenceAtATimeAtTheFoot() {
        String ass = write(CaptionStyle.CLASSIC, null, new TimedCaption("A quiet word before the vows", 0, 3));

        assertThat(events(ass)).singleElement().asString().endsWith("A quiet word before the vows");
        assertThat(ass).contains("Style: C0,Hind,");
    }

    @Test
    void eachLineMayChooseItsOwnLookAndFaceAndGetsItsOwnStyle() {
        String ass = write(CaptionStyle.REEL, CaptionFont.ANTON,
                new TimedCaption("the film says", 0, 1),
                new TimedCaption("she says", 1, 2, CaptionStyle.ELEGANT, CaptionFont.PARISIENNE),
                new TimedCaption("he says", 2, 3, CaptionStyle.ELEGANT, null));

        assertThat(ass).contains("Style: C0,Anton,").contains("Style: C1,Parisienne,").contains("Style: C2,Anton,");
        assertThat(events(ass)).anyMatch(event -> event.contains(",C1,,") && event.endsWith("she says"));
    }

    @Test
    void devanagariWordsMoveToAFaceThatCanDrawThem() {
        String ass = write(CaptionStyle.ELEGANT, CaptionFont.GREAT_VIBES, new TimedCaption("सात जन्मों का साथ", 0, 2));

        assertThat(ass).contains("Style: C0,Kalam,").doesNotContain("Great Vibes");
        assertThat(CaptionFont.POPPINS.forText("शुभ विवाह")).isEqualTo(CaptionFont.HIND);
        assertThat(CaptionFont.YATRA_ONE.forText("शुभ विवाह")).isEqualTo(CaptionFont.YATRA_ONE);
        assertThat(CaptionFont.GREAT_VIBES.forText("Shubh Vivah")).isEqualTo(CaptionFont.GREAT_VIBES);
    }

    @Test
    void theCreatorsTextCannotInjectMarkupAndNoLookMeansNoScript() {
        String ass = write(CaptionStyle.CLASSIC, null, new TimedCaption("a {\\b0} trick", 0, 3));

        assertThat(events(ass)).singleElement().asString().endsWith("a b0 trick");
        assertThat(writer.write(List.of(new TimedCaption("x", 0, 1)), CaptionStyle.NONE, null, 1080, 1920)).isEmpty();
    }

    @Test
    void clockIsHoursMinutesSecondsCentiseconds() {
        assertThat(AssText.clock(3723.456)).isEqualTo("1:02:03.46");
    }

    private String moving(CaptionStyle style, CaptionMotion motion, TimedCaption caption) {
        return writer.write(List.of(caption), style, null, motion, 1080, 1920).orElseThrow();
    }

    @Test
    void aSlideEndsWhereTheLookAnchorsItsWords() {
        // Reel anchors bottom-centre, 25% of the height up: (540, 1440).
        String ass = moving(CaptionStyle.REEL, CaptionMotion.SLIDE_UP, new TimedCaption("haldi ki khushboo", 0, 1.5));

        assertThat(events(ass).get(0)).contains("{\\move(540,1507,540,1440,0,200)}");
        assertThat(events(ass).get(1)).doesNotContain("\\move"); // the run is already on screen
    }

    @Test
    void everyMotionEntersEveryRunAndTheLookKeepsItsLettering() {
        for (CaptionMotion motion : CaptionMotion.values()) {
            String ass = moving(CaptionStyle.ELEGANT, motion, new TimedCaption("one two three four five six", 0, 3));
            List<String> events = events(ass);
            assertThat(events).as(motion.name()).hasSize(2).allMatch(e -> e.contains("\\blur0.8"));
            if (motion == CaptionMotion.LOOK) {
                assertThat(events).allMatch(e -> e.contains("\\fad(400,300)"));
            } else {
                assertThat(events).as(motion.name()).noneMatch(e -> e.contains("\\fad(400,300)"));
            }
        }
    }

    @Test
    void noMotionMeansTheWordsSimplyAppear() {
        assertThat(events(moving(CaptionStyle.BOXED, CaptionMotion.NONE, new TimedCaption("hello there", 0, 1))).get(0))
                .doesNotContain("\\fad").doesNotContain("\\move").doesNotContain("\\t(");
    }

    @Test
    void neonGlowsAndHighlightMarksTheSpokenWord() {
        String neon = write(CaptionStyle.NEON, null, new TimedCaption("shaadi mubarak ho yaar dost", 0, 2));
        assertThat(neon).contains("Bebas Neue").contains("&H00B469FF");
        assertThat(events(neon)).hasSize(2).allMatch(e -> e.contains("\\blur6"));
        assertThat(shown(events(neon).get(0))).isEqualTo("SHAADI MUBARAK HO YAAR");

        String marked = write(CaptionStyle.HIGHLIGHT, null, new TimedCaption("save the date", 0, 1.5));
        assertThat(events(marked).get(1)).contains("SAVE {\\3c&HE0368B&\\bord16\\shad0}THE{\\3c&H000000&\\bord6\\shad3} DATE");
    }

    @Test
    void aLinePlacedElsewhereGetsItsOwnStyleAnchoredThereAndTheRestKeepTheLooksPlace() {
        String ass = write(CaptionStyle.ELEGANT, null,
                new TimedCaption("Aarav & Meera", 0, 2, null, null, com.dalai.llama.postprod.domain.CaptionPosition.TOP_LEFT),
                new TimedCaption("Haldi", 2, 4));

        List<String> styles = ass.lines().filter(line -> line.startsWith("Style:")).toList();
        assertThat(styles).hasSize(2);
        // Anchored top left, 6% (115 px) off the top rather than Elegant's own 20% lift.
        assertThat(styles.get(0)).endsWith(",7,76,76,115,1");
        assertThat(styles.get(1)).doesNotContain(",7,");
        assertThat(events(ass).get(0)).contains(",C0,");
        assertThat(events(ass).get(1)).contains(",C1,");
    }

    @Test
    void aMovingCaptionTravelsToWhereItWasPlaced() {
        String ass = writer.write(List.of(new TimedCaption("Join us", 0, 2, null, null,
                com.dalai.llama.postprod.domain.CaptionPosition.TOP_RIGHT)), CaptionStyle.CLASSIC, null, CaptionMotion.SLIDE_UP, 1080, 1920).orElseThrow();
        AssStyle style = new ClassicCaptionLook().assStyle(1080, 1920);
        int x = 1080 - style.marginH();
        int y = Math.round(1920 * 0.06f);
        assertThat(ass).contains("\\move(" + x + "," + (y + Math.round(1920 * 0.035f)) + "," + x + "," + y + ",0,200)");
    }

    @Test
    void aBiggerOrSmallerCaptionGetsItsOwnStyleScaledFromTheLooksSize() {
        String ass = write(CaptionStyle.CLASSIC, null,
                new TimedCaption("Join us", 0, 2, null, null, null, com.dalai.llama.postprod.domain.CaptionSize.XL),
                new TimedCaption("16 Feb", 2, 4));
        int own = new ClassicCaptionLook().assStyle(1080, 1920).fontSize();
        assertThat(ass).containsPattern("Style: C0,[^,]+," + Math.round(own * 1.6) + ",").containsPattern("Style: C1,[^,]+," + own + ",");
    }

    @Test
    void aColouredCaptionGetsItsOwnStyleInThatColour() {
        String ass = write(CaptionStyle.REEL, null,
                new TimedCaption("Join us", 0, 2, null, null, null, null, "#FFD166"),
                new TimedCaption("16 Feb", 2, 4));
        // #FFD166 is &H0066D1FF in ASS's blue-green-red order.
        assertThat(ass).containsPattern("Style: C0,[^,]+,\\d+,&H0066D1FF,")
                .containsPattern("Style: C1,[^,]+,\\d+,&H00FFFFFF,");
    }
}
