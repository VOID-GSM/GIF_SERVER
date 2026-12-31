package com.example.gifserverv2.domain.retrospective.service;

import com.example.gifserverv2.domain.retrospective.exception.RetrospectiveException;
import com.example.gifserverv2.global.file.FileStorageService;
import com.example.gifserverv2.global.file.ImageFileExtensions;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
@RequiredArgsConstructor
public class RetrospectiveImageService {

    private static final String DIRECTORY = "retrospective";

    private final FileStorageService fileStorageService;

    public String upload(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw RetrospectiveException.emptyImage();
        }

        String fileName = file.getOriginalFilename();
        if (fileName == null || !fileName.contains(".")) {
            throw RetrospectiveException.imageExtensionMissing();
        }
        if (!ImageFileExtensions.isImage(fileName)) {
            throw RetrospectiveException.invalidImageType();
        }

        return fileStorageService.save(file, DIRECTORY);
    }
}
