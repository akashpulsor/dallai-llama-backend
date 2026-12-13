package com.dalai.llama.preprod.invitation.service;

/** Port for outgoing invitation mail, so services and tests never touch SMTP directly. */
public interface InviteMailer {

    void sendLoginCode(String toEmail, String code, int validMinutes);

    /** Tell someone they can now open a wedding card in the studio (a helper, or the couple a
     * creator made it for). Best effort: a failure is logged, never thrown. */
    void sendCardAccess(String toEmail, String byName, String couple, boolean owner);

    /** A creator took the couple's request to make their card. Best effort. */
    void sendCreatorAssigned(String toEmail, String creatorName, String couple);
}
