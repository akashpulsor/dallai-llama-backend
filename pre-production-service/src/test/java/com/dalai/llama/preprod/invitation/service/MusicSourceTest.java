package com.dalai.llama.preprod.invitation.service;

import com.dalai.llama.preprod.invitation.exception.InvitationException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** The server fetches an AI song by URL, so only the music provider's file host may be named. */
class MusicSourceTest {

    @Test
    void theMusicProvidersFilesAreAccepted() {
        assertThat(MediaService.musicSource("https://v3.fal.media/files/lion/abc.mp3").getHost()).isEqualTo("v3.fal.media");
        assertThat(MediaService.musicSource("https://fal.media/files/x.wav")).isNotNull();
    }

    @Test
    void anythingElseIsRefused() {
        for (String bad : new String[]{"http://v3.fal.media/a.mp3", "https://evil.com/fal.media.mp3", "https://fal.media.evil.com/a.mp3",
                "https://v3.fal.media:8443/a.mp3", "https://169.254.169.254/latest", "file:///etc/passwd", "", null}) {
            assertThatThrownBy(() -> MediaService.musicSource(bad)).as(String.valueOf(bad)).isInstanceOf(InvitationException.class);
        }
    }

    @Test
    void onlyAudioFilesAreTakenAsSongs() {
        assertThat(MediaService.audioType("audio/mpeg; charset=binary")).isEqualTo("audio/mpeg");
        assertThatThrownBy(() -> MediaService.audioType("image/png")).isInstanceOf(InvitationException.class);
        assertThatThrownBy(() -> MediaService.audioType("audio/x-unknown")).isInstanceOf(InvitationException.class);
    }
}
