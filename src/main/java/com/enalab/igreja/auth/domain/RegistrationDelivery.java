package com.enalab.igreja.auth.domain;

public interface RegistrationDelivery {
    boolean isAvailable(RegistrationChannel channel);
    void sendEmail(String email, String code);
    String sendSms(String phone);
    Verification verifySms(String verificationSid, String phone, String code);

    enum Verification { APPROVED, INVALID, EXPIRED, LIMITED }
}
