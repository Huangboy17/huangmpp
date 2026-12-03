package com.huangbuild.mpp;

import com.huangbuild.mpp.io.JsonOutputWriter;
import com.huangbuild.mpp.io.WindowsPathResolver;
import com.huangbuild.mpp.model.ParseResult;
import com.huangbuild.mpp.parser.MppParserService;
import com.huangbuild.mpp.parser.ProjectDataExtractor;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;

/**
 * CLI entry point for HuangMPPParser.
 *
 * Usage:
 *   java -jar HuangMPPParser.jar "D:\DuLieu\TienDo.mpp"
 *   java -jar HuangMPPParser.jar "D:\DuLieu\TienDo.mpp" --output "D:\Output" --password "secret"
 */
public final class HuangMPPParserApp {

    public static final int EXIT_OK = 0;
    public static final int EXIT_INVALID_ARGS = 1;
    public static final int EXIT_PARSE_ERROR = 2;
    public static final int EXIT_IO_ERROR = 3;

    private final MppParserService parserService;
    private final JsonOutputWriter outputWriter;
    private final PrintStream out;
    private final PrintStream err;

    public HuangMPPParserApp() {
        this(
                new MppParserService(),
                new JsonOutputWriter(),
                new PrintStream(System.out, true, StandardCharsets.UTF_8),
                new PrintStream(System.err, true, StandardCharsets.UTF_8)
        );
    }

    public HuangMPPParserApp(
            MppParserService parserService,
            JsonOutputWriter outputWriter,
            PrintStream out,
            PrintStream err
    ) {
        this.parserService = parserService;
        this.outputWriter = outputWriter;
        this.out = out;
        this.err = err;
    }

    public static void main(String[] args) {
        HuangMPPParserApp app = new HuangMPPParserApp();
        int exitCode = app.run(args);
        if (exitCode != EXIT_OK) {
            System.exit(exitCode);
        }
    }

