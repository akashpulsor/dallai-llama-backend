package com.dalai.llama.postprod.service.sound;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class SpeechDeliveryTest {

    @Test
    void energeticEmotionsLoosenTheVoiceAndCalmOnesSteadyIt() {
        assertThat(SpeechDelivery.voiceSettings("Joyful").get("style")).isEqualByComparingTo("0.7");
        assertThat(SpeechDelivery.voiceSettings("tender, a little teary").get("stability")).isEqualByComparingTo("0.65");
        assertThat(SpeechDelivery.voiceSettings(null).get("stability")).isEqualByComparingTo("0.45");
    }
}
