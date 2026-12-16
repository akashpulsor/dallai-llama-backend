package com.dalai.llama.preprod.service.generation;

import com.dalai.llama.preprod.domain.entity.CameraPlan;
import com.dalai.llama.preprod.domain.entity.CastProfile;
import com.dalai.llama.preprod.domain.entity.LightingPlan;
import com.dalai.llama.preprod.domain.entity.MotionGraphicPlan;
import com.dalai.llama.preprod.domain.entity.Shot;
import com.dalai.llama.preprod.domain.entity.ShotProductReference;

/**
 * Deterministic prompt assembly for the PRODUCTION/LIGHTING/CAMERA_PLAN shot image kinds --
 * mirrors creator-service's real {@code StoryboardService.buildProductionImagePrompt}/{@code
 * buildProductionSheetPrompt}: the prompt TEXT is built here, procedurally, from fields the shot
 * already carries (no separate LLM call to write the prompt itself). STORYBOARD stays on {@code
 * Shot.sketchPrompt}, generated once at shot-list time -- unchanged, not built here.
 */
public final class ShotImagePromptBuilder {

    /** Was written this elaborate ("not someone or something that merely resembles it... Preserve
     * the underlying identity and 3D structure exactly... reconstruct the same underlying subject
     * ...") to match creator-service's castIdentityInstruction depth for fal.ai's FLUX_PULID.
     * Confirmed live this is precisely what breaks Gemini: this exact wording against
     * gemini-2.5-flash-image reproducibly returned finishReason=IMAGE_OTHER (no image, no safety
     * block either -- Gemini's own finishMessage says only "the model could not generate the
     * image... try rephrasing the prompt") in 6/6 direct trials, and a system-wide audit of every
     * PRODUCTION-kind shot-image job showed a 70% empty-result rate (21/30) -- 0% for every other
     * kind (storyboard/lighting/camera_plan), which never use this instruction. A materially
     * shorter, natural-language version of the same request succeeded 4/4 in direct trials --
     * *only* when it used the subject's actual gendered pronoun; the identical wording with
     * "their" instead of "her" failed 0/5. Gemini's identity-lock image generation appears to
     * reward natural, ordinary phrasing about a real person over exhaustive technical constraints
     * -- so this stays short and concrete rather than trying to enumerate everything to preserve. */
    private static String personIdentityLockInstruction(String pronoun) {
        return "Generate a photorealistic image of this same person -- keep " + pronoun + " face, proportions, "
                + "and distinguishing features consistent with the attached reference photo, adapted naturally "
                + "to this shot's pose and camera angle.\n";
    }

    /** Same idea for a reference photo of an actual object/product rather than a person (see
     * {@link com.dalai.llama.preprod.domain.ProductReferenceClassification#CAST}) -- kept in the
     * same short, natural register as {@link #personIdentityLockInstruction} rather than the old
     * exhaustive-constraint phrasing, on the same evidence that shorter/plainer wording is what
     * Gemini actually honors here. */
    private static final String PRODUCT_IDENTITY_LOCK_INSTRUCTION =
            "Generate a photorealistic image of this same product -- keep its shape, materials, colors, and "
            + "distinguishing details consistent with the attached reference photo, adapted naturally to this "
            + "shot's framing and camera angle.\n";

    /** {@code CastProfile.gender} is free text (see its own field comment -- not a fixed enum), so
     * this only recognizes the common cases and falls back to "their" -- which is also the one
     * combination not validated to reliably work against Gemini today (untested beyond a small
     * sample; see the class-level trial notes). A known cast member's gender should always be set
     * via the cast-profile form specifically to avoid landing in that fallback. */
    private static String pronounFor(CastProfile castProfile) {
        String gender = castProfile == null || castProfile.getGender() == null ? "" : castProfile.getGender().trim().toLowerCase();
        if (gender.startsWith("f")) {
            return "her";
        }
        if (gender.startsWith("m")) {
            return "his";
        }
        return "their";
    }

    private ShotImagePromptBuilder() {
    }

    /** Photoreal finished commercial frame -- the actual image-to-video anchor. A shot-specific
     * {@code productReference} (see ShotProductReferenceService) takes priority over the shot's
     * assigned {@code castProfile} when both are present -- it's the more deliberate, per-shot
     * choice. Overload without a lighting plan for the shots that don't have one generated yet
     * (or for tests that don't want to fixture a plan). */
    public static String buildProductionPrompt(Shot shot, CastProfile castProfile, ShotProductReference productReference) {
        return buildProductionPrompt(shot, castProfile, productReference, null);
    }

