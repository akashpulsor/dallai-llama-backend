package com.dalai.llama.postprod.service.clip;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** ElevenLabs speech arrives as a data: URI: decoded, not downloaded. */
class DataUriFetchTest {

    @TempDir
    Path dir;

    @Test
    void base64DataIsWrittenAsTheBytesItCarries() throws Exception {
        Path target = dir.resolve("line.mp3");

        ShotClipVersionService.writeDataUri("data:audio/mpeg;base64,SUQzBA==", target);

        assertThat(Files.readAllBytes(target)).containsExactly('I', 'D', '3', 4);
    }

    @Test
    void dataThatIsNotBase64IsRefused() {
        assertThatThrownBy(() -> ShotClipVersionService.writeDataUri("data:text/plain,hello", dir.resolve("x")))
                .isInstanceOf(ClipProcessingException.class);
    }
}
