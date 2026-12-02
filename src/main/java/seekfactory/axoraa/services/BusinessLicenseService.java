package seekfactory.axoraa.services;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import seekfactory.axoraa.entity.Manufacturer;
import seekfactory.axoraa.exceptions.BadRequestException;
import seekfactory.axoraa.exceptions.ResourceNotFoundException;
import seekfactory.axoraa.repository.ManufacturerRepository;
import seekfactory.axoraa.services.services.MediaStorageService;

import java.time.Instant;
import java.util.Locale;
import java.util.Set;

/**
 * The business licence a factory uploads with its verification form. Kept in private storage (like
 * chat attachments): never on a public link, only the factory itself and admins can open it.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BusinessLicenseService {

    /** Photos or scans, or a PDF. */
    static final Set<String> ALLOWED = Set.of("pdf", "png", "jpg", "jpeg", "webp");

    private final ManufacturerRepository manufacturerRepository;
    private final MediaStorageService storage;

    /** Private storage folder for one factory's verification documents. */
    public static String namespace(String manufacturerId) {
        return "license-" + manufacturerId.replaceAll("[^A-Za-z0-9-]", "");
    }

    /** A stored licence: where it is and what to call it. */
    public record License(String namespace, String key, String name, Resource file) {}

    @Transactional
    public Manufacturer upload(String userId, MultipartFile file) {
        Manufacturer manufacturer = manufacturerRepository.findByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Manufacturer", "userId", userId));
        if (file == null || file.isEmpty()) throw new BadRequestException("Choose your business licence file");
        String original = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
        String extension = original.contains(".") ? original.substring(original.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT) : "";
        if (!ALLOWED.contains(extension)) {
            throw new BadRequestException("Upload the business licence as a PDF, JPG, PNG or WebP file");
        }
        String key = storage.storePrivate(namespace(manufacturer.getId()), file);
        manufacturer.setBusinessLicenseKey(key);
        manufacturer.setBusinessLicenseName(cleanName(original, key));
        manufacturer.setBusinessLicenseUploadedAt(Instant.now());
        log.info("Factory {} uploaded a business licence", manufacturer.getId());
        return manufacturerRepository.save(manufacturer);
    }

    /** The factory's own licence. */
    @Transactional(readOnly = true)
    public License forOwner(String userId) {
        Manufacturer manufacturer = manufacturerRepository.findByUserId(userId)
                .orElseThrow(() -> new ResourceNotFoundException("Manufacturer", "userId", userId));
        return load(manufacturer);
    }

    /** Any factory's licence, for an admin reviewing it (the controller restricts this to admins). */
    @Transactional(readOnly = true)
    public License forAdmin(String manufacturerId) {
        Manufacturer manufacturer = manufacturerRepository.findById(manufacturerId)
                .orElseThrow(() -> new ResourceNotFoundException("Manufacturer", "id", manufacturerId));
        return load(manufacturer);
    }

    private License load(Manufacturer manufacturer) {
        String key = manufacturer.getBusinessLicenseKey();
        if (key == null) throw new ResourceNotFoundException("Business licence", "manufacturer", manufacturer.getId());
        String ns = namespace(manufacturer.getId());
        return new License(ns, key, manufacturer.getBusinessLicenseName(), storage.loadPrivate(ns, key));
    }

    private static String cleanName(String original, String key) {
        String name = original.replaceAll("[\\\\/\\r\\n]", "_").trim();
        if (name.isEmpty()) return key;
        return name.length() > 255 ? name.substring(name.length() - 255) : name;
    }
}