    /** Full production-still prompt. Deliberately excludes:
     *  - {@code cameraMovement} -- a temporal verb ("slow push-in") has no meaning in a single
     *    still frame; the resulting perspective is carried by camera position + lens + framing
     *    instead. CAMERA_PLAN diagrams still emit the movement (they document it as a diagram);
     *    the PRODUCTION anchor omits it so we don't ask Gemini to render motion in a photo.
     *  - Every optional field that is null/blank on the Shot -- previously we emitted the literal
     *    text "not specified" for missing fields, which added ~10-15 noise lines to the prompt
     *    with no signal. Optional sections are omitted entirely when they'd be all-null.
     *
     *  Includes, when populated:
     *  - The rich {@code cine*} taxonomy on Shot (position / lens / framing / focus / image
     *    character) that the shot-list generator already fills. These are what make one
     *    "MCU at eye level with a 50mm" different from another; not passing them meant the still
     *    depended only on the same 5 flat fields for every shot in the project.
     *  - {@code expression/emotion/bodyLanguage} in every shot with people, not only cast-
     *    conditioned ones (previously gated inside the castProfile branch).
     *  - Selective slices of {@link LightingPlan} when available -- direction/quality of key/fill/
     *    rim and any motivated practical, NOT the numbered build steps or gear part numbers
     *    (those belong on the lighting-sheet image, not this still).
     */
    /** Backwards-compat overload -- passes no secondary characters, same behaviour as before the
     * scene-wide identity fix. */
    public static String buildProductionPrompt(Shot shot, CastProfile castProfile, ShotProductReference productReference,
                                                LightingPlan lightingPlan) {
        return buildProductionPrompt(shot, castProfile, productReference, lightingPlan, java.util.List.of());
    }

    /** {@code secondaryCasts} are every OTHER on-screen character staged in the shot's parent
     * scene (via screenplay_scene_character) whose CastProfile has a face MinIO ref -- typically
     * the antagonist alongside a protagonist-primary shot, or a supporting character in the same
     * frame. ShotImageService attaches their face images to the Gemini/fal.ai call in the same
     * order they appear here, right after the primary cast and before the product ref, so an
     * "Additional subject N" block below maps to reference image N by position. Empty list is
     * the old single-primary behaviour. */
    public static String buildProductionPrompt(Shot shot, CastProfile castProfile, ShotProductReference productReference,
                                                LightingPlan lightingPlan, java.util.List<CastProfile> secondaryCasts) {
        return buildProductionPrompt(shot, castProfile, productReference, lightingPlan, secondaryCasts, null);
    }

    /** {@code creativeDirection} is the project's approved director's treatment; its visual
     * decisions (period, colour, contrast, texture, aesthetic, photographic approach) are added as a
     * project-level look every still shares. It enhances the shot-specific prompt above it -- the
     * shot's own staging, lighting plan, identity locks and output rules are unchanged. Null on
     * projects without an approved direction. */
    public static String buildProductionPrompt(Shot shot, CastProfile castProfile, ShotProductReference productReference,
                                                LightingPlan lightingPlan, java.util.List<CastProfile> secondaryCasts,
                                                com.dalai.llama.preprod.dto.ApprovedCreativeDirectionContext creativeDirection) {
        return buildProductionPrompt(shot, castProfile, productReference, lightingPlan, secondaryCasts, creativeDirection, PromptInputs.RAW);
    }

    /** {@code inputs} is how every environment value (place, time, light, look -- see {@link PromptInput})
     * is read: as stored, or as a step shot's continuity resolution decided. Nothing environmental is
     * read from the shot, plan or direction directly, so a resolved prompt can't contradict itself. */
    public static String buildProductionPrompt(Shot shot, CastProfile castProfile, ShotProductReference productReference,
                                                LightingPlan lightingPlan, java.util.List<CastProfile> secondaryCasts,
                                                com.dalai.llama.preprod.dto.ApprovedCreativeDirectionContext creativeDirection,
                                                PromptInputs inputs) {
        return buildProductionPrompt(shot, castProfile, productReference, lightingPlan, secondaryCasts, creativeDirection,
                inputs, StoryLook.NONE);
    }

