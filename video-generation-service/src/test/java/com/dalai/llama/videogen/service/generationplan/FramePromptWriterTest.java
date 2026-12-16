package com.dalai.llama.videogen.service.generationplan;

import com.dalai.llama.videogen.domain.MoodProfile;
import com.dalai.llama.videogen.domain.ShotSize;
import com.dalai.llama.videogen.dto.shotcontext.Camera;
import com.dalai.llama.videogen.dto.shotcontext.Character;
import com.dalai.llama.videogen.dto.shotcontext.Lighting;
import com.dalai.llama.videogen.dto.shotcontext.Narrative;
import com.dalai.llama.videogen.dto.shotcontext.ShotContext;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** The haldi shot's prompt, written with no model call, from the fields the live shot has. */
class FramePromptWriterTest {

    private ShotContext haldi() {
        ShotContext shot = mock(ShotContext.class);
        when(shot.narrative()).thenReturn(new Narrative(
                "A mother's hands gently smear golden haldi paste onto the bride's cheek", null, null, null));
        when(shot.characters()).thenReturn(List.of(new Character("cast-1", "media", "faces/priya", "old yellow cotton saree, no jewellery",
                "Expression: Serene, eyes closed | Emotion: Quiet joy", null, null, "Priya", "an oval face, long wavy hair")));
        when(shot.camera()).thenReturn(new Camera(ShotSize.CU,
                "Angle: eye level | Creator stands facing a smartphone mounted on an overhead tripod", null, null));
        when(shot.lighting()).thenReturn(new Lighting("A warm, low-contrast, ethereal glow on skin and haldi paste.", MoodProfile.SOFT,
                null, null, null, null, null, null, null));
        return shot;
    }

    @Test
    void writesTheActionThePerformanceTheCameraAndTheLight() {
        String prompt = FramePromptWriter.write(haldi(), 4, false, 2000);

        assertThat(prompt).startsWith("A mother's hands gently smear golden haldi paste onto the bride's cheek. ")
                .contains("Priya: Expression: Serene, eyes closed; Emotion: Quiet joy.")
                .contains("Priya wears old yellow cotton saree, no jewellery, as in the starting frame.")
                .contains("Camera: close-up.")
                .contains("Light: A warm, low-contrast, ethereal glow on skin and haldi paste, soft mood.")
                .contains("One continuous 4-second shot that begins exactly on the starting frame")
                .endsWith("No one speaks and no lips move. No on-screen text or captions.");
    }

    @Test
    void leavesOutWhatAVideoModelCannotUse() {
        String prompt = FramePromptWriter.write(haldi(), 4, false, 2000);

        assertThat(prompt).doesNotContain("tripod").doesNotContain("smartphone").doesNotContain("faces/priya")
                .doesNotContain("oval face");
    }

    @Test
    void aShortLimitDropsDetailButNeverTheClosingInstructions() {
        String prompt = FramePromptWriter.write(haldi(), 4, true, 260);

        assertThat(prompt.length()).isLessThanOrEqualTo(260);
        assertThat(prompt).startsWith("A mother's hands").endsWith("No on-screen text or captions.")
                .doesNotContain("No one speaks");
    }
}
