package seekfactory.axoraa.controller;

import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import seekfactory.axoraa.services.services.MediaStorageService;

import java.net.URI;
import java.util.Optional;

/** Serves a private file (after the caller's access check): a short-lived signed link, or the bytes. */
final class PrivateFiles {
    private PrivateFiles() {}

    static ResponseEntity<Resource> serve(MediaStorageService storage, String namespace, String key, Resource file) {
        Optional<String> signed = storage.privateUrl(namespace, key);
        if (signed.isPresent()) {
            return ResponseEntity.status(HttpStatus.FOUND)
                    .location(URI.create(signed.get()))
                    .cacheControl(CacheControl.noStore())
                    .build();
        }
        String contentType = storage.contentTypeOf(key);
        ResponseEntity.BodyBuilder response = ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(contentType))
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline")
                .header("X-Content-Type-Options", "nosniff");
        if (!"application/pdf".equals(contentType)) {
            response.header("Content-Security-Policy", "sandbox; default-src 'none'; img-src 'self'; style-src 'unsafe-inline'");
        }
        return response.body(file);
    }
}
