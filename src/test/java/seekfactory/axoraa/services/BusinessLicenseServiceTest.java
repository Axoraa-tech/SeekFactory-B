package seekfactory.axoraa.services;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mock.web.MockMultipartFile;
import seekfactory.axoraa.entity.Manufacturer;
import seekfactory.axoraa.exceptions.BadRequestException;
import seekfactory.axoraa.exceptions.ResourceNotFoundException;
import seekfactory.axoraa.repository.ManufacturerRepository;
import seekfactory.axoraa.services.services.MediaStorageService;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class BusinessLicenseServiceTest {
    private static final String KEY = "11111111-2222-3333-4444-555555555555.pdf";
    private ManufacturerRepository manufacturers;
    private MediaStorageService storage;
    private BusinessLicenseService service;
    private Manufacturer factory;

    @BeforeEach
    void setUp() {
        manufacturers = mock(ManufacturerRepository.class);
        storage = mock(MediaStorageService.class);
        service = new BusinessLicenseService(manufacturers, storage);
        factory = Manufacturer.builder().name("Laser Works").build();
        factory.setId("a614e068-d83a-470c-b199-8b3da05d7ab1");
        when(manufacturers.findByUserId("u1")).thenReturn(Optional.of(factory));
        when(manufacturers.findById(factory.getId())).thenReturn(Optional.of(factory));
        when(manufacturers.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void storesTheLicencePrivatelyPerFactory() {
        when(storage.storePrivate(eq("license-a614e068-d83a-470c-b199-8b3da05d7ab1"), any())).thenReturn(KEY);
        service.upload("u1", new MockMultipartFile("file", "营业执照 licence.pdf", "application/pdf", "%PDF-1.4".getBytes()));
        assertThat(factory.getBusinessLicenseKey()).isEqualTo(KEY);
        assertThat(factory.getBusinessLicenseName()).isEqualTo("营业执照 licence.pdf");
        assertThat(factory.getBusinessLicenseUploadedAt()).isNotNull();
        verify(storage, never()).store(any(), any());   // never public storage
    }

    @Test
    void refusesOtherFileTypes() {
        assertThatThrownBy(() -> service.upload("u1", new MockMultipartFile("file", "licence.zip", "application/zip", new byte[]{1})))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> service.upload("u1", new MockMultipartFile("file", "licence.pdf", "application/pdf", new byte[0])))
                .isInstanceOf(BadRequestException.class);
        verify(storage, never()).storePrivate(any(), any());
    }

    @Test
    void ownerAndAdminOpenTheSameFile() {
        factory.setBusinessLicenseKey(KEY);
        factory.setBusinessLicenseName("licence.pdf");
        when(storage.loadPrivate("license-" + factory.getId(), KEY)).thenReturn(new ByteArrayResource(new byte[]{1}));
        assertThat(service.forOwner("u1").key()).isEqualTo(KEY);
        assertThat(service.forAdmin(factory.getId()).name()).isEqualTo("licence.pdf");
    }

    @Test
    void noLicenceYetIsNotFound() {
        assertThatThrownBy(() -> service.forAdmin(factory.getId())).isInstanceOf(ResourceNotFoundException.class);
    }
}
