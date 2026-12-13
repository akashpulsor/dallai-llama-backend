package com.dalai.llama.preprod.invitation.service;

/** Port for outgoing invitation mail, so services and tests never touch SMTP directly. */
public interface InviteMailer {

    void sendLoginCode(String toEmail, String code, int validMinutes);
}
