package cn.adlab.platform;

import static cn.adlab.platform.PartnerContracts.*;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
class MemberDao {
  record Account(String username, String passwordHash, String role, String memberId) {}

  private final JdbcClient db;

  MemberDao(JdbcClient db) {
    this.db = db;
  }

  void ping() {
    db.sql("SELECT 1").query(Integer.class).single();
  }

  Optional<Member> byToken(String tokenHash) {
    return db.sql("SELECT id,name,kind,enabled FROM member WHERE token_hash=:hash")
        .param("hash", tokenHash)
        .query(Member.class)
        .optional();
  }

  Optional<Member> byId(String id) {
    return db.sql("SELECT id,name,kind,enabled FROM member WHERE id=:id")
        .param("id", id)
        .query(Member.class)
        .optional();
  }

  List<Member> list() {
    return db.sql("SELECT id,name,kind,enabled FROM member ORDER BY id").query(Member.class).list();
  }

  void add(String id, String name, String kind, String tokenHash, boolean bootstrap) {
    db.sql(
            "INSERT INTO member(id,name,kind,token_hash) VALUES (:id,:name,:kind,:hash) "
                + (bootstrap ? "ON CONFLICT(id) DO UPDATE SET token_hash=EXCLUDED.token_hash" : ""))
        .param("id", id)
        .param("name", name)
        .param("kind", kind)
        .param("hash", tokenHash)
        .update();
  }

  boolean setEnabled(String id, boolean enabled) {
    return db.sql("UPDATE member SET enabled=:enabled WHERE id=:id")
            .param("id", id)
            .param("enabled", enabled)
            .update()
        == 1;
  }

  Optional<Account> account(String user) {
    return db.sql("SELECT username,password_hash,role,member_id FROM account WHERE username=:user")
        .param("user", user)
        .query(Account.class)
        .optional();
  }

  void addAccount(String user, String hash, String role, String member, boolean bootstrap) {
    db.sql(
            "INSERT INTO account(username,password_hash,role,member_id) VALUES"
                + " (:user,:hash,:role,:member) "
                + (bootstrap
                    ? "ON CONFLICT(username) DO UPDATE SET password_hash=EXCLUDED.password_hash"
                          + " WHERE account.role=EXCLUDED.role AND account.member_id IS NOT"
                          + " DISTINCT FROM EXCLUDED.member_id"
                    : ""))
        .param("user", user)
        .param("hash", hash)
        .param("role", role)
        .param("member", member)
        .update();
  }

  void addSlot(String id, String member, String name, String type, boolean bootstrap) {
    db.sql(
            "INSERT INTO slot(id,member_id,name,creative_type) VALUES (:id,:member,:name,:type) "
                + (bootstrap ? "ON CONFLICT(id) DO NOTHING" : ""))
        .param("id", id)
        .param("member", member)
        .param("name", name)
        .param("type", type)
        .update();
  }

  Optional<Slot> slot(String member, String id) {
    return db.sql(
            "SELECT id,member_id,name,creative_type,enabled FROM slot WHERE id=:id AND"
                + " member_id=:member")
        .param("id", id)
        .param("member", member)
        .query(Slot.class)
        .optional();
  }

  List<Map<String, Object>> previewSlots() {
    return db.sql("""
        SELECT s.id,s.name,s.creative_type,m.name AS media_name
        FROM slot s JOIN member m ON m.id=s.member_id ORDER BY m.name,s.name,s.id
        """).query().listOfRows();
  }

  Optional<Slot> previewSlot(String id) {
    return db.sql("""
        SELECT s.id,s.member_id,s.name,s.creative_type,s.enabled AND m.enabled AS enabled
        FROM slot s JOIN member m ON m.id=s.member_id WHERE s.id=:id
        """).param("id", id).query(Slot.class).optional();
  }

  boolean setSlot(String id, String member, boolean enabled) {
    return db.sql("UPDATE slot SET enabled=:enabled WHERE id=:id AND member_id=:member")
            .param("id", id)
            .param("member", member)
            .param("enabled", enabled)
            .update()
        == 1;
  }

  boolean hasTopic(String id) {
    return db.sql("SELECT EXISTS(SELECT 1 FROM topic WHERE id=:id)")
        .param("id", id)
        .query(Boolean.class)
        .single();
  }

  List<Map<String, Object>> topics() {
    return db.sql("SELECT id,name FROM topic ORDER BY id").query().listOfRows();
  }

  void addTopic(String id, String name) {
    db.sql("INSERT INTO topic(id,name) VALUES (:id,:name)")
        .param("id", id)
        .param("name", name)
        .update();
  }
}