    /** {@code story} is the film's story line and how each character is dressed (see {@link StoryLook}):
     * a face photo carries only identity, so without it the model dressed people from the photo. */
    public static String buildProductionPrompt(Shot shot, CastProfile castProfile, ShotProductReference productReference,
                                                LightingPlan lightingPlan, java.util.List<CastProfile> secondaryCasts,
                                                com.dalai.llama.preprod.dto.ApprovedCreativeDirectionContext creativeDirection,
                                                PromptInputs inputs, StoryLook story) {
        PromptInput.Context context = new PromptInput.Context(shot, lightingPlan, creativeDirection);
        java.util.function.Function<PromptInput, String> in = input -> {
            String value = inputs.resolve(input, input.raw(context));
            return isEmpty(value) ? null : value;
        };
        StringBuilder sb = new StringBuilder();
        sb.append("Create one final, production-quality advertising still that will be used as an image-to-video anchor. ")
                .append("This must look like a finished cinematic commercial frame, never a storyboard, sketch, diagram, or frame with production labels.\n\n");
        // Required fields -- always emit even if null so the prompt shape stays predictable for
        // Gemini and the tests that snapshot it. Missing values here would mean a broken shot.
        sb.append("Shot type: ").append(orNotSpecified(shot.getShotType())).append("\n");
        sb.append("What happens: ").append(orNotSpecified(shot.getAction())).append("\n");
        // shot.getScriptLine() (spoken dialogue/narration) is deliberately never included here --
        // confirmed live it's a real trigger for identity-conditioned generation failures: the
        // exact same prompt/reference photo/identity instruction failed 5/5 with a quoted
        // narrator line appended, succeeded 3/3 with it removed. It also makes no sense for a
        // still frame: a photo has no audio, and a quoted spoken line sitting next to "no
        // on-image text or labels" reads as a contradiction the model has to resolve somehow.
        //
        // cameraMovement is NOT included here on purpose -- see class doc. The still is defined
        // by the RESULTING camera state, not the motion verb that produced it.
        sb.append("Camera: ").append(orNotSpecified(shot.getCameraShotSize())).append(" shot, ")
                .append(orNotSpecified(shot.getCameraAngle())).append(" angle, ")
                .append(orNotSpecified(shot.getLensSuggestion())).append(" lens.\n");
        sb.append("Composition: ").append(orNotSpecified(shot.getComposition())).append("\n");
        sb.append("Location: ").append(orNotSpecified(in.apply(PromptInput.SHOT_LOCATION))).append(", ")
                .append(orNotSpecified(in.apply(PromptInput.SHOT_TIME_OF_DAY))).append("\n");
        sb.append("Lighting mood: ").append(orNotSpecified(in.apply(PromptInput.SHOT_LIGHTING_MOOD))).append("\n");

        // Rich cinematography taxonomy -- each block is skipped whole when all its fields are
        // null, so a shot without geometry data doesn't get "Geometry: ." or "Geometry: not
        // specified, not specified, ...".
        appendSection(sb, "Camera geometry", new String[][]{
                {"height", shot.getCinePositionHeight()},
                {"distance", shot.getCinePositionDistance()},
                {"lateral", shot.getCinePositionLateral()},
                {"elevation", shot.getCinePositionElevation()},
                {"orientation", shot.getCinePositionOrientation()},
        });
        appendSection(sb, "Lens", new String[][]{
                {"focal length", shot.getCineLensFocalLength()},
                {"type", shot.getCineLensType()},
                {"optical format", shot.getCineLensOpticalFormat()},
                {"distortion", shot.getCineLensDistortion()},
                {"compression", shot.getCineLensCompression()},
                {"character", shot.getCineLensCharacter()},
        });
        appendSection(sb, "Framing", new String[][]{
                {"framing", shot.getCineFraming()},
                {"subject placement", shot.getCineSubjectPlacement()},
                {"headroom", shot.getCineHeadroom()},
                {"lead room", shot.getCineLeadRoom()},
                {"visual balance", shot.getCineVisualBalance()},
        });
        appendSection(sb, "Focus", new String[][]{
                {"target", shot.getCineFocusTarget()},
                {"distance", shot.getCineFocusDistance()},
                {"depth of field", shot.getCineDepthOfField()},
        });
        appendSection(sb, "Image character", new String[][]{
                {"contrast", in.apply(PromptInput.SHOT_CONTRAST)},
                {"color response", in.apply(PromptInput.SHOT_COLOR_RESPONSE)},
                {"grain", shot.getCineGrain()},
                {"halation", in.apply(PromptInput.SHOT_HALATION)},
                {"bloom", in.apply(PromptInput.SHOT_BLOOM)},
                {"sharpness", shot.getCineSharpness()},
                {"flare", in.apply(PromptInput.SHOT_FLARE)},
        });

        // Performance direction -- surface whether or not there's a cast profile. Previously
        // these were gated inside the identity branch, so a non-cast PRODUCTION shot never got
        // its own expression/emotion into the prompt.
        appendSection(sb, "Performance", new String[][]{
                {"expression", shot.getExpression()},
                {"emotion", shot.getEmotion()},
                {"body language", shot.getBodyLanguage()},
        });

        // Lighting plan as light sources -- never the numbered build steps (those belong on the
        // lighting sheet, not the finished frame). Absent or all-empty plan -> block omitted.
        if (lightingPlan != null) {
            appendLightSources(sb, in, context);
        }

        // Identity reference. When BOTH cast and product are present, cast leads with the
        // people-identity lock and the product rides second with its own lock -- this is
        // deliberately different from the earlier product-only-wins behavior, which silently
        // dropped the cast identity for combined shots. ShotImageService attaches both images
        // to the Gemini call in that order.
        if (productReference != null && castProfile != null) {
            appendCastIdentityBlock(sb, castProfile);
            appendSecondaryCastIdentityBlocks(sb, secondaryCasts);
            appendProductReferenceInstruction(sb, productReference);
        } else if (productReference != null) {
            appendSecondaryCastIdentityBlocks(sb, secondaryCasts);
            appendProductReferenceInstruction(sb, productReference);
        } else if (castProfile != null) {
            appendCastIdentityBlock(sb, castProfile);
            appendSecondaryCastIdentityBlocks(sb, secondaryCasts);
        } else if (secondaryCasts != null && !secondaryCasts.isEmpty()) {
            appendSecondaryCastIdentityBlocks(sb, secondaryCasts);
        }

        boolean photoAttached = castProfile != null || (secondaryCasts != null && !secondaryCasts.isEmpty());
        // ShotImageService attaches outfit photos only on its reference-image path (a face or a product).
        boolean outfitPhotosAttached = castProfile != null || productReference != null;
        appendStoryLook(sb, story, photoAttached, outfitPhotosAttached);

        String look = in.apply(PromptInput.PROJECT_LOOK);
        if (creativeDirection != null && look != null) {
            boolean adapted = !look.equals(PromptInput.PROJECT_LOOK.raw(context));
            sb.append("\nProject look -- the approved creative direction \"").append(creativeDirection.title())
                    .append(adapted ? "\", adapted to the scene the previous shot establishes:\n"
                            : "\". Every still in this film shares it; render this frame in it:\n")
                    .append(look).append('\n');
        }

        sb.append("\nOutput: ").append(orNotSpecified(shot.getAspectRatio())).append(" composition, clean mobile-safe framing, commercial lighting, no on-image text or labels.");
        return sb.toString();
    }

