package com.kulvriksha.photo;

import com.kulvriksha.audit.AuditService;
import com.kulvriksha.common.ApiException;
import com.kulvriksha.person.Person;
import com.kulvriksha.person.PersonRepository;
import com.kulvriksha.person.PermissionService;
import com.kulvriksha.user.Role;
import com.kulvriksha.user.User;
import com.kulvriksha.user.UserPrincipal;
import com.kulvriksha.user.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;

@Service
@RequiredArgsConstructor
public class PhotoService {
    /** How many photos one member can keep on one person's card. The profile picture is separate. */
    static final int MAX_PHOTOS = 5;
    static final long MAX_AVATAR_BYTES = 2 * 1024 * 1024;

    private final PhotoRepository photos;
    private final PersonRepository persons;
    private final UserRepository users;
    private final PermissionService perms;
    private final StorageService storage;
    private final AuditService audit;

    public record PhotoDto(Long id, Long personId, Long uploaderId, String uploaderName, String caption,
                           Visibility visibility, Set<Long> allowedPersonIds, Instant createdAt,
                           String url, boolean mine, boolean canDelete) {}

    public record PhotoUpdate(String caption, Visibility visibility, Set<Long> allowedPersonIds) {}

    boolean canSee(UserPrincipal u, Photo p) {
        if (u.id().equals(p.getUploaderId())) return true;
        return switch (p.getVisibility()) {
            case FAMILY -> perms.canView(u, p.getPersonId());
            case SELECTED -> u.personId() != null && p.getAllowedPersonIds().contains(u.personId());
            case ONLY_ME -> false;
        };
    }

    private PhotoDto toDto(UserPrincipal u, Photo p) {
        boolean mine = u.id().equals(p.getUploaderId());
        String uploaderName = Optional.ofNullable(p.getUploaderId()).flatMap(users::findById)
                .map(User::getPersonId).flatMap(persons::findById).map(Person::fullName).orElse("A family member");
        return new PhotoDto(p.getId(), p.getPersonId(), p.getUploaderId(), uploaderName, p.getCaption(),
                p.getVisibility(), mine ? p.getAllowedPersonIds() : Set.of(), p.getCreatedAt(),
                "/api/photos/" + p.getId() + "/file", mine, mine || u.isAdmin());
    }

    @Transactional(readOnly = true)
    public List<PhotoDto> list(UserPrincipal u, Long personId) {
        perms.requireView(u, personId);
        return photos.findByPersonIdOrderByCreatedAtDesc(personId).stream()
                .filter(p -> canSee(u, p)).map(p -> toDto(u, p)).toList();
    }

