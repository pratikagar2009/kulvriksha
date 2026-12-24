package com.kulvriksha.auth;

import com.kulvriksha.common.ApiException;
import com.kulvriksha.config.AppProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

@Slf4j
@Configuration
public class SmsSenders {

    /** Phone sign-in switched off. */
    @Bean
    @ConditionalOnProperty(name = "app.sms.provider", havingValue = "none")
    SmsSender noSms() {
        return (phone, code) -> { throw new IllegalStateException("Phone sign-in is switched off"); };
    }

    /** Prints the code to the server log. For development, or for a private trial before SMS is approved. */
    @Bean
    @ConditionalOnProperty(name = "app.sms.provider", havingValue = "console")
    SmsSender consoleSms() {
        return (phone, code) -> log.info("[DEV SMS] OTP for {} is {}", PhoneService.mask(phone), code);
    }

    /** India: MSG91 Flow API with a DLT-approved template containing the variable ##otp##. */
    @Bean
    @ConditionalOnProperty(name = "app.sms.provider", havingValue = "msg91")
    SmsSender msg91Sms(AppProperties props) {
        RestClient client = RestClient.builder().baseUrl("https://control.msg91.com").build();
        return (phone, code) -> {
            try {
                Map<?, ?> reply = client.post().uri("/api/v5/flow")
                        .header("authkey", props.sms().msg91AuthKey())
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(Map.of("template_id", props.sms().msg91TemplateId(), "short_url", "0",
                                "recipients", List.of(Map.of("mobiles", phone.replace("+", ""), "otp", code))))
                        .retrieve().body(Map.class);
                // MSG91 answers HTTP 200 even when it rejects the message.
                if (reply == null || !"success".equals(reply.get("type")))
                    throw new IllegalStateException(String.valueOf(reply == null ? "empty reply" : reply.get("message")));
            } catch (Exception e) {
                log.error("MSG91 send failed: {}", e.getMessage());
                throw new ApiException(HttpStatus.BAD_GATEWAY, "SMS_FAILED", "Could not send the SMS. Please try again.");
            }
        };
    }

    /** Global: Twilio Programmable Messaging. */
    @Bean
    @ConditionalOnProperty(name = "app.sms.provider", havingValue = "twilio")
    SmsSender twilioSms(AppProperties props) {
        var s = props.sms();
        RestClient client = RestClient.builder().baseUrl("https://api.twilio.com")
                .defaultHeaders(h -> h.setBasicAuth(s.twilioAccountSid(), s.twilioAuthToken())).build();
        return (phone, code) -> {
            var form = new LinkedMultiValueMap<String, String>();
            form.add("To", phone);
            form.add("From", s.twilioFrom());
            form.add("Body", code + " is your Kulvriksha login code. It expires in 5 minutes. Do not share it.");
            try {
                client.post().uri("/2010-04-01/Accounts/{sid}/Messages.json", s.twilioAccountSid())
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED).body(form)
                        .retrieve().toBodilessEntity();
            } catch (Exception e) {
                log.error("Twilio send failed: {}", e.getMessage());
                throw new ApiException(HttpStatus.BAD_GATEWAY, "SMS_FAILED", "Could not send the SMS. Please try again.");
            }
        };
    }
}