    /** The story this still belongs to and how its people are dressed -- the same in every shot of
     * the film, so a bride is not in a saree in one frame and a white shirt in the next. Kept in
     * plain sentences: this model honours ordinary phrasing over long constraint lists (see the
     * class notes on identity locks). */
    static void appendStoryLook(StringBuilder sb, StoryLook story, boolean photoAttached) {
        appendStoryLook(sb, story, photoAttached, false);
    }

    /** {@code outfitPhotosAttached}: the creator's outfit photos ride last among the attached images,
     * in {@link StoryLook#withOutfitPhotos()} order. */
    static void appendStoryLook(StringBuilder sb, StoryLook story, boolean photoAttached, boolean outfitPhotosAttached) {
        if (story == null || story.isEmpty()) return;
        sb.append('\n');
        if (!isEmpty(story.storyLine())) {
            sb.append("Story: ").append(story.storyLine().trim())
                    .append(" Every person, outfit, prop and place in this frame belongs to this story.\n");
        }
        if (!isEmpty(story.moment())) {
            sb.append("This moment: ").append(story.moment().trim()).append('\n');
        }
        java.util.List<StoryLook.CharacterLook> dressed = story.characters().stream()
                .filter(c -> !isEmpty(c.name()) && !isEmpty(c.wardrobe()))
                .toList();
        if (!dressed.isEmpty()) {
            sb.append("Wardrobe in this scene, the same in every shot of it:\n");
            for (StoryLook.CharacterLook c : dressed) {
                sb.append("- ").append(c.name().trim()).append(c.inShot() ? " (this shot)" : "").append(": ")
                        .append(c.wardrobe().trim()).append('\n');
            }
        }
        if (!isEmpty(story.details())) {
            sb.append("Details this moment needs: ").append(story.details().trim()).append('\n');
        }
        java.util.List<StoryLook.CharacterLook> withPhoto = outfitPhotosAttached ? story.withOutfitPhotos() : java.util.List.of();
        if (!withPhoto.isEmpty()) {
            sb.append(withPhoto.size() == 1 ? "The last attached image is an outfit photo for "
                            : "The last " + withPhoto.size() + " attached images are outfit photos, in this order: ")
                    .append(withPhoto.stream().map(c -> c.name().trim()).collect(java.util.stream.Collectors.joining(", ")))
                    .append(". Dress ").append(withPhoto.size() == 1 ? "that person" : "each of them")
                    .append(" exactly in the outfit shown: the same garments, colours, fabric, pattern and jewellery. ")
                    .append("Take only the clothes from an outfit photo, never the person, face, pose or background in it.\n");
        }
        if (photoAttached && (!dressed.isEmpty() || !withPhoto.isEmpty())) {
            sb.append("Take only the face from each face reference photo. Dress each person as described here, never in the clothes from their face photo.\n");
        }
    }

