package com.dalai.llama.preprod.invitation.service;

/** Port for outgoing invitation mail, so services and tests never touch SMTP directly. */
public interface InviteMailer {

    void sendLoginCode(String toEmail, String code, int validMinutes);

    /** Tell someone they can now open a wedding card in the studio (a helper, or the couple a
     * creator made it for). Best effort: a failure is logged, never thrown. */
    void sendCardAccess(String toEmail, String byName, String couple, boolean owner);

    /** A creator took the couple's request to make their card. Best effort. */
    void sendCreatorAssigned(String toEmail, String creatorName, String couple);

    /** Our team has a video to make by the deadline. Best effort. */
    void sendVideoToMake(String toEmail, String couple, String videoDesign, java.util.UUID jobId, java.util.UUID invitationId,
                         String cardLink, java.util.List<String> photoUrls, java.time.OffsetDateTime due);

    /** The couple's invitation video is in their card. Best effort. */
    void sendVideoReady(String toEmail, String couple, String cardLink);

    /** The card as a video is made: watch it in the studio; download it there once it's on a video plan. */
    void sendCardVideoReady(String toEmail, String couple, boolean paid);

    /** To us (ops): a free card just went live, with who published it, so we can call and offer a plan. */
    void sendFreeCardLead(String toEmail, FreeCardLead lead);

    /** Who published a free card, and the card. */
    record FreeCardLead(String name, String relation, String phone, String email, String couple, String link) {}
}
