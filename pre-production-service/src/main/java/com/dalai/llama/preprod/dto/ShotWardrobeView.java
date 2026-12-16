package com.dalai.llama.preprod.dto;

import java.util.UUID;

/** What one person wears in a shot's scene, as its stills were drawn. {@code outfit} is null when the
 * creator gave only an outfit photo: the shot's production frame already shows it. */
public record ShotWardrobeView(UUID scriptCharacterId, String characterName, String outfit) {
}
