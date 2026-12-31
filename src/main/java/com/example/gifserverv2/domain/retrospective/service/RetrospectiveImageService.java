package com.example.gifserverv2.domain.retrospective.service;

import com.example.gifserverv2.domain.retrospective.exception.RetrospectiveException;
import com.example.gifserverv2.global.file.FileStorageService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.util.Locale;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class RetrospectiveImageService {

    private static final String DIRECTORY = "retrospective";
    private static final Set<String> IMAGE_EXTENSIONS = Set.of("png", "jpg", "jpeg", "gif", "webp");

    private final FileStorageService fileStorageService;

    public String upload(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw RetrospectiveException.emptyImage();
        }

        String originalFileName = file.getOriginalFilename();
        String fileName = originalFileName == null
                ? null
                : StringUtils.getFilename(StringUtils.cleanPath(originalFileName));
        if (fileName == null || !fileName.contains(".")) {
            throw RetrospectiveException.imageExtensionMissing();
        }

        String extension = fileName.substring(fileName.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        if (!IMAGE_EXTENSIONS.contains(extension)) {
            throw RetrospectiveException.invalidImageType();
        }

        return fileStorageService.save(file, DIRECTORY);
    }
}
