package com.dalai.llama.postprod.service.dub;

import com.dalai.llama.postprod.domain.entity.SoundLayer;
import com.dalai.llama.postprod.service.PostProductionException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Reading the LLM's translated lines back: fenced or not, every line required. */
class DialogueTranslationParseTest {

    private final DialogueTranslationService service = new DialogueTranslationService(null, null, null, null, new ObjectMapper(), "m");
    private final SoundLayer first = SoundLayer.builder().layerId(UUID.randomUUID()).build();
    private final SoundLayer second = SoundLayer.builder().layerId(UUID.randomUUID()).build();

    @Test
    void aFencedJsonAnswerGivesEachLineItsTranslation() {
        String answer = "```json\n[{\"id\":\"%s\",\"text\":\"আমরা খুব খুশি\"},{\"id\":\"%s\",\"text\":\" ধন্যবাদ \"}]\n```"
                .formatted(first.getLayerId(), second.getLayerId());
        var lines = service.parse(answer, List.of(first, second));
        assertThat(lines).containsEntry(first.getLayerId().toString(), "আমরা খুব খুশি")
                .containsEntry(second.getLayerId().toString(), "ধন্যবাদ");
    }

    @Test
    void aMissingLineOrAnAnswerThatIsNotLinesIsRefusedSoNothingHalfTranslatedIsSaved() {
        String partial = "[{\"id\":\"%s\",\"text\":\"हम बहुत खुश हैं\"}]".formatted(first.getLayerId());
        assertThatThrownBy(() -> service.parse(partial, List.of(first, second)))
                .isInstanceOf(PostProductionException.class).hasMessageContaining("missed 1 of 2");
        assertThatThrownBy(() -> service.parse("Sorry, I can't.", List.of(first)))
                .isInstanceOf(PostProductionException.class);
    }
}
