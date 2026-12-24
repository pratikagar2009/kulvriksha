package com.kulvriksha.auth;

import com.google.i18n.phonenumbers.NumberParseException;
import com.google.i18n.phonenumbers.PhoneNumberUtil;
import com.google.i18n.phonenumbers.Phonenumber;
import com.kulvriksha.common.ApiException;
import com.kulvriksha.config.AppProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class PhoneService {
    private final AppProperties props;
    private final PhoneNumberUtil util = PhoneNumberUtil.getInstance();

    /** Returns E.164 (e.g. +919876543210) or throws 400. */
    public String normalize(String raw) {
        if (raw == null || raw.isBlank()) throw ApiException.badRequest("Phone number is required");
        try {
            Phonenumber.PhoneNumber n = util.parse(raw.trim(), props.defaultRegion());
            if (!util.isValidNumber(n)) throw ApiException.badRequest("That phone number doesn't look valid");
            return util.format(n, PhoneNumberUtil.PhoneNumberFormat.E164);
        } catch (NumberParseException e) {
            throw ApiException.badRequest("That phone number doesn't look valid");
        }
    }

    public String normalizeOptional(String raw) {
        return raw == null || raw.isBlank() ? null : normalize(raw);
    }

    public static String mask(String e164) {
        if (e164 == null || e164.length() < 8) return e164;
        return e164.substring(0, 3) + " ••••• " + e164.substring(e164.length() - 4);
    }
}