    @Transactional
    public PhotoDto upload(UserPrincipal u, Long personId, MultipartFile file, String caption,
                           Visibility visibility, Set<Long> allowed) throws IOException {
        requireUpload(u, personId);
        if (file == null || file.isEmpty()) throw ApiException.badRequest("Choose a photo to upload");
        users.lockById(u.id());
        if (photos.countByPersonIdAndUploaderId(personId, u.id()) >= MAX_PHOTOS)
            throw ApiException.conflict("PHOTO_LIMIT", "You can keep up to " + MAX_PHOTOS
                    + " photos here. Delete one of your older photos to add another.");

        try (InputStream raw = new BufferedInputStream(file.getInputStream())) {
            raw.mark(16);
            byte[] head = raw.readNBytes(12);
            raw.reset();
            String[] type = sniff(head);
            if (type == null) throw new ApiException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED",
                    "Only JPEG, PNG, WebP, GIF or HEIC images are allowed");
            String key = storage.save(raw, type[1], type[0]);
            Photo p = new Photo();
            p.setPersonId(personId);
            p.setUploaderId(u.id());
            p.setStorageKey(key);
            p.setContentType(type[0]);
            p.setSizeBytes(file.getSize());
            p.setCaption(caption == null ? null : caption.substring(0, Math.min(500, caption.length())));
            p.setVisibility(visibility == null ? Visibility.FAMILY : visibility);
            p.setAllowedPersonIds(sanitizeAllowed(u, allowed));
            p = photos.save(p);
            audit.log(u.id(), "PHOTO_UPLOAD", "PHOTO", p.getId(), "person " + personId);
            return toDto(u, p);
        }
    }

    private Person requireUpload(UserPrincipal u, Long personId) {
        if (u.role() == Role.VIEWER) throw ApiException.forbidden("Viewers cannot upload photos");
        Person person = persons.findById(personId).orElseThrow(() -> ApiException.notFound("Person"));
        perms.requireView(u, personId);
        if (!personId.equals(u.personId()) && !perms.canEdit(u, person))
            throw ApiException.forbidden("You can add photos to your own profile or to people you manage");
        return person;
    }

    // ---------- profile picture: one per person, seen by everyone who can see the person ----------

    @Transactional
    public String setAvatar(UserPrincipal u, Long personId, MultipartFile file) throws IOException {
        Person person = requireUpload(u, personId);
        if (file == null || file.isEmpty()) throw ApiException.badRequest("Choose a picture to upload");
        if (file.getSize() > MAX_AVATAR_BYTES)
            throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "TOO_LARGE", "Profile pictures can be up to 2 MB");
        try (InputStream in = new BufferedInputStream(file.getInputStream())) {
            in.mark(16);
            byte[] head = in.readNBytes(12);
            in.reset();
            String[] type = sniff(head);
            if (type == null || !Set.of("jpg", "png", "webp").contains(type[1]))
                throw new ApiException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED", "Profile pictures must be JPEG, PNG or WebP");
            deleteAfterCommit(person.getAvatarKey());
            person.setAvatarKey(storage.save(in, type[1], type[0]));
            person.setAvatarType(type[0]);
            persons.save(person);
            audit.log(u.id(), "AVATAR_SET", "PERSON", personId, null);
            return person.avatarUrl();
        }
    }

    @Transactional(readOnly = true)
    public FileResult avatar(UserPrincipal u, Long personId) {
        perms.requireView(u, personId);
        Person p = persons.findById(personId).filter(x -> x.getAvatarKey() != null)
                .orElseThrow(() -> ApiException.notFound("Profile picture"));
        return new FileResult(storage.load(p.getAvatarKey()), p.getAvatarType());
    }

    @Transactional
    public void removeAvatar(UserPrincipal u, Long personId) {
        Person person = requireUpload(u, personId);
        if (person.getAvatarKey() == null) return;
        deleteAfterCommit(person.getAvatarKey());
        person.setAvatarKey(null);
        person.setAvatarType(null);
        persons.save(person);
        audit.log(u.id(), "AVATAR_REMOVE", "PERSON", personId, null);
    }

    /** When two cards become one, the kept card's picture wins. */
    public void mergeAvatar(Person keep, Person dup) {
        if (keep.getAvatarKey() == null) {
            keep.setAvatarKey(dup.getAvatarKey());
            keep.setAvatarType(dup.getAvatarType());
        } else {
            deleteAfterCommit(dup.getAvatarKey());
        }
    }

    /** Files can't be rolled back, so remove them only once the database change is final. */
    private void deleteAfterCommit(String key) {
        if (key == null) return;
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                storage.delete(key);
            }
        });
    }

    private Set<Long> sanitizeAllowed(UserPrincipal u, Set<Long> allowed) {
        if (allowed == null || allowed.isEmpty()) return new HashSet<>();
        Set<Long> fam = u.personId() == null ? Set.of() : perms.family(u.personId());
        Set<Long> out = new HashSet<>();
        for (Long id : allowed) if (u.isAdmin() || fam.contains(id)) out.add(id);
        return out;
    }

    /** Returns [contentType, extension] from magic bytes, or null. */
    static String[] sniff(byte[] h) {
        if (h.length >= 3 && (h[0] & 0xFF) == 0xFF && (h[1] & 0xFF) == 0xD8 && (h[2] & 0xFF) == 0xFF)
            return new String[]{"image/jpeg", "jpg"};
        if (h.length >= 4 && (h[0] & 0xFF) == 0x89 && h[1] == 'P' && h[2] == 'N' && h[3] == 'G')
            return new String[]{"image/png", "png"};
        if (h.length >= 4 && h[0] == 'G' && h[1] == 'I' && h[2] == 'F' && h[3] == '8')
            return new String[]{"image/gif", "gif"};
        if (h.length >= 12 && new String(h, 0, 4, StandardCharsets.US_ASCII).equals("RIFF")
                && new String(h, 8, 4, StandardCharsets.US_ASCII).equals("WEBP"))
            return new String[]{"image/webp", "webp"};
        if (h.length >= 12 && new String(h, 4, 4, StandardCharsets.US_ASCII).equals("ftyp")) {
            String brand = new String(h, 8, 4, StandardCharsets.US_ASCII);
            if (brand.startsWith("hei") || brand.startsWith("mif") || brand.startsWith("hev"))
                return new String[]{"image/heic", "heic"};
        }
        return null;
    }

    public record FileResult(Resource resource, String contentType) {}

    @Transactional(readOnly = true)
    public FileResult file(UserPrincipal u, Long photoId) {
        Photo p = photos.findById(photoId).orElseThrow(() -> ApiException.notFound("Photo"));
        if (!canSee(u, p)) throw ApiException.notFound("Photo"); // don't reveal existence
        return new FileResult(storage.load(p.getStorageKey()), p.getContentType());
    }

    @Transactional
    public PhotoDto update(UserPrincipal u, Long photoId, PhotoUpdate in) {
        Photo p = photos.findById(photoId).orElseThrow(() -> ApiException.notFound("Photo"));
        if (!u.id().equals(p.getUploaderId())) throw ApiException.forbidden("Only the uploader can change who sees this photo");
        if (in.caption() != null) p.setCaption(in.caption());
        if (in.visibility() != null) p.setVisibility(in.visibility());
        if (in.allowedPersonIds() != null) p.setAllowedPersonIds(sanitizeAllowed(u, in.allowedPersonIds()));
        return toDto(u, photos.save(p));
    }

    @Transactional
    public void delete(UserPrincipal u, Long photoId) {
        Photo p = photos.findById(photoId).orElseThrow(() -> ApiException.notFound("Photo"));
        if (!u.id().equals(p.getUploaderId()) && !u.isAdmin())
            throw ApiException.forbidden("Only the uploader or an admin can delete this photo");
        photos.delete(p);
        deleteAfterCommit(p.getStorageKey());
        audit.log(u.id(), "PHOTO_DELETE", "PHOTO", photoId, null);
    }

    @Transactional
    public void deleteAllForPerson(Long personId) {
        for (Photo p : photos.findByPersonIdOrderByCreatedAtDesc(personId)) {
            deleteAfterCommit(p.getStorageKey());
            photos.delete(p);
        }
        persons.findById(personId).ifPresent(p -> deleteAfterCommit(p.getAvatarKey()));
    }
}
