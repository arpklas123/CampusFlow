package campusflow.notification;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;

/** 동일 PC 사용자에서 한 알림 관리자만 설정을 쓰고 발송하도록 잠근다. */
public final class NotificationSettingsStore implements AutoCloseable {
    private final Path file;
    private final FileChannel channel;
    private final FileLock lock;

    public NotificationSettingsStore(Path file) throws IOException {
        this.file = file.toAbsolutePath();
        Files.createDirectories(this.file.getParent());
        channel = FileChannel.open(this.file.resolveSibling(this.file.getFileName() + ".lock"),
                StandardOpenOption.CREATE, StandardOpenOption.WRITE);
        FileLock acquired = null;
        try { acquired = channel.tryLock(); }
        catch (OverlappingFileLockException busy) { /* 같은 JVM의 다른 창도 중복 발송하지 않는다. */ }
        catch (IOException failure) { channel.close(); throw failure; }
        if (acquired == null) {
            channel.close();
            throw new IOException("다른 CampusFlow 창에서 알림을 사용 중입니다. 해당 창을 종료한 뒤 다시 열어 주세요.");
        }
        lock = acquired;
    }

    public List<NotificationRule> load() throws IOException {
        List<NotificationRule> rules = new ArrayList<NotificationRule>();
        if (!Files.exists(file)) return rules;
        Properties values = new Properties();
        try (InputStream input = Files.newInputStream(file)) { values.load(input); }
        catch (IllegalArgumentException invalid) { throw new IOException("알림 설정 파일을 읽을 수 없습니다: " + file, invalid); }
        try {
            if (!"1".equals(values.getProperty("version"))) throw new IllegalArgumentException("지원하지 않는 버전");
            int count = Integer.parseInt(values.getProperty("count"));
            if (count < 0 || count > 200) throw new IllegalArgumentException("등록 개수 오류");
            Set<String> keys = new HashSet<String>();
            for (int i = 0; i < count; i++) {
                String prefix = "rule." + i + ".";
                NotificationRule rule = new NotificationRule(values.getProperty(prefix + "building"),
                        values.getProperty(prefix + "floor"), bool(values, prefix + "enabled"), bool(values, prefix + "completed"));
                if (!keys.add(rule.key())) throw new IllegalArgumentException("중복 대상");
                rules.add(rule);
            }
        } catch (RuntimeException invalid) {
            throw new IOException("알림 설정 형식이 올바르지 않습니다. 원본 파일을 보존했습니다: " + file, invalid);
        }
        return rules;
    }
    private boolean bool(Properties values, String key) {
        String value = values.getProperty(key);
        if (!"true".equals(value) && !"false".equals(value)) throw new IllegalArgumentException("상태 값 오류");
        return Boolean.parseBoolean(value);
    }
    public void save(List<NotificationRule> rules) throws IOException {
        if (!lock.isValid()) throw new IOException("알림 설정 잠금이 해제되었습니다.");
        Properties values = new Properties();
        values.setProperty("version", "1");
        values.setProperty("count", Integer.toString(rules.size()));
        for (int i = 0; i < rules.size(); i++) {
            NotificationRule rule = rules.get(i);
            String prefix = "rule." + i + ".";
            values.setProperty(prefix + "building", rule.getBuildingId());
            values.setProperty(prefix + "floor", rule.getFloorId());
            values.setProperty(prefix + "enabled", Boolean.toString(rule.isEnabled()));
            values.setProperty(prefix + "completed", Boolean.toString(rule.isCompleted()));
        }
        Path temporary = Files.createTempFile(file.getParent(), "notifications-", ".tmp");
        try {
            try (OutputStream output = Files.newOutputStream(temporary)) { values.store(output, "CampusFlow notifications v1"); }
            try { Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
            catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally { Files.deleteIfExists(temporary); }
    }
    @Override
    public void close() throws IOException {
        try { lock.release(); } finally { channel.close(); }
    }
}
