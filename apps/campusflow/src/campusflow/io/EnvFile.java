package campusflow.io;

import java.nio.file.Path;

/** 복제본에서도 기존 로컬 설정 파일을 명시적으로 재사용할 수 있다. */
public final class EnvFile {
    private EnvFile() {}

    public static Path resolve(Path repositoryRoot) {
        String configured = System.getenv("CAMPUSFLOW_ENV_FILE");
        return configured == null || configured.isBlank() ? repositoryRoot.resolve(".env") : Path.of(configured);
    }
}