    public int run(String[] args) {
        if (args == null || args.length == 0) {
            printUsage(err);
            return EXIT_INVALID_ARGS;
        }

        String inputPathArg = null;
        String outputDirArg = "output";
        String password = null;
        String displayName = null;
        boolean stdoutMode = false;
        boolean includeTimephased = true;
        boolean strictMppOnly = false;

        for (int i = 0; i < args.length; i++) {
            String arg = args[i];
            if ("-h".equals(arg) || "--help".equals(arg)) {
                printUsage(out);
                return EXIT_OK;
            } else if ("-o".equals(arg) || "--output".equals(arg)) {
                if (i + 1 >= args.length) {
                    err.println("[LOI] Thieu gia tri cho tham so " + arg);
                    printUsage(err);
                    return EXIT_INVALID_ARGS;
                }
                outputDirArg = args[++i];
            } else if ("-p".equals(arg) || "--password".equals(arg)) {
                if (i + 1 >= args.length) {
                    err.println("[LOI] Thieu gia tri cho tham so " + arg);
                    printUsage(err);
                    return EXIT_INVALID_ARGS;
                }
                password = args[++i];
            } else if ("--password-env".equals(arg)) {
                if (i + 1 >= args.length) {
                    err.println("[LOI] Thieu ten bien moi truong cho tham so " + arg);
                    printUsage(err);
                    return EXIT_INVALID_ARGS;
                }
                password = System.getenv(args[++i]);
            } else if ("--display-name".equals(arg)) {
                if (i + 1 >= args.length) {
                    err.println("[LOI] Thieu gia tri cho tham so " + arg);
                    printUsage(err);
                    return EXIT_INVALID_ARGS;
                }
                displayName = args[++i];
            } else if ("--stdout".equals(arg)) {
                stdoutMode = true;
            } else if ("--no-timephased".equals(arg)) {
                includeTimephased = false;
            } else if ("--strict-mpp".equals(arg)) {
                strictMppOnly = true;
            } else if ("--input-env".equals(arg)) {
                if (i + 1 >= args.length) {
                    err.println("[LOI] Thieu ten bien moi truong cho tham so " + arg);
                    printUsage(err);
                    return EXIT_INVALID_ARGS;
                }
                String envName = args[++i];
                inputPathArg = System.getenv(envName);
                if (inputPathArg == null || inputPathArg.isBlank()) {
                    err.println("[LOI] Bien moi truong '" + envName + "' khong ton tai hoac rong.");
                    return EXIT_INVALID_ARGS;
                }
            } else if (arg.startsWith("-")) {
                err.println("[LOI] Tham so khong hop le: " + arg);
                printUsage(err);
                return EXIT_INVALID_ARGS;
            } else if (inputPathArg == null) {
                inputPathArg = arg;
            } else {
                err.println("[LOI] Chi ho tro 1 file dau vao moi lan chay. Tham so du thua: " + arg);
                printUsage(err);
                return EXIT_INVALID_ARGS;
            }
        }

        if (inputPathArg == null || inputPathArg.isBlank()) {
            err.println("[LOI] Vui long cung cap duong dan file .mpp dau vao.");
            printUsage(err);
            return EXIT_INVALID_ARGS;
        }

        Path inputFile;
        Path outputDir;
        try {
            inputFile = WindowsPathResolver.resolveExistingInputPath(inputPathArg);
        } catch (InvalidPathException ex) {
            err.println("[LOI] Duong dan file dau vao khong hop le: " + ex.getMessage());
            err.println("  Goi y: Tren Windows voi ten file tieng Viet co dau, ban co the dung bien moi truong "
                    + "(--input-env MPP_PATH) hoac bat UTF-8 toan he thong.");
            return EXIT_INVALID_ARGS;
        }

        try {
            outputDir = WindowsPathResolver.resolveOutputDirectory(outputDirArg);
        } catch (InvalidPathException ex) {
            err.println("[LOI] Duong dan thu muc dau ra khong hop le: " + ex.getMessage());
            return EXIT_INVALID_ARGS;
        }

        if (!stdoutMode) {
            out.println("HuangMPPParser v" + ProjectDataExtractor.PARSER_VERSION
                    + " (MPXJ " + ProjectDataExtractor.resolveMpxjVersion() + ")");
            out.println("Dang doc file: " + inputFile.toAbsolutePath().normalize());
        }

        ParseResult result = parserService.parseFile(
                inputFile, password, includeTimephased, strictMppOnly, displayName);

        if (!result.errors().isEmpty()) {
            if (stdoutMode) {
                try {
                    out.println(outputWriter.toCompactJson(result));
                } catch (IOException ex) {
                    err.println("[LOI] Khong the xuat JSON loi: " + ex.getMessage());
                }
            } else {
                err.println("[LOI] Khong the doc hoac trich xuat file MPP:");
                for (String error : result.errors()) {
                    err.println("  - " + error);
                }
            }
            return EXIT_PARSE_ERROR;
        }

        if (stdoutMode) {
            try {
                out.println(outputWriter.toCompactJson(result));
                return EXIT_OK;
            } catch (IOException ex) {
                err.println("[LOI] Khong the xuat JSON ra stdout: " + ex.getMessage());
                return EXIT_IO_ERROR;
            }
        }

        try {
            Path outputFile = outputWriter.writeToOutputDirectory(result, inputFile, outputDir);
            out.println("Doc file thanh cong!");
            out.println("  - Du an           : " + (result.project() != null && result.project().name() != null
                    ? result.project().name() : "(khong co ten)"));
            out.println("  - Cong viec (WBS) : " + result.tasks().size());
            out.println("  - Quan he         : " + result.relations().size());
            out.println("  - Nguon luc       : " + result.resources().size());
            out.println("  - Phan bo         : " + result.assignments().size());
            out.println("  - Timephased      : " + result.timephasedData().size());
            if (!result.warnings().isEmpty()) {
                out.println("  - Canh bao        : " + result.warnings().size());
                for (String warning : result.warnings()) {
                    out.println("      * " + warning);
                }
            }
            out.println("Da xuat JSON tai: " + outputFile.toAbsolutePath().normalize());
            return EXIT_OK;
        } catch (IOException ex) {
            err.println("[LOI] Khong the ghi file JSON dau ra: " + ex.getMessage());
            return EXIT_IO_ERROR;
        }
    }

    private static void printUsage(PrintStream stream) {
        stream.println("Su dung:");
        stream.println("  java -jar HuangMPPParser.jar \"D:\\DuLieu\\TienDo.mpp\"");
        stream.println();
        stream.println("Tuy chon:");
        stream.println("  -o, --output <dir>     Thu muc luu file JSON dau ra (mac dinh: ./output)");
        stream.println("  -p, --password <pwd>   Mat khau cho file MPP co bao ve (neu co)");
        stream.println("  --input-env <VAR>      Doc duong dan file tu bien moi truong (ho tro day du Unicode tren Windows)");
        stream.println("  -h, --help             Hien thi huong dan su dung");
    }
}
