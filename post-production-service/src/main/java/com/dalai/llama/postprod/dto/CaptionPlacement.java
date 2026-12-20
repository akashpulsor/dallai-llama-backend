package com.dalai.llama.postprod.dto;

import com.dalai.llama.postprod.domain.CaptionPosition;
import com.dalai.llama.postprod.domain.CaptionSize;
import jakarta.validation.constraints.Pattern;

/** Where a caption sits, how big and in what colour (#RRGGBB); each null keeps the look's own. Sent
 * whole: a PATCH carrying one replaces all three. */
public record CaptionPlacement(CaptionPosition position, CaptionSize size,
                               @Pattern(regexp = "^#[0-9A-Fa-f]{6}$") String colour) {
}
