package com.dalai.llama.llmgateway.service.provider;

import com.dalai.llama.llmgateway.dto.ToolCall;

import java.util.List;

/** {@code outputTokens} is every output token the provider billed (text, thinking and image).
 * {@code imageOutputTokens} is the part of it that was image, for providers that price image
 * output differently from text and thinking (Gemini's image models: 1,120 tokens a 1K image at
 * the image rate, thinking at the much lower text rate). 0 when the provider does not split. */
public record LlmResponse(
        String content,
        int inputTokens,
        int outputTokens,
        String finishReason,
        List<ToolCall> toolCalls,
        int imageOutputTokens
) {
    public LlmResponse(String content, int inputTokens, int outputTokens, String finishReason, List<ToolCall> toolCalls) {
        this(content, inputTokens, outputTokens, finishReason, toolCalls, 0);
    }
}
