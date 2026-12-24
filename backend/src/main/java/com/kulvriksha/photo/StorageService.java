package com.kulvriksha.photo;

import org.springframework.core.io.Resource;

import java.io.IOException;
import java.io.InputStream;
import java.time.YearMonth;
import java.util.UUID;

/** Where photo files live. Always read through the API, which checks who may see each photo. */
public interface StorageService {
    String save(InputStream in, String ext, String contentType) throws IOException;

    Resource load(String key);

    void delete(String key);

    static String newKey(String ext) {
        YearMonth ym = YearMonth.now();
        return "%d/%02d/%s.%s".formatted(ym.getYear(), ym.getMonthValue(), UUID.randomUUID(), ext);
    }
}
