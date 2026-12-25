package com.kulvriksha.photo;

import com.kulvriksha.photo.PhotoService.PhotoDto;
import com.kulvriksha.photo.PhotoService.PhotoUpdate;
import com.kulvriksha.user.CurrentUser;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class PhotoController {
    private final PhotoService service;

    @GetMapping("/persons/{personId}/photos")
    public List<PhotoDto> list(@PathVariable Long personId) {
        return service.list(CurrentUser.get(), personId);
    }

    @PostMapping(value = "/persons/{personId}/photos", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public PhotoDto upload(@PathVariable Long personId,
                           @RequestPart("file") MultipartFile file,
                           @RequestParam(required = false) String caption,
                           @RequestParam(required = false) Visibility visibility,
                           @RequestParam(required = false) Set<Long> allowedPersonIds) throws IOException {
        return service.upload(CurrentUser.get(), personId, file, caption, visibility, allowedPersonIds);
    }

    @GetMapping("/photos/{id}/file")
    public ResponseEntity<Resource> file(@PathVariable Long id) {
        var f = service.file(CurrentUser.get(), id);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(f.contentType()))
                .cacheControl(CacheControl.maxAge(1, TimeUnit.HOURS).cachePrivate())
                .header("X-Content-Type-Options", "nosniff")
                .body(f.resource());
    }

    @PostMapping(value = "/persons/{personId}/avatar", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, String> setAvatar(@PathVariable Long personId, @RequestPart("file") MultipartFile file) throws IOException {
        return Map.of("avatarUrl", service.setAvatar(CurrentUser.get(), personId, file));
    }

    @GetMapping("/persons/{personId}/avatar")
    public ResponseEntity<Resource> avatar(@PathVariable Long personId) {
        var f = service.avatar(CurrentUser.get(), personId);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(f.contentType()))
                .cacheControl(CacheControl.maxAge(7, TimeUnit.DAYS).cachePrivate())
                .header("X-Content-Type-Options", "nosniff")
                .body(f.resource());
    }

    @DeleteMapping("/persons/{personId}/avatar")
    public ResponseEntity<Void> removeAvatar(@PathVariable Long personId) {
        service.removeAvatar(CurrentUser.get(), personId);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/photos/{id}")
    public PhotoDto update(@PathVariable Long id, @RequestBody PhotoUpdate in) {
        return service.update(CurrentUser.get(), id, in);
    }

    @DeleteMapping("/photos/{id}")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        service.delete(CurrentUser.get(), id);
        return ResponseEntity.noContent().build();
    }
}