    /** Additional identity locks for every OTHER on-screen character in the scene. Numbered
     * "Additional subject 1..N" so the ordered reference-image attachments (same order in
     * ShotImageService) map cleanly to the named subject in the prompt -- Gemini has no other
     * way to correlate a reference photo with the person description in text. */
    private static void appendSecondaryCastIdentityBlocks(StringBuilder sb, java.util.List<CastProfile> secondaryCasts) {
        if (secondaryCasts == null || secondaryCasts.isEmpty()) return;
        int index = 0;
        for (CastProfile secondary : secondaryCasts) {
            if (secondary == null) continue;
            index++;
            // Never the actor's name -- see appendCastIdentityBlock.
            sb.append("\nAdditional subject ").append(index).append(": the person in the next attached reference photo");
            String secondaryIdentity = IdentityText.withoutWardrobe(secondary.getDescription());
            if (secondaryIdentity != null) {
                sb.append(" -- ").append(secondaryIdentity);
            }
            sb.append(". A reference photo is attached as the IDENTITY REFERENCE for this subject in that position.\n")
                    .append(personIdentityLockInstruction(pronounFor(secondary)));
        }
    }

    /** Shared cast-identity block extracted from the original inline branch. Only performs the
     * identity lock; performance fields (expression/emotion/body language) are appended by the
     * dedicated "Performance" section higher up so they land regardless of whether a cast
     * profile is attached. */
    private static void appendCastIdentityBlock(StringBuilder sb, CastProfile castProfile) {
        // The actor's name never reaches the image model. "Generate a photorealistic image ...
        // depict Uma Dixit" reads to Gemini as a realistic picture of a named real person, which it
        // withholds (IMAGE_OTHER) -- replayed live: the identical prompt with only the name swapped
        // for the character's returned the image 2/2, with or without the photo. The shot's action
        // already names the character; the photo carries the identity.
        sb.append("\nPrimary subject: the person in the attached reference photo");
        // Identity only: the library description also says what the actor wore in their photo.
        String identity = IdentityText.withoutWardrobe(castProfile.getDescription());
        if (identity != null) {
            sb.append(" -- ").append(identity);
        }
        sb.append(". A reference photo is attached as the PRIMARY IDENTITY REFERENCE for this subject.\n")
                .append(personIdentityLockInstruction(pronounFor(castProfile)));
    }

