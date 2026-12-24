package com.kulvriksha.auth;

public interface SmsSender {
    void sendOtp(String phoneE164, String code);
}
