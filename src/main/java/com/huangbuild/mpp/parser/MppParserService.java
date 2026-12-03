package com.huangbuild.mpp.parser;

import com.huangbuild.mpp.model.ParseResult;
import org.mpxj.MPXJException;
import org.mpxj.ProjectFile;
import org.mpxj.mpp.MPPReader;
import org.mpxj.reader.UniversalProjectReader;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Reads Microsoft Project files from disk via MPXJ and delegates extraction to {@link ProjectDataExtractor}.
 * Handles missing files, empty files, password-protected MPP files, corrupt files, and unsupported formats cleanly.
 */
public final class MppParserService {

    private static final byte[] OLE2_MAGIC = new byte[]{
            (byte) 0xD0, (byte) 0xCF, (byte) 0x11, (byte) 0xE0,
            (byte) 0xA1, (byte) 0xB1, (byte) 0x1A, (byte) 0xE1
    };

    private final ProjectDataExtractor extractor;

    public MppParserService() {
        this(new ProjectDataExtractor());
    }

    public MppParserService(ProjectDataExtractor extractor) {
        this.extractor = extractor;
    }

    public ParseResult parseFile(Path inputFile) {
        return parseFile(inputFile, null, true, false, null);
    }

    public ParseResult parseFile(Path inputFile, String password) {
        return parseFile(inputFile, password, true, false, null);
    }

    public ParseResult parseFile(
            Path inputFile,
            String password,
            boolean includeTimephased,
            boolean strictMppOnly,
            String displaySourceName
    ) {
        List<String> warnings = new ArrayList<>();
        List<String> errors = new ArrayList<>();

        String normalizedPath = inputFile != null ? inputFile.toAbsolutePath().normalize().toString() : null;
        String sourceLabel = (displaySourceName != null && !displaySourceName.isBlank())
                ? displaySourceName
                : normalizedPath;

        if (inputFile == null) {
            errors.add("Duong dan file dau vao bi trong (null).");
            return errorResult(sourceLabel, warnings, errors);
        }

        if (!Files.exists(inputFile)) {
            errors.add("Khong tim thay file dau vao: " + sourceLabel);
            return errorResult(sourceLabel, warnings, errors);
        }

        if (Files.isDirectory(inputFile)) {
            errors.add("Duong dan dau vao la thu muc, khong phai file: " + sourceLabel);
            return errorResult(sourceLabel, warnings, errors);
        }

        if (!Files.isReadable(inputFile)) {
            errors.add("Khong co quyen doc file dau vao: " + sourceLabel);
            return errorResult(sourceLabel, warnings, errors);
        }

        try {
            if (Files.size(inputFile) == 0L) {
                errors.add("File dau vao rong (0 byte): " + sourceLabel);
                return errorResult(sourceLabel, warnings, errors);
            }
        } catch (IOException ex) {
            errors.add("Khong the kiem tra kich thuoc file: " + ex.getMessage());
            return errorResult(sourceLabel, warnings, errors);
        }

        String fileNameLower = inputFile.getFileName().toString().toLowerCase(Locale.ROOT);
        boolean isMppExtension = fileNameLower.endsWith(".mpp");

        if (strictMppOnly) {
            try {
                if (!hasOle2MagicHeader(inputFile)) {
                    errors.add("File khong phai dinh dang nhị phan .MPP hop le (sai chu ky OLE2): " + sourceLabel);
                    return errorResult(sourceLabel, warnings, errors);
                }
            } catch (IOException ex) {
                errors.add("Khong the doc phan dau file de kiem tra chu ky OLE2: " + ex.getMessage());
                return errorResult(sourceLabel, warnings, errors);
            }
        }

        try {
            ProjectFile projectFile;
            if (isMppExtension || strictMppOnly) {
                projectFile = readWithMppReader(inputFile, password);
            } else {
                warnings.add("File khong co duoi .mpp (" + inputFile.getFileName()
                        + "). Dang thu doc bang UniversalProjectReader cua MPXJ.");
                projectFile = readWithUniversalReader(inputFile);
            }

            if (projectFile == null) {
                errors.add("Dinh dang file khong duoc MPXJ ho tro hoac khong the nhan dien: " + sourceLabel);
                return errorResult(sourceLabel, warnings, errors);
            }

            return extractor.extract(projectFile, sourceLabel, warnings, includeTimephased);
        } catch (MPXJException ex) {
            String message = ex.getMessage() != null ? ex.getMessage() : "Loi doc file MPXJ";
            if (isPasswordError(message)) {
                errors.add("File MPP duoc bao ve bang mat khau hoac mat khau khong dung. "
                        + "Vui long cung cap tham so --password <mat_khau>. Chi tiet: " + message);
            } else {
                errors.add("File khong hop le, bi hong hoac phien ban MPP khong duoc ho tro: " + message);
            }
            return errorResult(sourceLabel, warnings, errors);
        } catch (Exception ex) {
            errors.add("Loi khong mong muon khi doc file (" + ex.getClass().getSimpleName() + "): "
                    + ex.getMessage());
            return errorResult(sourceLabel, warnings, errors);
        }
    }

    public static boolean hasOle2MagicHeader(Path inputFile) throws IOException {
        byte[] header = new byte[OLE2_MAGIC.length];
        try (InputStream is = Files.newInputStream(inputFile)) {
            int totalRead = 0;
            while (totalRead < header.length) {
                int read = is.read(header, totalRead, header.length - totalRead);
                if (read < 0) {
                    return false;
                }
                totalRead += read;
            }
        }
        for (int i = 0; i < OLE2_MAGIC.length; i++) {
            if (header[i] != OLE2_MAGIC[i]) {
                return false;
            }
        }
        return true;
    }

    private ProjectFile readWithMppReader(Path inputFile, String password) throws MPXJException, IOException {
        MPPReader reader = new MPPReader();
        reader.setReadPresentationData(false);
        if (password != null && !password.isEmpty()) {
            reader.setReadPassword(password);
        }
        try (InputStream is = new BufferedInputStream(Files.newInputStream(inputFile))) {
            return reader.read(is);
        }
    }

    private ProjectFile readWithUniversalReader(Path inputFile) throws MPXJException, IOException {
        UniversalProjectReader reader = new UniversalProjectReader();
        try (InputStream is = new BufferedInputStream(Files.newInputStream(inputFile))) {
            return reader.read(is);
        }
    }

    private static boolean isPasswordError(String message) {
        String lower = message.toLowerCase(Locale.ROOT);
        return lower.contains("password");
    }

    private static ParseResult errorResult(String sourceFile, List<String> warnings, List<String> errors) {
        return new ParseResult(
                ProjectDataExtractor.buildMetadata(sourceFile),
                null,
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                warnings,
                errors
        );
    }
}
