package com.dalai.llama.llmgateway.service;

import com.dalai.llama.llmgateway.domain.entity.RateCard;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** A Gemini image call is priced the way Google bills it: image tokens at the image rate, text and
 * thinking at the text rate. Numbers are a real Nano Banana 2 production frame from Dec 2026. */
class ImageModelCostTest {

    private static RateCard nanoBanana2(BigDecimal textRate) {
        RateCard card = new RateCard();
        card.setModelId("gemini-3.1-flash-image");
        card.setInputTokenCost(new BigDecimal("0.0000005"));
        card.setOutputTokenCost(new BigDecimal("0.00006"));
        card.setTextOutputTokenCost(textRate);
        return card;
    }

    @Test
    void imageTokensAtTheImageRateAndThinkingAtTheTextRate() {
        BigDecimal cost = LlmGatewayService.computeCost(nanoBanana2(new BigDecimal("0.000003")), "image",
                485, 1403, 1120, Map.of());

        // 485 x 0.0000005 + 1120 x 0.00006 + 283 x 0.000003 = 0.0002425 + 0.0672 + 0.000849
        assertThat(cost).isEqualByComparingTo("0.0682915");
    }

    @Test
    void withoutATextRateAllOutputKeepsTheImageRate() {
        BigDecimal cost = LlmGatewayService.computeCost(nanoBanana2(null), "image", 485, 1403, 1120, Map.of());

        assertThat(cost).isEqualByComparingTo("0.0844225");
    }

    @Test
    void aTextModelIsPricedAsBefore() {
        RateCard flash = new RateCard();
        flash.setInputTokenCost(new BigDecimal("0.0000003"));
        flash.setOutputTokenCost(new BigDecimal("0.0000025"));

        BigDecimal cost = LlmGatewayService.computeCost(flash, "text", 1000, 400, Map.of());

        assertThat(cost).isEqualByComparingTo("0.0013");
    }
}
