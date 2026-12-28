package org.mwolff.manban.kanbancompat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.mwolff.manban.AbstractIntegrationTest;
import org.mwolff.manban.TestAnmeldung;
import org.mwolff.manban.auth.domain.PlatformRole;
import org.mwolff.manban.project.application.ProjectMembershipRepository;
import org.mwolff.manban.project.domain.ProjectMembership;
import org.mwolff.manban.project.domain.ProjectRole;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Die Antwort auf einen neuen Kommentar nennt seine Kennung (Issue #2503), auch bei einer
 * Wiederholung mit demselben {@code Idempotency-Key}. Das Anlegen selbst und das Rennen zweier
 * Wiederholungen prüft {@link KanbanCompatIdempotencyIT}.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
class KanbanCompatCommentIdIT extends AbstractIntegrationTest {

  private static final String HEADER = "Idempotency-Key";

  @Autowired private MockMvc mvc;
  @Autowired private TestAnmeldung anmeldung;
  @Autowired private ObjectMapper json;
  @Autowired private JdbcTemplate jdbc;
  @Autowired private ProjectMembershipRepository memberships;

  /** Ein Projekt mit Board und daran gebundenem Token. */
  private record Setup(long projectId, long boardId, String token) {}

  @Test
  void newComment_answersOnlyTheId_underWhichTheCardListsIt() throws Exception {
    Setup s = setup("comment-id");
    long cardId = directCard(s.token(), "Ziel");

    MockHttpServletResponse withoutKey = comment(s.token(), cardId, "Ohne Schlüssel", null);
    MockHttpServletResponse withKey = comment(s.token(), cardId, "Mit Schlüssel", "k-id");

    List<Long> listed = listedCommentIds(s.token(), cardId);
    assertThat(listed).hasSize(2);
    assertThat(withoutKey.getContentAsString()).isEqualTo("{\"id\":%d}".formatted(listed.get(0)));
    assertThat(withKey.getContentAsString()).isEqualTo("{\"id\":%d}".formatted(listed.get(1)));
  }

  @Test
  void equalTextOfTwoPeople_answersEachWithTheirOwnComment() throws Exception {
    Setup s = setup("two-people");
    long cardId = directCard(s.token(), "Ziel");
    String email = "two-people-member@example.com";
    long memberId = anmeldung.konto(email, PlatformRole.USER).requireId();
    memberships.save(
        new ProjectMembership(null, s.projectId(), memberId, ProjectRole.MEMBER, Instant.now()));
    String memberToken = boundToken(session(email, PlatformRole.USER), s.projectId(), s.boardId());

    long own = commentId(comment(s.token(), cardId, "Gleicher Text", "k-owner"));
    long other = commentId(comment(memberToken, cardId, "Gleicher Text", "k-member"));

    assertThat(authorOf(other)).isEqualTo(memberId);
    assertThat(authorOf(own))
        .isEqualTo(anmeldung.konto(ownerEmail("two-people"), PlatformRole.USER).requireId());
  }

  @Test
  void repeatedComment_answersTheSameId_andLeavesOneComment() throws Exception {
    Setup s = setup("comment-replay");
    long cardId = directCard(s.token(), "Ziel");

    MockHttpServletResponse first = comment(s.token(), cardId, "Einmal", "k-1");
    MockHttpServletResponse again = comment(s.token(), cardId, "Einmal", "k-1");

    assertThat(again.getContentAsByteArray()).isEqualTo(first.getContentAsByteArray());
    assertThat(listedCommentIds(s.token(), cardId)).containsExactly(commentId(first));
  }

  @Test
  void repeatedComment_answersTheOriginalId_afterEditAndAfterDelete() throws Exception {
    Setup s = setup("comment-gone");
    long cardId = directCard(s.token(), "Ziel");
    long original = commentId(comment(s.token(), cardId, "Einmal", "k-1"));

    mvc.perform(
            patch("/api/kanban/items/" + cardId + "/comments/" + original)
                .header("X-Kanban-Token", s.token())
                .contentType("application/json")
                .content("{\"body\":\"Bearbeitet\"}"))
        .andExpect(status().isNoContent());
    assertThat(commentId(comment(s.token(), cardId, "Einmal", "k-1"))).isEqualTo(original);

    mvc.perform(
            delete("/api/comments/" + original)
                .cookie(session(ownerEmail("comment-gone"), PlatformRole.USER)))
        .andExpect(status().is2xxSuccessful());
    assertThat(commentId(comment(s.token(), cardId, "Einmal", "k-1"))).isEqualTo(original);
    assertThat(listedCommentIds(s.token(), cardId)).isEmpty();
  }

  /**
   * Eine Fassung vor Issue #2503 legte zum Kommentar keinen Rumpf ab. Eine Wiederholung über den
   * Fassungswechsel hinweg antwortet wie damals: 201 ohne Rumpf, kein zweiter Kommentar.
   */
  @Test
  void commentStoredWithoutBody_isReplayedWithoutBody() throws Exception {
    Setup s = setup("comment-legacy");
    long cardId = directCard(s.token(), "Ziel");
    comment(s.token(), cardId, "Alt", "k-legacy");
    jdbc.update("UPDATE idempotency_record SET response_body = NULL WHERE key = 'k-legacy'");

    MockHttpServletResponse replay = comment(s.token(), cardId, "Alt", "k-legacy");

    assertThat(replay.getContentAsString()).isEmpty();
    assertThat(comments(cardId)).isEqualTo(1);
  }

  // --- Fixtures ------------------------------------------------------------

  private MockHttpServletResponse comment(
      String token, long cardId, String text, @Nullable String key) throws Exception {
    var request =
        post("/api/kanban/items/" + cardId + "/comments")
            .header("X-Kanban-Token", token)
            .contentType("application/json")
            .content("{\"body\":\"%s\"}".formatted(text));
    if (key != null) {
      request.header(HEADER, key);
    }
    return mvc.perform(request).andExpect(status().isCreated()).andReturn().getResponse();
  }

  private long commentId(MockHttpServletResponse response) throws Exception {
    return json.readTree(response.getContentAsString()).required("id").asLong();
  }

  /** Die Kennungen, unter denen der Einzelabruf nach Nummer die Kommentare der Karte nennt. */
  private List<Long> listedCommentIds(String token, long cardId) throws Exception {
    int number = count("SELECT number FROM card WHERE id = ?", cardId);
    return json.readTree(
            mvc.perform(
                    get("/api/kanban/items/by-number/" + number).header("X-Kanban-Token", token))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString())
        .required("comments")
        .valueStream()
        .map(c -> c.required("id").asLong())
        .toList();
  }

  private long authorOf(long commentId) {
    Long author =
        jdbc.queryForObject(
            "SELECT author_user_id FROM comment WHERE id = ?", Long.class, commentId);
    return author == null ? 0 : author;
  }

  private long directCard(String token, String title) throws Exception {
    return json.readTree(
            mvc.perform(
                    post("/api/kanban/items")
                        .header("X-Kanban-Token", token)
                        .contentType("application/json")
                        .content("{\"title\":\"%s\",\"direct\":true}".formatted(title)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString())
        .get("id")
        .asLong();
  }

  private int comments(long cardId) {
    return count("SELECT count(*) FROM comment WHERE card_id = ?", cardId);
  }

  private int count(String sql, Object... args) {
    Integer n = jdbc.queryForObject(sql, Integer.class, args);
    return n == null ? 0 : n;
  }

  private Setup setup(String name) throws Exception {
    Cookie owner = session(ownerEmail(name), PlatformRole.USER);
    Cookie admin = session(name + "-admin@example.com", PlatformRole.ADMIN);
    long projectId = createProject(admin, name, ownerEmail(name));
    long boardId = createBoard(owner, projectId, "Board").get("id").asLong();
    return new Setup(projectId, boardId, boundToken(owner, projectId, boardId));
  }

  private static String ownerEmail(String name) {
    return name + "-owner@example.com";
  }

  private String boundToken(Cookie session, long projectId, long boardId) throws Exception {
    String body =
        mvc.perform(
                post("/api/access-tokens")
                    .cookie(session)
                    .contentType("application/json")
                    .content(
                        "{\"name\":\"sync-token\",\"projectId\":%d,\"boardId\":%d}"
                            .formatted(projectId, boardId)))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return json.readTree(body).get("plaintext").asString();
  }

  private long createProject(Cookie admin, String name, String ownerEmail) throws Exception {
    return json.readTree(
            mvc.perform(
                    post("/api/projects")
                        .cookie(admin)
                        .contentType("application/json")
                        .content(
                            "{\"name\":\"%s\",\"ownerEmail\":\"%s\"}".formatted(name, ownerEmail)))
                .andExpect(status().isCreated())
                .andReturn()
                .getResponse()
                .getContentAsString())
        .get("id")
        .asLong();
  }

  private JsonNode createBoard(Cookie session, long projectId, String name) throws Exception {
    return json.readTree(
        mvc.perform(
                post("/api/projects/" + projectId + "/boards")
                    .cookie(session)
                    .contentType("application/json")
                    .content("{\"name\":\"%s\"}".formatted(name)))
            .andExpect(status().isCreated())
            .andReturn()
            .getResponse()
            .getContentAsString());
  }

  private Cookie session(String email, PlatformRole role) {
    return anmeldung.anmelden(email, role);
  }
}