    /** The plan's gear written as where each light comes from and where it sits. Listed as bare
     * gear ("LED desk lamp, foam board, smartphone flashlight") the model drew the props or read the
     * scene as a tabletop set; as light sources it renders the light they cast on the real scene. */
    private static void appendLightSources(StringBuilder sb, java.util.function.Function<PromptInput, String> resolved,
                                           PromptInput.Context context) {
        Object[][] sources = {
                {PromptInput.LIGHTING_KEY, "Key light comes from", "Key light"},
                {PromptInput.LIGHTING_FILL, "Fill light comes from", "Fill light"},
                {PromptInput.LIGHTING_RIM, "Rim light comes from", "Rim light"},
                {PromptInput.LIGHTING_NEG_FILL, "Shadows are deepened by", "Shadows"},
                {PromptInput.LIGHTING_DIFFUSER, "Light is softened by", "Softening"},
        };
        StringBuilder lines = new StringBuilder();
        for (Object[] source : sources) {
            PromptInput input = (PromptInput) source[0];
            String value = resolved.apply(input);
            if (isEmpty(value)) continue;
            // A gear line restated by continuity no longer names gear -- it says how the light already
            // in the scene does the same job -- so it is labelled by its role instead.
            boolean restated = !value.trim().equals(input.raw(context));
            lines.append("- ").append(restated ? source[2] + ": " + value.trim() : source[1] + " " + lowerFirst(value.trim())).append('\n');
        }
        String intent = resolved.apply(PromptInput.LIGHTING_INTENT);
        boolean hasIntent = !isEmpty(intent);
        if (lines.isEmpty() && !hasIntent) return;
        sb.append("Lighting plan -- the light sources and where they sit. Render the light they cast on the scene at its real scale; ")
                .append("the equipment itself stays out of frame:\n");
        if (hasIntent) sb.append("- Intent: ").append(intent.trim()).append('\n');
        sb.append(lines);
    }

    /** "A bright LED lamp" -> "a bright LED lamp" so it reads on after "comes from"; an acronym
     * ("LED panel") keeps its case. */
    private static String lowerFirst(String text) {
        if (text.length() < 2 || !Character.isUpperCase(text.charAt(0))) return text;
        char next = text.charAt(1);
        return Character.isLowerCase(next) || next == ' ' ? Character.toLowerCase(text.charAt(0)) + text.substring(1) : text;
    }

    /** Blank, or a placeholder the plan generator writes for "nothing" -- printing those gave the
     * model lines like "expression null, body language null". */
    private static boolean isEmpty(String value) {
        return PromptInput.isEmpty(value);
    }

    /** Emits "Section: k1 v1, k2 v2, ..." only for non-null/non-blank values. When every value
     * in the section is null or blank the whole section is omitted (including its label). */
    private static void appendSection(StringBuilder sb, String label, String[][] entries) {
        StringBuilder inner = new StringBuilder();
        for (String[] entry : entries) {
            String value = entry[1];
            if (isEmpty(value)) continue;
            if (inner.length() > 0) inner.append(", ");
            inner.append(entry[0]).append(' ').append(value.trim());
        }
        if (inner.length() == 0) return;
        sb.append(label).append(": ").append(inner).append("\n");
    }

