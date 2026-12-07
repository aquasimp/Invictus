package college.invictus;

import static org.assertj.core.api.Assertions.*;
import college.invictus.data.Directory;
import college.invictus.domain.*;
import college.invictus.service.PeopleService;
import java.net.URI;
import java.net.http.*;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "spring.datasource.url=jdbc:h2:mem:invictusPrivate", "invictus.demo=false",
    "invictus.organiser-password=strong-first-password"
})
class PrivateEventTest {
    @Autowired PeopleService people;
    @Autowired Directory directory;
    @Value("${local.server.port}") int port;

    @Test void privateEventProvidesSignInAndRestrictsTheDeskAndRoster() throws Exception {
        var client = HttpClient.newHttpClient();
        var base = URI.create("http://localhost:" + port);
        var login = client.send(HttpRequest.newBuilder(base.resolve("/login")).build(), HttpResponse.BodyHandlers.ofString());
        assertThat(login.statusCode()).isEqualTo(200);
        assertThat(login.body()).doesNotContain("Enter as Organiser");
        for (String path : List.of("/organiser", "/organiser/roster.csv", "/judge", "/participant/pass.png")) {
            var response = client.send(HttpRequest.newBuilder(base.resolve(path)).build(), HttpResponse.BodyHandlers.discarding());
            assertThat(response.statusCode()).as(path).isEqualTo(403);
        }
        var missingToken = HttpRequest.newBuilder(base.resolve("/organiser/publish")).POST(HttpRequest.BodyPublishers.noBody()).build();
        assertThat(client.send(missingToken, HttpResponse.BodyHandlers.discarding()).statusCode()).isEqualTo(403);
        assertThat(people.signIn("organiser@invictus.test", "strong-first-password")).isInstanceOf(Organiser.class);
    }

    @Test void concurrentJoinsCannotOverbookTheFourthSeat() throws Exception {
        var founder = participant("Founder");
        people.formTeam(founder, "Fireflies", "Mobility", "Design");
        long team = directory.member(founder.id()).teamId();
        people.join(participant("North"), team);
        people.join(participant("South"), team);
        var waitForStart = new CountDownLatch(1);
        try (var workers = Executors.newFixedThreadPool(2)) {
            var east = participant("East");
            var west = participant("West");
            var first = workers.submit(() -> claim(east, team, waitForStart));
            var second = workers.submit(() -> claim(west, team, waitForStart));
            waitForStart.countDown();
            assertThat(List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS)))
                .containsExactlyInAnyOrder(true, false);
        }
        assertThat(directory.team(team).members()).isEqualTo(4);
    }

    private boolean claim(Participant person, long team, CountDownLatch start) throws InterruptedException {
        start.await();
        try {
            people.join(person, team);
            return true;
        } catch (EventRuleException full) {
            assertThat(full.getMessage()).contains("full");
            return false;
        }
    }

    private Participant participant(String name) {
        return people.register(name, name + "@invictus.test", "participant-password", "Java");
    }
}
