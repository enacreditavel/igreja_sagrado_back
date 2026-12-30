package com.enalab.igreja.calendar.infrastructure.repository;

import com.enalab.igreja.calendar.domain.communication.CalendarCommunications;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.nio.ByteBuffer;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.*;

@Repository
@RequiredArgsConstructor
class CalendarCommunicationsImpl implements CalendarCommunications {
    private final JdbcTemplate jdbc;

    @Override
    public void notify(UUID event, Collection<UUID> recipients, String type, String key, UUID actor, String actorName) {
        Timestamp now = Timestamp.from(Instant.now());
        byte[] eventId = bytes(event);
        byte[] actorId = bytes(actor);
        var batch = new HashSet<>(recipients).stream().map(person -> {
            byte[] recipientId = bytes(person);
            return new Object[]{bytes(UUID.randomUUID()), eventId, recipientId, type, key, actorId, now,
                    eventId, recipientId, type, key};
        }).toList();
        if (batch.isEmpty()) return;
        jdbc.batchUpdate("""
                INSERT INTO calendar_notices (id,event_id,recipient_id,notice_type,detail_key,actor_id,created_at)
                SELECT ?,?,?,?,?,?,? WHERE NOT EXISTS (
                SELECT 1 FROM calendar_notices WHERE event_id=? AND recipient_id=? AND notice_type=? AND detail_key=?)
                """, batch);
    }

    @Override
    public void audit(UUID event, UUID actor, String actorName, String action, String changes) {
        jdbc.update("""
                INSERT INTO calendar_history (id,event_id,actor_id,action,changes,created_at) VALUES (?,?,?,?,?,?)
                """, bytes(UUID.randomUUID()), bytes(event), bytes(actor), action, changes, Timestamp.from(Instant.now()));
    }

    @Override
    public List<Notice> notifications(UUID actor) {
        return jdbc.query("""
                SELECT id,event_id,notice_type,actor_id,created_at FROM calendar_notices
                WHERE recipient_id=? ORDER BY created_at DESC,id
                """, (row, idx) -> new Notice(uuid(row.getBytes("id")), uuid(row.getBytes("event_id")),
                row.getString("notice_type"), uuid(row.getBytes("actor_id")), null, row.getTimestamp("created_at").toInstant()),
                bytes(actor));
    }

    @Override
    public Map<UUID, Instant> readTimes(UUID actor) {
        return jdbc.query("SELECT notice_id, read_at FROM notification_reads WHERE user_id = ?", rows -> {
            Map<UUID, Instant> readTimes = new HashMap<>();
            while (rows.next()) {
                readTimes.put(uuid(rows.getBytes("notice_id")), rows.getTimestamp("read_at").toInstant());
            }
            return readTimes;
        }, bytes(actor));
    }

    @Override
    public void markRead(UUID actor, UUID notice) {
        jdbc.update("""
                INSERT INTO notification_reads (user_id, notice_id, read_at)
                VALUES (?, ?, ?) ON DUPLICATE KEY UPDATE read_at = read_at
                """, bytes(actor), bytes(notice), Timestamp.from(Instant.now()));
    }

    @Override
    public List<History> history(UUID event) {
        return jdbc.query("""
                SELECT id,actor_id,action,changes,created_at FROM calendar_history
                WHERE event_id=? ORDER BY created_at DESC,id
                """, (row, idx) -> new History(uuid(row.getBytes("id")), uuid(row.getBytes("actor_id")), null,
                row.getString("action"), row.getString("changes"), row.getTimestamp("created_at").toInstant()), bytes(event));
    }

    private static byte[] bytes(UUID id) {
        return id == null ? null : ByteBuffer.allocate(16).putLong(id.getMostSignificantBits()).putLong(id.getLeastSignificantBits()).array();
    }
    private static UUID uuid(byte[] data) {
        if (data == null) return null;
        ByteBuffer buffer = ByteBuffer.wrap(data);
        return new UUID(buffer.getLong(), buffer.getLong());
    }
}