    /** Rookie-executable lighting build sheet: light placement, phone position, shadows, setup
     * steps -- a technical diagram, not a photoreal frame. Uses the shot's {@link LightingPlan}
     * (6 gear slots, ordered build steps) when one has been generated; falls back to the shot's
     * own flat fields otherwise so a shot without a plan yet still gets a reasonable prompt. */
    public static String buildLightingSheetPrompt(Shot shot, LightingPlan plan) {
        StringBuilder sb = new StringBuilder();
        sb.append("Professional color production planning sheet: a rookie-executable lighting build sheet, ")
                .append(orNotSpecified(shot.getAspectRatio())).append(" composition. ")
                .append("This is for one specific shot, not a generic lighting diagram -- show exact light placement, ")
                .append("subject position, phone/camera position, practical or window light sources, shadow direction, ")
                .append("and quick numbered setup steps. Render as a clear top-down map plus a perspective sketch, readable labels, ")
                .append("checklist steps, mobile-review-sized text.\n\n");
        sb.append("Subject & action (place this exact subject in the diagram, not a generic stand-in): ")
                .append(orNotSpecified(shot.getAction())).append("\n");
        if (plan != null) {
            sb.append("Cinematic intent: ").append(orNotSpecified(plan.getCinematicIntent())).append("\n");
            sb.append("Key light: ").append(orNotSpecified(plan.getKeyLightGear())).append("\n");
            sb.append("Fill light: ").append(orNotSpecified(plan.getFillLightGear())).append("\n");
            sb.append("Rim light: ").append(orNotSpecified(plan.getRimLightGear())).append("\n");
            sb.append("Negative fill: ").append(orNotSpecified(plan.getNegFillGear())).append("\n");
            sb.append("Diffuser: ").append(orNotSpecified(plan.getDiffuserGear())).append("\n");
            sb.append("Camera rig: ").append(orNotSpecified(plan.getCameraRigGear())).append("\n");
            sb.append("Setup steps:\n").append(orNotSpecified(plan.getBuildSteps())).append("\n");
        } else {
            sb.append("Lighting mood: ").append(orNotSpecified(shot.getLightingMood())).append("\n");
            sb.append("Location: ").append(orNotSpecified(shot.getLocation())).append(", ").append(orNotSpecified(shot.getTimeOfDay())).append("\n");
        }
        sb.append("Safe zone notes: ").append(orNotSpecified(shot.getSafeZoneNotes())).append("\n");
        sb.append("Do not invent lighting gear beyond what a solo smartphone creator would plausibly own.");
        return sb.toString();
    }

    /** Shoot-ready DP camera plan: position, lens, framing box, movement path, blocking. Uses the
     * shot's {@link CameraPlan} (blocking map, ordered execution steps, gimbal settings) when one
     * has been generated; falls back to the shot's own flat fields otherwise. */
    public static String buildCameraPlanSheetPrompt(Shot shot, CameraPlan plan) {
        StringBuilder sb = new StringBuilder();
        sb.append("Professional color production planning sheet: a shoot-ready camera plan sheet, ")
                .append(orNotSpecified(shot.getAspectRatio())).append(" composition. ")
                .append("This is for one specific shot -- show exact camera position, lens choice, framing box, ")
                .append("movement path (if any), subject blocking, and safe-frame notes. Render as a clear top-down map ")
                .append("plus a perspective sketch, readable labels, numbered steps, mobile-review-sized text.\n\n");
        sb.append("Subject & action (place this exact subject in the diagram, not a generic stand-in): ")
                .append(orNotSpecified(shot.getAction())).append("\n");
        sb.append("Camera: ").append(orNotSpecified(shot.getCameraShotSize())).append(" shot, ")
                .append(orNotSpecified(shot.getCameraAngle())).append(" angle, ")
                .append(orNotSpecified(shot.getCameraMovement())).append(" movement, ")
                .append(orNotSpecified(shot.getLensSuggestion())).append(" lens, ")
                .append(shot.getFps() == null ? "unspecified" : shot.getFps()).append(" fps.\n");
        sb.append("Composition: ").append(orNotSpecified(shot.getComposition())).append("\n");
        sb.append("Mobile focus area: ").append(orNotSpecified(shot.getMobileFocusArea())).append("\n");
        if (plan != null) {
            sb.append("Blocking map: ").append(orNotSpecified(plan.getBlockingMap())).append("\n");
            sb.append("Execution steps:\n").append(orNotSpecified(plan.getExecutionSteps())).append("\n");
            if (Boolean.TRUE.equals(plan.getGimbalEnabled())) {
                sb.append("Gimbal: ").append(orNotSpecified(plan.getGimbalDevice())).append(", mode ")
                        .append(orNotSpecified(plan.getGimbalMode())).append(", pan ").append(orNotSpecified(plan.getGimbalPanSpeed()))
                        .append(", tilt ").append(orNotSpecified(plan.getGimbalTiltSpeed())).append("\n");
            }
            if (plan.getSafetyFlags() != null && !plan.getSafetyFlags().isBlank()) {
                sb.append("Safety: ").append(plan.getSafetyFlags()).append("\n");
            }
        }
        sb.append("Do not invent camera gear beyond what a solo smartphone creator would plausibly own.");
        return sb.toString();
    }

