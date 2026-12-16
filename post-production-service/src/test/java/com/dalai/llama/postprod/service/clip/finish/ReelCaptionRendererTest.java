package com.dalai.llama.postprod.service.clip.finish;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class ReelCaptionRendererTest {

    private final ReelCaptionRenderer renderer = new ReelCaptionRenderer();

    @Test
    void oneEventPerWordWithOnlyTheSpokenWordPopped() {
        String ass = renderer.render(List.of(new TimedCaption("haldi ki khushboo", 1.0, 2.5)), 1080, 1920);

        List<String> events = ass.lines().filter(line -> line.startsWith("Dialogue:")).toList();
        assertThat(events).hasSize(3);
        assertThat(events.get(0)).startsWith("Dialogue: 0,0:00:01.00,0:00:01.50,Reel")
                .contains("{\\c&H00D7FF&\\fscx112\\fscy112}HALDI{\\c&HFFFFFF&\\fscx100\\fscy100} KI KHUSHBOO");
        assertThat(events.get(2)).startsWith("Dialogue: 0,0:00:02.00,0:00:02.50")
                .contains("HALDI KI {\\c&H00D7FF&\\fscx112\\fscy112}KHUSHBOO");
    }

    @Test
    void neverMoreThanThreeWordsOnScreen() {
        String ass = renderer.render(List.of(new TimedCaption("yeh pal hamesha ke liye", 0, 5)), 1080, 1920);

        List<String> onScreen = ass.lines().filter(line -> line.startsWith("Dialogue:"))
                .map(line -> line.substring(line.lastIndexOf(",,") + 2).replaceAll("\\{[^}]*}", "").trim())
                .distinct().toList();

        assertThat(onScreen).containsExactly("YEH PAL HAMESHA", "KE LIYE");
    }

    @Test
    void sizedToTheFilmAndSafeFromTheCreatorsMarkup() {
        String ass = renderer.render(List.of(new TimedCaption("a {\\b0} trick", 0, 3)), 1920, 1080);

        assertThat(ass).contains("PlayResX: 1920").contains("PlayResY: 1080").contains("Style: Reel,DejaVu Sans,78,");
        assertThat(ReelCaptionRenderer.words("a {\\b0} trick")).containsExactly("A", "B0", "TRICK");
    }

    @Test
    void clockIsHoursMinutesSecondsCentiseconds() {
        assertThat(ReelCaptionRenderer.clock(3723.456)).isEqualTo("1:02:03.46");
    }
}
