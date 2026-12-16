package com.dalai.llama.preprod.dto;

import java.util.UUID;

/** A creator's own outfit for one person in a scene ({@code characterId} set) or the scene's details
 * ({@code characterId} null). A blank {@code value} hands it back to the plan. */
public record SetSceneLookRequest(UUID sceneId, UUID characterId, String value) {
}