    /** Preview of the on-screen graphic itself for a MOTION_GRAPHIC shot. These shots have no
     * cinematography (no lighting/camera plans), so this is their equivalent visual: a still
     * rendering of what the finished animated overlay/text/data beat will look like at the
     * halfway frame. Driven by the shot's {@link MotionGraphicPlan} (concept, on-screen text,
     * visual style, animation notes) which the planning step wrote first; falls back to the
     * shot's own fields when no plan exists yet so a manual regenerate still gets something. */
    public static String buildMotionGraphicPreviewPrompt(Shot shot, MotionGraphicPlan plan) {
        StringBuilder sb = new StringBuilder();
        sb.append("Design mockup: a single still frame preview of a motion graphic overlay for a short-form vertical video, ")
                .append(orNotSpecified(shot.getAspectRatio())).append(" composition. ")
                .append("Show what the finished animated graphic looks like at its most legible mid-frame -- text, iconography, and color ")
                .append("styling all rendered flat with clear hierarchy, mobile-review-sized type, no photorealistic subjects. ")
                .append("Do not draw storyboard sketch marks, camera-diagram arrows, or a cinematography plan -- this is the graphic itself, ")
                .append("as it will appear on screen.\n\n");
        if (plan != null) {
            sb.append("Concept: ").append(orNotSpecified(plan.getConcept())).append("\n");
            sb.append("On-screen text (render this text visibly in the frame, verbatim): ")
                    .append(orNotSpecified(plan.getOnScreenText())).append("\n");
            sb.append("Visual style: ").append(orNotSpecified(plan.getVisualStyle())).append("\n");
            sb.append("Animation notes (describe the motion in a footer caption, do not animate): ")
                    .append(orNotSpecified(plan.getAnimationNotes())).append("\n");
        } else {
            sb.append("Beat: ").append(orNotSpecified(shot.getAction())).append("\n");
            sb.append("Script line (on-screen text if applicable): ").append(orNotSpecified(shot.getScriptLine())).append("\n");
        }
        return sb.toString();
    }

    private static void appendProductReferenceInstruction(StringBuilder sb, ShotProductReference reference) {
        if (reference.getClassification() == com.dalai.llama.preprod.domain.ProductReferenceClassification.CAST) {
            boolean isPerson = reference.getPersonDescription() != null && !reference.getPersonDescription().isBlank();
            sb.append("\nA reference photo is attached as the PRIMARY IDENTITY REFERENCE.")
                    .append(isPerson ? " It shows: " + reference.getPersonDescription() + "." : "")
                    .append("\n").append(isPerson ? personIdentityLockInstruction("their") : PRODUCT_IDENTITY_LOCK_INSTRUCTION);
            return;
        }
        sb.append("\nA style reference photo is attached, marked INSPIRATION_ONLY. ");
        if (reference.getDetectedSubject() != null && !reference.getDetectedSubject().isBlank()) {
            sb.append("It shows: ").append(reference.getDetectedSubject());
            if (reference.getDominantMood() != null && !reference.getDominantMood().isBlank()) {
                sb.append(" (").append(reference.getDominantMood()).append(")");
            }
            sb.append(". ");
        }
        sb.append("Reinterpret this same visual concept, action, and energy using this project's actual subject -- ")
                .append("keep the composition, motion, and mood, but never depict the reference's own product, ingredient, or any branding shown in it.\n");
        if (Boolean.TRUE.equals(reference.getIgnoreSubject())) {
            sb.append("Ignore the photographed subject entirely -- borrow only abstract color, lighting, and composition.\n");
        } else {
            if (reference.getReferenceCameraAngle() != null && !reference.getReferenceCameraAngle().isBlank()) {
                sb.append("Camera framing to emulate: ").append(reference.getReferenceCameraAngle()).append(". ");
            }
            if (reference.getReferenceLightingStyle() != null && !reference.getReferenceLightingStyle().isBlank()) {
                sb.append("Lighting to emulate: ").append(reference.getReferenceLightingStyle()).append(". ");
            }
            if (reference.getReferenceMotion() != null && !reference.getReferenceMotion().isBlank()) {
                sb.append("Motion/energy to emulate: ").append(reference.getReferenceMotion()).append(".");
            }
            sb.append("\n");
        }
    }

    private static String orNotSpecified(Object value) {
        if (value == null) {
            return "not specified";
        }
        String text = value.toString();
        return isEmpty(text) ? "not specified" : text;
    }
}
